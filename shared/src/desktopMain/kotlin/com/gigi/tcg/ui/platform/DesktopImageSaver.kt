// P2-4：桌面（Windows）图片落盘真身 —— 替换 P1-4c 的「P2 待接」空实现。
//
// 与 Android 的语义映射（同一份端口，两个平台各自的「相册」）：
//   Android：直链字节 → MediaStore（Q+）/ 公共目录（<Q）→ 返回 uri 句柄
//   桌面   ：直链字节 → AWT FileDialog(SAVE) 选目标 → 原子写 PNG/GIF/JPG → 返回绝对路径
// 二维码（[QrAlbumPort]）不弹任何对话框（它是「保存」不是「另存为」）：直接落
//   `~/Pictures/GIGI/二维码/扫码登录_yyyy-MM-dd.png`，同名才追加 -1/-2。
//
// 🔴 三条硬口径：
//   1. 文件对话框被取消 ⇒ [ImageSaveResult.Cancelled]：不写盘、不提示（由调用方静默处理）；
//   2. 写盘用 tmp + ATOMIC_MOVE（复用 [DesktopAtomicFile]），半截文件不会留在用户目录；
//   3. 默认文件名与 Android 同一套清洗规则（非法字符 → `_`、去首尾空白/点、截断 60 字、
//      空白回落「卡面」），保证两侧落出来的名字可对位比对。
//
// 偏离（见探针 .task/progress/P2-4.md）：桌面写的是**用户可见的图片目录**，不是 Android 的相册
// 索引；「已保存到相册」的 toast 文案沿用共享层（Android 文案不动）。

package com.gigi.tcg.ui.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.gigi.tcg.data.cache.DesktopAtomicFile
import com.gigi.tcg.di.ImageSaveResult
import com.gigi.tcg.di.ImageSaverPort
import com.gigi.tcg.di.QrAlbumPort
import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.platform.GigiLog
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** 桌面「相册」根目录名（与 Android 的 `GIGI_ALBUM_NAME` 同名同义） */
const val DESKTOP_ALBUM_NAME = "GIGI"

/** 图片保存对话框标题（GUI 自测按这个标题定位窗口） */
const val IMAGE_SAVE_DIALOG_TITLE = "保存卡面"

/** 默认文件名的字符上限（与 app 的 `MAX_BASE_NAME_CHARS` 同值） */
private const val MAX_BASE_NAME_CHARS = 60

/** 同名去重的最大序号（再撞就不加序号了：宁可覆盖也不产生 -999 这种名字） */
private const val MAX_UNIQUE_INDEX = 99

/** 与 app `ILLEGAL_FILE_NAME_CHARS` 逐字相同：Windows 非法字符 + 全部控制符 */
private val ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

private const val TAG = "imageSave"

/** 下载超时：与 app 的 CardImageSaver 同档（连接 15s / 读 30s），卡面动图几 MB 也不至于读超 */
private const val DOWNLOAD_CONNECT_TIMEOUT_S = 15L
private const val DOWNLOAD_READ_TIMEOUT_S = 30L

/**
 * 默认相册根：`~/Pictures`（Windows 的「图片」库就是它）。
 * user.home 缺失时退化为当前工作目录下的 Pictures —— 只为「在哪个环境都不崩」。
 */
fun defaultPicturesRoot(): Path {
    val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
    return if (home != null) Paths.get(home, "Pictures") else Paths.get("").toAbsolutePath().resolve("Pictures")
}

/** 单段目录名清洗：非法字符替换 + 去 `..`/`.`（防止用户可控串把文件写到相册根外面） */
fun safeAlbumSegment(raw: String): String? {
    val cleaned = ILLEGAL_FILE_NAME_CHARS.replace(raw, "_").trim()
    return cleaned.takeIf { it.isNotEmpty() && it != "." && it != ".." }
}

/**
 * 默认相册目录：`<pictures>/GIGI/<subDir>/<accountUid>`，空段逐级省略
 * （subDir / accountUid 都为 null ⇒ 就是 `<pictures>/GIGI`，与 Android 落相册根同义）。
 */
fun albumDirFor(picturesRoot: Path, subDir: String?, accountUid: String?): Path {
    var dir = picturesRoot.resolve(DESKTOP_ALBUM_NAME)
    listOfNotNull(subDir, accountUid).mapNotNull { safeAlbumSegment(it) }.forEach { dir = dir.resolve(it) }
    return dir
}

/** 相册相对路径（toast 文案参数）：`Pictures/GIGI/<subDir>`，正斜杠显示口径，空段省略 */
fun desktopAlbumRelativePath(subDir: String?): String {
    val segments = buildList {
        add("Pictures")
        add(DESKTOP_ALBUM_NAME)
        safeAlbumSegment(subDir.orEmpty())?.let { add(it) }
    }
    return segments.joinToString("/")
}

/** 文件主名清洗（与 app `coverFileName(name, ext)` 的规则逐条一致） */
fun imageBaseName(name: String): String =
    ILLEGAL_FILE_NAME_CHARS.replace(name, "_")
        .trim()
        .trimEnd('.')
        .take(MAX_BASE_NAME_CHARS)
        .ifBlank { TextKeys.text(TextKeys.COVER_TITLE_FALLBACK) }

/** 扩展名归一：去点、小写、只留字母数字；空/怪值回落 png（Android 侧恒给 png/gif/jpg） */
fun normalizeImageExtension(extension: String): String =
    extension.trim().trimStart('.').lowercase().filter { it.isLetterOrDigit() }.ifBlank { "png" }

/** 落盘文件名 `{主名}.{扩展名}` */
fun imageFileName(name: String, extension: String): String =
    "${imageBaseName(name)}.${normalizeImageExtension(extension)}"

/** 同名去重：`a.png` 已存在 ⇒ `a-1.png`、`a-2.png`…（与 Arco 的 uniqueFile 同规则） */
fun uniqueImageFile(target: Path): Path {
    if (!Files.exists(target)) return target
    val fileName = target.fileName.toString()
    val dot = fileName.lastIndexOf('.')
    val stem = if (dot > 0) fileName.substring(0, dot) else fileName
    val ext = if (dot > 0) fileName.substring(dot) else ""
    for (i in 1..MAX_UNIQUE_INDEX) {
        val candidate = target.resolveSibling("$stem-$i$ext")
        if (!Files.exists(candidate)) return candidate
    }
    return target
}

/**
 * 桌面图片落盘（[ImageSaverPort] + [QrAlbumPort] 一份实现，两端口共用同一套目录/命名/原子写）。
 *
 * [chooseTarget] / [fetchBytes] / [now] 全部注入 ⇒ 单测不弹真对话框、不联网：
 * 生产是 `awtChooseImageTarget` + OkHttp，测试给固定路径 / 固定字节 / 固定时刻。
 */
class DesktopImageSaver(
    private val http: OkHttpClient,
    private val picturesRoot: Path = defaultPicturesRoot(),
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    private val chooseTarget: (defaultName: String, title: String, initialDir: Path) -> Path? = ::awtChooseImageTarget,
    private val fetchBytes: (url: String) -> ByteArray = { url -> downloadBytes(http, url) },
) : ImageSaverPort, QrAlbumPort {

    override suspend fun saveImage(
        url: String,
        name: String,
        extension: String,
        mimeType: String,
        subDir: String?,
        accountUid: String?,
    ): ImageSaveResult = withContext(Dispatchers.IO) {
        val bytes = fetchBytes(url)
        val albumDir = ensureAlbumDir(subDir, accountUid)
        val defaultName = imageFileName(name, extension)
        val chosen = chooseTarget(defaultName, IMAGE_SAVE_DIALOG_TITLE, albumDir)
            ?: return@withContext ImageSaveResult.Cancelled
        // 用户选了路径就写它（覆盖确认由系统对话框负责）；只有落在默认相册目录里才去重，
        // 避免「自动命名」的同一张图（如批量另存）互相覆盖
        val target = if (samePath(chosen.toAbsolutePath().parent, albumDir.toAbsolutePath())) {
            uniqueImageFile(chosen)
        } else {
            chosen
        }
        writeImage(target, bytes)
        ImageSaveResult.Saved(target.toAbsolutePath().toString())
    }

    /**
     * 二维码落盘：**不弹对话框**（与 Android 一致：这是「保存」，目标由程序决定），
     * 目标 = `<pictures>/GIGI/<subDir>/<baseName>.png`，同名追加 -1/-2。
     * 返回的句柄是绝对路径 ⇒ 登录成功那一刻按同一路径静默删除。
     */
    override suspend fun saveQrPng(payload: ImageBitmap, baseName: String, subDir: String): ImageSaveResult =
        withContext(Dispatchers.IO) {
            val bytes = encodePng(payload)
            val dir = ensureAlbumDir(subDir, accountUid = null)
            // baseName 正常由调用方给成「扫码登录_yyyy-MM-dd」；空白时用同一口径就地补
            val base = baseName.ifBlank {
                "${TextKeys.text(TextKeys.LOGIN_QR_TITLE)}_${now().toLocalDate()}"
            }
            val target = uniqueImageFile(dir.resolve(imageFileName(base, "png")))
            writeImage(target, bytes)
            ImageSaveResult.Saved(target.toAbsolutePath().toString())
        }

    /**
     * 删除已保存的二维码：只删「本应用相册目录内」的文件（句柄可能来自外部/被改过），
     * 一切异常吞掉 —— 删图失败绝不能影响登录流程（与 Android 实现同一红线）。
     */
    override suspend fun deleteSavedQr(handle: String?) {
        val raw = handle?.takeIf { it.isNotBlank() } ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                val file = Paths.get(raw).toAbsolutePath().normalize()
                val album = picturesRoot.toAbsolutePath().normalize().resolve(DESKTOP_ALBUM_NAME)
                if (file.startsWith(album)) Files.deleteIfExists(file)
            }.onFailure { GigiLog.w(TAG, "删除二维码失败：$raw", it) }
        }
    }

    override fun albumRelativePath(subDir: String): String = desktopAlbumRelativePath(subDir)

    /** 默认目录逐级回落：目标目录 → 相册根 → Pictures（任何一级建不出来都不至于写盘失败） */
    private fun ensureAlbumDir(subDir: String?, accountUid: String?): Path {
        val albumRoot = picturesRoot.resolve(DESKTOP_ALBUM_NAME)
        return listOf(albumDirFor(picturesRoot, subDir, accountUid), albumRoot, picturesRoot)
            .firstOrNull { dir ->
                runCatching {
                    Files.createDirectories(dir)
                    Files.isWritable(dir)
                }.getOrDefault(false)
            } ?: picturesRoot
    }

    private fun writeImage(target: Path, bytes: ByteArray) {
        try {
            DesktopAtomicFile.writeBytes(target, bytes)
        } catch (e: IOException) {
            // 失败文案要能直接展示给用户（VM 只 toast e.message）
            throw IOException("写入失败：$target（${e.message ?: "未知原因"}）", e)
        }
    }

    private fun samePath(a: Path?, b: Path?): Boolean {
        if (a == null || b == null) return false
        return runCatching { a.normalize() == b.normalize() }.getOrDefault(false)
    }
}

/** PNG 编码：Compose ImageBitmap（桌面即 Skia 位图）→ `Image.encodeToData(PNG)` */
fun encodePng(payload: ImageBitmap): ByteArray = try {
    val data = Image.makeFromBitmap(payload.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)
        ?: throw IOException(TextKeys.text(TextKeys.ERROR_IMAGE_ENCODE))
    data.bytes
} catch (e: IOException) {
    throw e
} catch (t: Throwable) {
    throw IOException(TextKeys.text(TextKeys.ERROR_IMAGE_ENCODE), t)
}

/** 直链下载（与 app CardImageSaver.downloadBytes 的判据/文案同源） */
fun downloadBytes(http: OkHttpClient, url: String): ByteArray {
    val request = Request.Builder().url(url).build()
    http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
            throw IOException(TextKeys.text(TextKeys.ERROR_DOWNLOAD_FAILED_HTTP, response.code))
        }
        return response.body?.bytes() ?: throw IOException(TextKeys.text(TextKeys.ERROR_DOWNLOAD_EMPTY))
    }
}

/** 生产下载客户端（与容器里那份业务客户端分开：图片直链不需要 cookie 拦截器） */
fun defaultImageHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(DOWNLOAD_CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
    .readTimeout(DOWNLOAD_READ_TIMEOUT_S, TimeUnit.SECONDS)
    .build()

/**
 * 生产实现的保存对话框（AWT FileDialog；桌面端没有 Compose 官方 FileDialog）。
 * 与 `awtChooseSaveTarget` 的差别只有两点：预置初始目录、返回 null 表示取消。
 */
fun awtChooseImageTarget(defaultName: String, title: String, initialDir: Path): Path? {
    fun show(): Path? {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        runCatching {
            if (Files.isDirectory(initialDir)) dialog.directory = initialDir.toAbsolutePath().toString()
        }
        dialog.file = defaultName
        dialog.isVisible = true
        val dir = dialog.directory
        val file = dialog.file
        dialog.dispose()
        return if (dir != null && file != null) Paths.get(dir, file) else null
    }
    // FileDialog 必须在 EDT 上创建；已在 EDT（Compose 主线程）时直接调用，避免自我死锁
    if (EventQueue.isDispatchThread()) return show()
    var picked: Path? = null
    EventQueue.invokeAndWait { picked = show() }
    return picked
}
