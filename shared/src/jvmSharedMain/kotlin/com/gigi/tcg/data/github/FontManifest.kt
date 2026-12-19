// 字体清单（仓库根 `fonts.json`，报告 §3.5）的数据模型与纯校验口径。
//
// 清单经现有镜像链（jsDelivr → gh-proxy → ghfast）拉取；二进制走 `downloadBaseUrl + assetName`，
// 逐字节 sha256 校验。这里只做模型与纯函数，下载/落盘在 FontStore。

package com.gigi.tcg.data.github

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 清单内单个字重文件：role ∈ regular | bold，落盘名固定 `regular.otf` / `bold.otf` */
@Serializable
data class FontManifestFile(
    @SerialName("role") val role: String,
    @SerialName("assetName") val assetName: String,
    @SerialName("size") val size: Long = 0L,
    @SerialName("sha256") val sha256: String = "",
)

/** 清单内一个字体条目（本工程当前只有一条 `noto-sans-cjk-sc`） */
@Serializable
data class FontManifestEntry(
    @SerialName("fontId") val fontId: String,
    @SerialName("displayName") val displayName: String = "",
    @SerialName("versionName") val versionName: String = "",
    @SerialName("versionCode") val versionCode: Int = 0,
    @SerialName("license") val license: String = "",
    @SerialName("licenseUrl") val licenseUrl: String? = null,
    @SerialName("copyright") val copyright: String = "",
    @SerialName("downloadBaseUrl") val downloadBaseUrl: String = "",
    @SerialName("files") val files: List<FontManifestFile> = emptyList(),
)

/** 清单根：`schemaVersion` + `fonts` 数组 */
@Serializable
data class FontManifest(
    @SerialName("schemaVersion") val schemaVersion: Int = 1,
    @SerialName("fonts") val fonts: List<FontManifestEntry> = emptyList(),
)

/** 清单路径（main 分支仓库根，与 `update.json` 同级） */
const val FONT_MANIFEST_PATH: String = "fonts.json"

/** 本工程采用的字体 id（与清单 `fontId` 一致） */
const val FONT_ID_NOTO_SANS_CJK_SC: String = "noto-sans-cjk-sc"

/** 按 id 取条目；缺省取第一条 */
fun FontManifest.entryById(fontId: String): FontManifestEntry? =
    fonts.firstOrNull { it.fontId == fontId } ?: fonts.firstOrNull()

/** 条目内按 role 取文件 */
fun FontManifestEntry.fileByRole(role: String): FontManifestFile? =
    files.firstOrNull { it.role == role }
