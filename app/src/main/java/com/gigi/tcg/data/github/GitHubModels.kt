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


/** 仓库内静态版本文件（main 分支 update.json） */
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

