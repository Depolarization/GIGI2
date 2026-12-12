// P2-5：桌面的更新包下载通道（替换 P1-4c 的 updateDownloader = null）。
//
// Android 那条是 DownloadManager（通知栏进度 / 断点续传 / 点通知安装）。桌面没有等价物，
// 这里用「OkHttp 流式下载 → 目标旁 `.part` → sha256 校验 → 原子改名 → 资源管理器选中」：
//   · 目标：`~/Downloads/GIGI/GIGI-<version>-windows.zip`（同名 `-1/-2` 防覆盖；
//     用户连点两次「去下载」不会互相踩）；
//   · 校验：清单给了 sha256 就逐字节算，**不匹配就删掉成品与 .part 并留日志**，绝不留坏包；
//     清单没给 sha256 时照下但打 WARN（与 Android 的「无 sha 跳过校验」同口径）；
//   · 候选链：按 UpdateUrlPolicy.downloadCandidates 的顺序试（镜像优先、官方直链兜底），
//     全失败给可读原因（日志 + 返回值），**绝不假成功**；
//   · 线程：下载在独立 IO scope 里跑，不阻塞 UI（enqueue 只负责「启动」并立刻返回）。
//
// 🔴 进程退出不保证续传（.part 会被清掉）：P3 若要做断点续传再评估，本棒不做。

package com.gigi.tcg.data.update

import com.gigi.tcg.data.github.UpdateUrlPolicy
import com.gigi.tcg.desktop.DesktopWork
import com.gigi.tcg.di.UpdateDownloaderPort
import com.gigi.tcg.platform.DesktopReveal
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** 下载结果（给日志与将来的 UI 用；成败都在这里，不靠异常穿透到调用点） */
sealed interface UpdateDownloadResult {
    /**
     * @param pending 校验通过且防呆过之后登记的「待应用」记录；
     *   null = 无 sha256（只手动解压）/ 防呆未过，不做退出后自动覆盖。
     */
    data class Success(val file: Path, val pending: PendingUpdate? = null) : UpdateDownloadResult
    data class Failed(val message: String) : UpdateDownloadResult
}

/** 桌面更新包的默认落点：`~/Downloads`（Windows 的「下载」库） */
fun defaultDownloadsRoot(): Path {
    val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
    return if (home != null) Paths.get(home, "Downloads") else Paths.get("").toAbsolutePath().resolve("Downloads")
}

/** 文件名里的非法字符（与 Android 下载器同一条正则：只留安全 ASCII） */
private val ILLEGAL_FILE_NAME_CHARS = Regex("[^A-Za-z0-9._-]")

/** 版本号清洗：`1.0.5` 原样，`v1.0.5 (beta)` → `v1.0.5__beta_`（去首尾下划线） */
fun windowsUpdateFileName(versionName: String?): String {
    val cleaned = ILLEGAL_FILE_NAME_CHARS.replace(versionName.orEmpty().trim(), "_").trim('_')
    return if (cleaned.isEmpty()) "GIGI-windows.zip" else "GIGI-$cleaned-windows.zip"
}

/** 下载客户端：连接 15s / 读 60s（大 ZIP 首次可能 60MB+，读超时不能按 JSON 的 5s 算） */
fun defaultUpdateHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

/**
 * @param downloadsRoot 下载根目录（默认 `~/Downloads`；单测注入临时目录）
 * @param reveal 下载完成后的可见结果：资源管理器选中该文件（单测注入桩，绝不真开窗口）
 * @param scope 下载所在协程作用域（独立 IO scope，退出进程即结束）
 * @param dispatch 「怎么把活丢到后台」的注入点：生产 = `scope.launch`，单测 = 收集不打网络。
 *   enqueue 的返回值只反映「有没有真的派发出去」，与下载成败无关（成败在 [download] 里）。
 */
class DesktopUpdateDownloader(
    private val http: OkHttpClient,
    private val downloadsRoot: Path = defaultDownloadsRoot(),
    private val reveal: (Path) -> Boolean = { DesktopReveal.select(it) },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val dispatch: (suspend () -> Unit) -> Unit = { block -> scope.launch { block() } },
    /** 待应用记录落盘目录（默认 %APPDATA%\GIGI；测试注入临时目录） */
    private val dataDir: Path? = null,
    /** 安装目录解析器（测试注入；生产由 codeSource 反推 jpackage app-image 根） */
    private val installDirResolver: (() -> Path)? = null,
) : UpdateDownloaderPort {

    override fun isDirectAsset(url: String): Boolean = isWindowsZipUrl(url)

    /**
     * 启动下载。返回 true 只代表「真的开始下载了」：候选为空 / 全不可信 ⇒ false，
     * 调用方据此回落浏览器（AboutDialog 的既有判据）。
     */
    override fun enqueue(
        candidates: List<String>,
        versionName: String?,
        expectedSha256: String?,
    ): Boolean {
        val usable = candidates
            .map { it.trim() }
            .filter { it.isNotEmpty() && isWindowsZipUrl(it) && UpdateUrlPolicy.isTrustedDownloadUrl(it) }
            .distinct()
        if (usable.isEmpty()) {
            GigiLog.w(TAG, "没有可用的 Windows 更新包地址（候选=${candidates.size}，只接受可信 https .zip 直链）")
            return false
        }
        GigiLog.i(TAG, "开始下载更新包 version=${versionName ?: "?"} 候选=${usable.size} target=${windowsUpdateFileName(versionName)}")
        dispatch { download(usable, versionName, expectedSha256) }
        return true
    }

    /**
     * 真正干活的部分（测试直接调它，拿到确定的结果）：逐个候选尝试 → 校验 → 改名 → 选中。
     * 任一步失败都清掉 `.part` 与半成品，然后换下一个候选。
     */
    suspend fun download(
        candidates: List<String>,
        versionName: String?,
        expectedSha256: String?,
    ): UpdateDownloadResult = withContext(Dispatchers.IO) {
        // P2-7：整段下载登记为活跃任务。关窗确认后 cancelAll() 取消本协程，下面的
        // CancellationException 分支会删掉 .part —— 用户不会在 Downloads 里看到一个半成品。
        val job = coroutineContext[Job]
        DesktopWork.begin("更新包下载", cancel = { job?.cancel() }).use {
        val dir = albumDir()
        val expected = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (expected == null) {
            GigiLog.w(TAG, "清单没有 sha256：本次下载不做完整性校验")
        }
        val errors = mutableListOf<String>()
        for (url in candidates) {
            val part = runCatching { Files.createTempFile(dir, fileNameFor(versionName) + ".", ".part") }
                .getOrElse { error ->
                    val message = "无法在 $dir 创建临时文件：${error.message ?: error.javaClass.simpleName}"
                    GigiLog.w(TAG, message)
                    return@withContext UpdateDownloadResult.Failed(message)
                }
            try {
                streamTo(url, part)
                if (expected != null) {
                    val actual = sha256Of(part)
                    if (!actual.equals(expected, ignoreCase = true)) {
                        throw IOException("sha256 不匹配（期望 ${expected.take(12)}… 实际 ${actual.take(12)}…）")
                    }
                }
                val target = uniqueFile(dir.resolve(fileNameFor(versionName)))
                moveAtomic(part, target)
                GigiLog.i(TAG, "更新包下载完成 $target size=${Files.size(target)} sha256=${expected ?: "未校验"}")
                // S6：校验通过后登记「退出后自动覆盖」意图；无 sha / 防呆未过 ⇒ pending=null，只手动解压
                val pending = recordPending(target, versionName, expected)
                // 可见结果 = 资源管理器里选中这个文件（spoiler：桌面没有通知栏，这是唯一的「下好了」信号）
                if (!reveal(target)) GigiLog.w(TAG, "无法在资源管理器选中 $target（文件已落盘）")
                return@withContext UpdateDownloadResult.Success(target, pending)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                // 取消（进程退出/作用域结束）也必须清干净，否则用户看到一个永远长不大的 .part
                deleteQuietly(part)
                throw cancel
            } catch (error: Throwable) {
                deleteQuietly(part)
                val reason = "${url.substringAfterLast('/')}: ${error.message ?: error.javaClass.simpleName}"
                errors += reason
                GigiLog.w(TAG, "候选失败（${errors.size}/${candidates.size}）$reason")
            }
        }
        val message = "更新包下载失败：${errors.joinToString("；").ifEmpty { "没有可用候选" }}"
        GigiLog.e(TAG, message)
        UpdateDownloadResult.Failed(message)
        }
    }

    /** 下载目录：`<downloadsRoot>/GIGI`，建不出来就回落 downloadsRoot */
    private fun albumDir(): Path {
        val wanted = downloadsRoot.resolve(UPDATE_DIR_NAME)
        return runCatching {
            Files.createDirectories(wanted)
            wanted
        }.getOrElse {
            runCatching { Files.createDirectories(downloadsRoot) }
            GigiLog.w(TAG, "无法创建 $wanted，回落到 $downloadsRoot：${it.message}")
            downloadsRoot
        }
    }

    private fun fileNameFor(versionName: String?): String = windowsUpdateFileName(versionName)

    /** 流式落 `.part`：大 ZIP 不进内存，边读边写（中途失败由调用方删文件） */
    private fun streamTo(url: String, target: Path) {
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("响应体为空")
            val input: InputStream = body.byteStream()
            Files.newOutputStream(target, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
                .use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE * 8) }
        }
    }

    private fun moveAtomic(part: Path, target: Path) {
        try {
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun deleteQuietly(file: Path) {
        runCatching { Files.deleteIfExists(file) }
    }

    private fun sha256Of(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 登记待应用更新：sha256 非空 + 目标目录 / ZIP 位置防呆全过才写 pending 记录。
     * 任一口径不满足都不落记录：无 sha ⇒ 提示手动解压；防呆未过 ⇒ 日志说明原因，ZIP 仍在下载目录。
     */
    private fun recordPending(zip: Path, versionName: String?, expectedSha256: String?): PendingUpdate? {
        val expected = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (expected == null) {
            GigiLog.w(TAG, "清单没有 sha256：不自动覆盖，请手动解压 $zip（与 Android 无 sha 跳过校验同口径）")
            return null
        }
        val dir = dataDir ?: runCatching { Platform.env.dataDir }.getOrNull()
        if (dir == null) {
            GigiLog.w(TAG, "数据目录不可用，不登记自动更新：$zip")
            return null
        }
        val installDir = runCatching { installDirResolver?.invoke() ?: resolveInstallDir(currentCodeSource()) }.getOrNull()
        if (installDir == null) {
            GigiLog.w(TAG, "无法解析安装目录，不登记自动更新：$zip")
            return null
        }
        when (val check = validateTargetDir(installDir)) {
            is TargetDirCheck.Invalid -> {
                GigiLog.w(TAG, "目标目录防呆未过：${check.reason}，不登记自动更新（可手动解压 $zip）")
                return null
            }
            TargetDirCheck.Ok -> Unit
        }
        if (!validateZipLocation(zip, downloadsRoot)) {
            GigiLog.w(TAG, "更新包位置防呆未过：$zip 不在 Downloads\\$UPDATE_DOWNLOAD_DIR_NAME 下，不登记自动更新")
            return null
        }
        val pending = PendingUpdate(
            zipPath = zip,
            targetDir = installDir,
            version = versionName.orEmpty(),
            sha256 = expected,
        )
        DesktopPendingUpdateStore(dir).write(pending)
        GigiLog.i(TAG, "已登记待应用更新：$zip → $installDir version=${pending.version}，退出后由 helper 覆盖")
        return pending
    }

    /** 当前 JVM codeSource 路径（classes 目录 / jar）；解析失败回落工作目录 */
    internal fun currentCodeSource(): Path {
        val location = runCatching {
            DesktopUpdateDownloader::class.java.protectionDomain.codeSource?.location
        }.getOrNull()
        return when (location) {
            null -> Paths.get("").toAbsolutePath()
            else -> runCatching { Paths.get(location.toURI()) }.getOrNull() ?: Paths.get("").toAbsolutePath()
        }
    }

    private companion object {
        const val TAG = "updateDownloader"
        const val UPDATE_DIR_NAME = UPDATE_DOWNLOAD_DIR_NAME
    }
}

/** 同名去重：`x.zip` 已存在 ⇒ `x-1.zip`…（上限 99，之后宁可覆盖也不生成 -100） */
fun uniqueFile(target: Path, maxIndex: Int = 99): Path {
    if (!Files.exists(target)) return target
    val name = target.fileName.toString()
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    for (index in 1..maxIndex) {
        val candidate = target.resolveSibling("$stem-$index$ext")
        if (!Files.exists(candidate)) return candidate
    }
    return target
}

/**
 * 是否「Windows 更新包直链」：path 末段以 `.zip` 结尾（query / fragment 不参与）。
 * 与 Android 的 `UpdateDownloader.isDirectApk` 同一写法，只是后缀不同。
 */
fun isWindowsZipUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val withoutQuery = url.substringBefore('?').substringBefore('#')
    return withoutQuery.substringAfterLast('/').endsWith(".zip", ignoreCase = true)
}
