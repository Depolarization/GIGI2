// GitHub 基础设施数据模型 + 版本/公告判定纯逻辑（V9-D）。
// 全部判定写成不依赖 Android 的纯函数：既可 JVM 单测覆盖边界，也让 UI 层「只渲染、不重算」
// （与本工程 domain/ 层的既有分工一致）。

package com.gigi.tcg.data.github

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GitHub Release（只用需要的字段，其余忽略） */
@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val name: String? = null,
    @SerialName("body") val body: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("draft") val draft: Boolean = false,
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
)


/**
 * 仓库内静态版本文件（main 分支 update.json）。
 *
 * P2-5 起支持**平台分区**（向后兼容旧扁平清单）：
 * ```
 * { "platforms": {
 *     "android": { "versionName": "1.0.5", "versionCode": 6, "downloadUrl": "...app-release.apk", ... },
 *     "windows": { "versionName": "1.0.5", "versionCode": 1, "downloadUrl": "...windows.zip", ... } } }
 * ```
 * 顶层字段仍是 Android 的旧口径（本棒不改语义）；[platform] 只在「整个清单只服务一个平台」时使用。
 */
@Serializable
data class UpdateInfo(
    @SerialName("versionName") val versionName: String = "",
    @SerialName("versionCode") val versionCode: Int = 0,
    @SerialName("body") val body: String? = null,
    @SerialName("downloadUrl") val downloadUrl: String? = null,
    @SerialName("publishedAt") val publishedAt: String? = null,
    /** APK 完整性信息：应用内下载器接入前的运维/人工核验依据，旧清单缺字段时仅作可选 */
    @SerialName("sha256") val sha256: String? = null,
    @SerialName("size") val size: Long? = null,
    /** 整份清单唯一服务的目标平台（`android` / `windows`）；null = 旧扁平清单（历史口径 = Android） */
    @SerialName("platform") val platform: String? = null,
    /** 多平台分区：key = 平台名（大小写不敏感），value 字段与上面顶层字段同义 */
    @SerialName("platforms") val platforms: Map<String, UpdatePlatformInfo> = emptyMap(),
)

/** `platforms.<key>` 的一格：字段与 [UpdateInfo] 的顶层字段逐一同义（不含嵌套的 platforms） */
@Serializable
data class UpdatePlatformInfo(
    @SerialName("versionName") val versionName: String = "",
    @SerialName("versionCode") val versionCode: Int = 0,
    @SerialName("body") val body: String? = null,
    @SerialName("downloadUrl") val downloadUrl: String? = null,
    @SerialName("publishedAt") val publishedAt: String? = null,
    @SerialName("sha256") val sha256: String? = null,
    @SerialName("size") val size: Long? = null,
)

/** 旧扁平清单（顶层字段就是 Android 的版本）在分区解析里按这个平台名对待 */
const val UPDATE_PLATFORM_ANDROID = "android"

/** Windows 桌面包的平台分区名（P2-5：`update.json.platforms.windows`） */
const val UPDATE_PLATFORM_WINDOWS = "windows"

/**
 * 取「本平台」的版本信息；拿不到返回 null（调用方负责报可读错误，不能当成「已是最新」）。
 *
 * 规则（P2-5）：
 * 1. `platforms[platform]` 优先（大小写不敏感）；
 * 2. 否则看顶层：**请求为 null（Android 旧路径）**时，顶层 `platform` 为空或等于 `android` 才可用；
 *    **请求非空**时，顶层 `platform` 必须与请求相等才可用 —— 所以桌面请求 `windows` 永远拿不到
 *    旧扁平清单里的那个 APK（宁可报「暂无 windows 版本」，也不能把 APK 当 Windows 包推给用户）；
 * 3. 请求为 null 且顶层不可用时，再看 `platforms.android`（P3 可能只写分区、不写顶层）。
 */
fun UpdateInfo.forPlatform(platform: String?): UpdateInfo? {
    val requested = platform?.trim()?.takeIf { it.isNotEmpty() }
    if (requested != null) {
        platforms.entries.firstOrNull { it.key.equals(requested, ignoreCase = true) }?.let { (key, value) ->
            return value.asUpdateInfo(platform = key)
        }
    }
    val topPlatform = this.platform?.trim()?.takeIf { it.isNotEmpty() }
    val topUsable = if (requested == null) {
        topPlatform == null || topPlatform.equals(UPDATE_PLATFORM_ANDROID, ignoreCase = true)
    } else {
        topPlatform != null && topPlatform.equals(requested, ignoreCase = true)
    }
    if (topUsable && (versionName.isNotBlank() || versionCode > 0)) return this
    if (requested == null) {
        platforms.entries.firstOrNull { it.key.equals(UPDATE_PLATFORM_ANDROID, ignoreCase = true) }
            ?.let { (key, value) -> return value.asUpdateInfo(platform = key) }
    }
    return null
}

/** 分区 → 与 [UpdateInfo] 同形的扁平对象（platforms 留空，避免再嵌套一层） */
private fun UpdatePlatformInfo.asUpdateInfo(platform: String): UpdateInfo = UpdateInfo(
    versionName = versionName,
    versionCode = versionCode,
    body = body,
    downloadUrl = downloadUrl,
    publishedAt = publishedAt,
    sha256 = sha256,
    size = size,
    platform = platform,
)


/**
 * 多个镜像都成功时选最新：`publishedAt` 降序 → `versionCode` 降序 → 候选原顺序。
 *
 * 为什么不能「第一个成功就返回」：jsDelivr 对 `@main` 的缓存最长 12h，
 * 很可能成功但内容是旧的，进而把「有新版本」误判成「已是最新」。
 * 空列表是调用方 bug，直接抛，不做静默兜底。
 */
internal fun pickNewestUpdate(candidates: List<MirroredFetch<UpdateInfo>>): MirroredFetch<UpdateInfo> {
    require(candidates.isNotEmpty()) { "pickNewestUpdate 需要至少一个候选" }
    // sortedWith 是稳定排序 ⇒ publishedAt / versionCode 全相同时保持候选原顺序
    return candidates.sortedWith(
        compareByDescending<MirroredFetch<UpdateInfo>> { it.value.publishedAt.orEmpty() }
            .thenByDescending { it.value.versionCode },
    ).first()
}

