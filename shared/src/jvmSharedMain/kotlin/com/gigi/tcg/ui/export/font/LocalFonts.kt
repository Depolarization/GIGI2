// 本地字体：记录模型 / 显示名校验 / 映射序列化（纯函数 + prefs 端口封装，不碰 IO）。
//
// 持久化口径：
// - prefs 键 `local_fonts` = JSON 数组（[LocalFontRecord]），默认空；坏 JSON 兜底空表；
// - 私有字体文件落在 `<dataDir>/fonts/local/<id>.<ext>`（落盘 IO 在 FontStore / VM 内切 Dispatchers.IO）；
// - 之后只读私有副本，不再解原始外部 URI，避免授权失效 / 文件被移动。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.di.UiPrefsPort
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 一条已保存的本地字体：id 唯一，`file` 是私有目录下的文件名（相对 `fonts/local/`） */
@Serializable
data class LocalFontRecord(
    val id: String,
    val name: String,
    val file: String,
)

/** 本地字体映射偏好键：JSON 数组，默认空 */
const val LOCAL_FONTS_PREF_KEY: String = "local_fonts"

/** 显示名上限：6 个 Unicode 码点（emoji / 代理对按 1 个码点计数） */
const val MAX_LOCAL_FONT_NAME_CODE_POINTS: Int = 6

/** 显示名校验失败原因（输入框错误视图按此映射文案；不弹 Toast） */
enum class LocalFontNameError {
    /** 空或全空白 */
    Empty,

    /** 超过 6 个码点 */
    TooLong,

    /** 与已有本地字体同名 */
    Duplicate,
}

/** 名称按 Unicode 码点计数（代理对 / emoji 按 1 个码点） */
fun localFontNameCodePoints(name: String): Int = name.codePointCount(0, name.length)

/**
 * 显示名校验：返回 `null` 表示通过；否则给出失败原因。
 * @param name 原始输入（去空白后判定）
 * @param existingNames 已有本地字体显示名（去空白后比较，拒绝同名）
 */
fun validateLocalFontName(name: String, existingNames: List<String>): LocalFontNameError? {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return LocalFontNameError.Empty
    if (localFontNameCodePoints(trimmed) > MAX_LOCAL_FONT_NAME_CODE_POINTS) return LocalFontNameError.TooLong
    if (existingNames.any { it == trimmed }) return LocalFontNameError.Duplicate
    return null
}

/** 本地字体映射编解码：独立 Json（ignoreUnknownKeys），坏 JSON / 空值兜底空表 */
private val localFontJson = Json { ignoreUnknownKeys = true }

fun decodeLocalFonts(raw: String?): List<LocalFontRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        localFontJson.decodeFromString(ListSerializer(LocalFontRecord.serializer()), raw)
    }.getOrDefault(emptyList())
}

fun encodeLocalFonts(records: List<LocalFontRecord>): String =
    localFontJson.encodeToString(ListSerializer(LocalFontRecord.serializer()), records)

/** 读取全部本地字体记录（坏 JSON 兜底空表） */
fun UiPrefsPort.localFontRecords(): List<LocalFontRecord> = decodeLocalFonts(get(LOCAL_FONTS_PREF_KEY))

/** 按 id 取一条记录；无记录返回 null */
fun UiPrefsPort.localFontRecordFor(id: String): LocalFontRecord? =
    localFontRecords().firstOrNull { it.id == id }

/**
 * 字体文件头 → 扩展名：`OTTO`=otf / `ttcf`=ttc / `true` 或 `0001 0000`=ttf；识别不出回落 ttf。
 * 只认文件头，不依赖原始扩展名（SAF / 桌面选择器给的文件名后缀不可信）。
 */
fun fontExtensionFromHeader(bytes: ByteArray): String {
    if (bytes.size >= 4) {
        val tag = String(bytes.copyOfRange(0, 4))
        when (tag) {
            "OTTO" -> return "otf"
            "ttcf" -> return "ttc"
            "true" -> return "ttf"
        }
        if (bytes[0] == 0x00.toByte() && bytes[1] == 0x01.toByte() &&
            bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte()
        ) {
            return "ttf"
        }
    }
    return "ttf"
}

/**
 * 从原始文件名取显示名预填：取最后一级路径段，去掉最后一级扩展名（保留其余点号与原字符，不截断）。
 * 例：`sdcard/font.ttf` → `font`；`a.b.c.otf` → `a.b`；`noext` → `noext`；`.hidden` → `.hidden`。
 */
fun localFontBaseName(fileName: String): String {
    val segment = fileName.trim().substringAfterLast('/').substringAfterLast('\\')
    val dot = segment.lastIndexOf('.')
    if (dot <= 0) return segment
    return segment.substring(0, dot)
}

/**
 * 文件头是否属于受支持的 sfnt 字体容器（`OTTO`/`ttcf`/`true`/`0001 0000`）。
 * 纯头部快筛，不替代平台字体引擎的真实加载；文本 / 图片 / 损坏字节在这一层先被拒绝。
 */
fun hasSupportedFontHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 4) return false
    val tag = String(bytes.copyOfRange(0, 4))
    when (tag) {
        "OTTO", "ttcf", "true" -> return true
    }
    return bytes[0] == 0x00.toByte() && bytes[1] == 0x01.toByte() &&
        bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte()
}

/** 新本地字体 id：时间戳 + 随机后缀，唯一不撞 */
fun newLocalFontId(): String {
    val rand = java.util.UUID.randomUUID().toString().take(8)
    return "${System.currentTimeMillis()}-$rand"
}
