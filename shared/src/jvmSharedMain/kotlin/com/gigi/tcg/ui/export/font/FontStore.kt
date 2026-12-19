// 字体私有目录与下载/校验/落盘（报告 §3.5 / §3.6）。
//
// 落点：Android `filesDir/fonts/`、桌面 `%APPDATA%\GIGI\fonts\`（统一经 Platform.env.dataDir）；
// 不进 APK、不进 git 工作树。下载先写 `*.part` → sha256 + 尺寸校验 → 原子改名 → 清理半成品；
// 任缺其一都不算「可用」。失败删除成品与 .part，不假成功。
//
// 二进制候选（口径照 UpdateUrlPolicy）：镜像优先，官方直链兜底；
// 清单无 sha256 时不套镜像。
// 2026-12-19 晚用户指令：下载镜像改用 githubproxy.cc（与 Release 同一镜像源，实测速度好）：
// 本机 curl -I 实测 200、Content-Length 16,437,364 / 17,002,248 与清单 size 逐字节一致（~2s TTFB）；
// gh-proxy.com / ghfast.top（设备 DNS 不可解析）不再使用；官方 Release 直链仅作兜底。
// 设备实测 jsDelivr 可读清单 fonts.json，但不承载 Release 二进制资产。
//
// 线程（2026-12-19 真机修复）：整条下载链路是阻塞 OkHttp `execute()`，**必须在 IO 线程**执行——
// 之前由 `viewModelScope.launch`（Main）直接调用，Android 抛 `NetworkOnMainThreadException`，
// 三个候选都在 ~2ms 内被主线程异常拦下，表现为「点下载即失败：全部候选不可用」。
// 现在 [downloadEntry] 自身 `withContext(Dispatchers.IO)`，调用方从任何调度器调用都安全。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.data.github.FontManifestEntry
import com.gigi.tcg.data.github.FontManifestFile
import com.gigi.tcg.data.github.GitHubMirror
import com.gigi.tcg.data.github.fileByRole
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.platform.Platform
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TAG = "GIGI.FontStore"

/** 下载镜像（顺序即尝试顺序；githubproxy.cc 代理 GitHub Release 资产，官方直链兜底在其后） */
private val FONT_MIRROR_HOSTS = listOf("githubproxy.cc")

/** 校验失败专用异常（尺寸/sha256，区别于网络/IO 失败；VM 据此判定 VerifyFailed，不再靠匹配中文文案） */
class FontVerifyException(message: String) : IOException(message)

/** 字体私有目录：`<dataDir>/fonts` */
fun fontDir(): Path = Platform.env.dataDir.resolve("fonts")

/** 字重落盘名（固定 `regular.otf` / `bold.otf`） */
fun fileNameForRole(role: String): String = when (role) {
    "bold" -> "bold.otf"
    else -> "regular.otf"
}

/** 排障用异常描述：`NetworkOnMainThreadException` 这类 message 为 null 的异常也要留下类名 */
internal fun describeError(error: Throwable): String {
    val message = error.message?.takeIf { it.isNotBlank() }
    return if (message == null) error.javaClass.simpleName else "${error.javaClass.simpleName}: $message"
}

/** cause 链里是否有校验失败（VM 判 VerifyFailed 用） */
fun Throwable.hasVerifyCause(): Boolean {
    var cursor: Throwable? = this
    while (cursor != null) {
        if (cursor is FontVerifyException) return true
        cursor = cursor.cause
    }
    return false
}

/** 本地字体私有目录：`<dataDir>/fonts/local` */
fun localFontDir(): Path = fontDir().resolve("local")

/**
 * 写本地字体私有副本：先写 `.part` → 校验大小 > 0 → 原子改名；失败清理半成品，不留残文件。
 * 调用方必须在 IO 线程执行（本函数为阻塞 NIO 写）。
 * @return 落盘后的私有文件
 */
fun saveLocalFontFile(id: String, ext: String, bytes: ByteArray): Path {
    val dir = localFontDir()
    Files.createDirectories(dir)
    val target = dir.resolve("$id.$ext")
    val part = dir.resolve("$id.$ext.part")
    Files.deleteIfExists(part)
    Files.newOutputStream(
        part,
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING,
        StandardOpenOption.WRITE,
    ).use { output ->
        output.write(bytes)
    }
    val size = Files.size(part)
    if (size <= 0L) {
        Files.deleteIfExists(part)
        throw FontVerifyException("本地字体文件为空")
    }
    try {
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (error: Throwable) {
        Files.deleteIfExists(part)
        throw error
    }
    return target
}

/** 本地私有文件是否存在且非空（重启 / 复核用；缺失记录由有效判定回落系统字体） */
fun localFontFileExists(record: LocalFontRecord): Boolean {
    val file = localFontDir().resolve(record.file)
    return Files.isRegularFile(file) && runCatching { Files.size(file) > 0L }.getOrDefault(false)
}

/** 启动自愈：删除上次中断残留的 `.part`（在途任务作废，条目回到「需下载」）；根目录与本地字体目录都清 */
fun cleanupPartials() {
    val dirs = listOf(fontDir(), localFontDir())
    dirs.forEach { dir ->
        runCatching {
            if (!Files.isDirectory(dir)) return@runCatching
            Files.list(dir).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".part") }.forEach { part ->
                    runCatching { Files.deleteIfExists(part) }
                }
            }
        }.onFailure { GigiLog.w(TAG, "清理字体残留 .part 失败：${dir.toAbsolutePath()}", it) }
    }
}

/** 文件是否存在且尺寸/sha256 与清单一致；任一不符返回 false（不抛异常） */
fun verifyFile(entry: FontManifestEntry, file: FontManifestFile): Boolean {
    val target = fontDir().resolve(fileNameForRole(file.role))
    if (!Files.isRegularFile(target)) return false
    val size = runCatching { Files.size(target) }.getOrDefault(0L)
    if (size != file.size || file.size <= 0L) return false
    val actual = runCatching { sha256Hex(target) }.getOrNull() ?: return false
    return actual.equals(file.sha256.trim().lowercase(), ignoreCase = true)
}

/** 条目是否可用：两文件齐全且复核通过 */
fun isInstalled(entry: FontManifestEntry): Boolean {
    val regular = entry.fileByRole("regular") ?: return false
    val bold = entry.fileByRole("bold") ?: return false
    return verifyFile(entry, regular) && verifyFile(entry, bold)
}

private const val READ_BUFFER_BYTES = 64 * 1024

/**
 * 下载并校验一个条目（先 Regular 后 Bold）。整体在 [Dispatchers.IO] 执行（阻塞 OkHttp 不可在主线程跑）。
 * @param onProgress 进度回调（已下载字节 / 条目总字节），按块实时回调，供下载中条目显示百分比
 * @throws IOException 任一候选失败且校验未过；半成品与成品已清理
 * @throws FontVerifyException 下载字节与清单尺寸/sha256 不符
 */
suspend fun downloadEntry(
    entry: FontManifestEntry,
    http: OkHttpClient,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
): Unit = withContext(Dispatchers.IO) {
    val files = listOfNotNull(entry.fileByRole("regular"), entry.fileByRole("bold"))
    require(files.size == 2) { "字体清单缺少 Regular/Bold 字重文件" }
    val total = files.sumOf { it.size }
    var downloaded = 0L
    Files.createDirectories(fontDir())
    for (file in files) {
        val base = downloaded
        downloadOne(entry, file, http) { done ->
            onProgress(base + done, total)
        }
        downloaded += file.size
        onProgress(downloaded, total)
    }
    if (!isInstalled(entry)) throw FontVerifyException("字体安装后复核未通过（尺寸/sha256 不符）")
}

/** 单文件：候选 URL 逐个下载到 `.part`，边下边写边报进度，校验通过原子改名；失败清理半成品 */
private suspend fun downloadOne(
    entry: FontManifestEntry,
    file: FontManifestFile,
    http: OkHttpClient,
    onProgress: (doneBytes: Long) -> Unit,
) {
    val dir = fontDir()
    Files.createDirectories(dir)
    val target = dir.resolve(fileNameForRole(file.role))
    val part = dir.resolve(target.fileName.toString() + ".part")
    Files.deleteIfExists(part)

    val candidates = binaryCandidates(entry, file)
    val job = currentCoroutineContext()[Job]
    var lastError: Throwable? = null
    for (url in candidates) {
        job?.ensureActive()
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("响应体为空")
                var received = 0L
                val buffer = ByteArray(READ_BUFFER_BYTES)
                body.byteStream().use { input ->
                    Files.newOutputStream(
                        part,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE,
                    ).use { output ->
                        while (true) {
                            job?.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            received += n
                            // 防超大响应写爆磁盘：超过清单尺寸即中断
                            if (file.size > 0L && received > file.size) {
                                throw IOException("响应体超出清单尺寸：清单 ${file.size} / 已读至少 $received")
                            }
                            onProgress(received)
                        }
                    }
                }
            }
            val size = Files.size(part)
            if (size != file.size || file.size <= 0L) {
                throw FontVerifyException("尺寸不符：清单 ${file.size} / 实际 $size")
            }
            val sha = sha256Hex(part)
            if (!sha.equals(file.sha256.trim().lowercase(), ignoreCase = true)) {
                throw FontVerifyException("sha256 校验失败")
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            onProgress(size)
            return
        } catch (cancel: CancellationException) {
            Files.deleteIfExists(part)
            throw cancel
        } catch (error: Throwable) {
            lastError = error
            Files.deleteIfExists(part)
            GigiLog.w(
                TAG,
                "字体候选失败（${GitHubMirror.labelOf(url)}）：${describeError(error)}",
                error,
            )
        }
    }
    Files.deleteIfExists(target)
    val detail = lastError?.let { describeError(it) } ?: "全部候选不可用"
    if (lastError is FontVerifyException) {
        throw FontVerifyException("字体下载失败：$detail")
    }
    throw IOException("字体下载失败：$detail", lastError)
}

/**
 * 二进制候选：镜像优先、官方兜底。清单带 sha256 才套镜像（无法校验的第三方传输没有意义）。
 * 候选首项 = 官方 Release 直链；镜像前缀拼在官方 URL 前。
 */
internal fun binaryCandidates(entry: FontManifestEntry, file: FontManifestFile): List<String> {
    val base = entry.downloadBaseUrl.trim().trimEnd('/')
    if (base.isBlank()) return emptyList()
    val canonical = "$base/${file.assetName}"
    if (file.sha256.isBlank()) return listOf(canonical)
    return FONT_MIRROR_HOSTS.map { host -> "https://$host/$canonical" } + canonical
}

private fun sha256Hex(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(path).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}