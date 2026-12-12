// 更新检查（V9-D，数据层预留，UI 接线由后续棒做）。
// 双路径设计：main 分支 update.json 走镜像（优先：jsDelivr 实测最快最稳，且能带 APK 直链），
// 失败再回落 api.github.com/releases/latest（直连实测 200，但只有真的发过 release 才有效）。
// 「无更新」是正常路径不抛异常；只有两条路径全失败才抛，由调用方决定静默还是提示。
//
// P2-5：本文件从 :app 下沉 :shared（Android 与桌面同一套检查逻辑），两处平台化改造：
//   · android.util.Log → GigiLog（shared 的唯一日志门面，桌面会被换成文件 sink）；
//   · check(platform) 增平台过滤：清单按 `platforms.<key>` 分区，桌面请求 `windows` 时**绝不**
//     回落到顶层的 Android APK，取不到就抛可读 IOException（不能误报「已是最新」）。
// 包名与类名逐字不变 ⇒ app 侧调用点零改动（Android 仍调无参 check()）。

package com.gigi.tcg.data.github

import com.gigi.tcg.platform.GigiLog
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient


class UpdateChecker(
    private val api: GitHubApi,
    private val currentVersionName: String,
    private val currentVersionCode: Int,
) {
    /** 与 MihoyoClient / AuthManager 一致的注入形态：容器里只有 OkHttpClient + Json */
    constructor(
        http: OkHttpClient,
        json: Json,
        currentVersionName: String,
        currentVersionCode: Int,
    ) : this(GitHubApi(http, json), currentVersionName, currentVersionCode)

    /** 走 api.github.com/repos/{owner}/{repo}/releases/latest（实测直连 200） */
    suspend fun checkGitHubRelease(): GitHubRelease = api.fetchLatestRelease()

    /** 走镜像读 main 分支 update.json（没发 release 时的备份路径） */
    suspend fun fetchUpdateInfoMirror(): UpdateInfo = api.fetchUpdateInfo().value

    /**
     * 综合判定：镜像优先，失败回落官方 API。
     * 任一路径给出结论即返回，不再打第二个请求（两条都问一遍只会加倍慢）。
     *
     * V39-H：镜像路径改为**并行拉全部候选再按 publishedAt 择优**。
     * 只取第一个成功会踩 jsDelivr @main 缓存（最长 12h）的坑：
     * 镜像 200 但清单是旧的，会把「有新版本」误判成「已是最新」。
     *
     * @param platform 目标平台分区（`windows` / `android` / …）。null = 本平台不放分区，
     *   沿用旧扁平清单（Android 的历史路径，行为与 P2-5 前逐字相同）。
     */
    suspend fun check(platform: String? = null): UpdateCheckResult = withContext(Dispatchers.IO) {
        val mirror = ioCatching { api.fetchUpdateInfoCandidates() }
        val candidates = mirror.getOrNull()
        if (candidates.isNullOrEmpty()) {
            logFailure("update.json 镜像路径", mirror.exceptionOrNull())
        } else {
            // 先按平台分区过滤候选，再在能代表本平台的候选里择优（镜像各自可能缓存了不同版本）
            val scoped = candidates.mapNotNull { candidate ->
                candidate.value.forPlatform(platform)?.let { MirroredFetch(it, candidate.source) }
            }
            if (scoped.isEmpty()) {
                // 清单里没有本平台分区：这是「拿不到信息」，不是「已是最新」
                throw IOException(missingPlatformMessage(platform))
            }
            val selected = pickNewestUpdate(scoped)
            val info = selected.value
            val hasUpdate = decideUpdate(info)
            GigiLog.i(
                TAG,
                "平台=${platform ?: "legacy"} 镜像候选=${candidates.joinToString(",") { it.source }} " +
                    "选中=${selected.source} " +
                    "远端=${info.versionName}/${info.versionCode} 本机=$currentVersionName/$currentVersionCode → hasUpdate=$hasUpdate",
            )
            return@withContext UpdateCheckResult(
                hasUpdate = hasUpdate,
                latestVersionName = info.versionName.takeIf { it.isNotBlank() },
                latestVersionCode = info.versionCode.takeIf { it > 0 },
                releaseNotes = info.body,
                downloadUrl = safeDownloadUrl(info.downloadUrl),
                source = selected.source,
                sha256 = info.sha256,
            )
        }

        val release = ioCatching { api.fetchLatestRelease() }
        // 仓库还没发过 release 时 GitHub 回 404，那是「暂无版本」的正常状态，不算故障
        if (release.exceptionOrNull()?.let(::isNotFound) == true) {
            GigiLog.i(TAG, "仓库尚无 release，无更新可判")
            return@withContext UpdateCheckResult(false, null, null, null, GITHUB_RELEASES_URL, SOURCE_NONE)
        }
        val latest = release.getOrNull()
        if (latest != null) {
            val hasUpdate = !latest.draft && isNewerVersion(latest.tagName, currentVersionName)
            GigiLog.i(TAG, "$SOURCE_API tag=${latest.tagName} 本机=$currentVersionName → hasUpdate=$hasUpdate")
            return@withContext UpdateCheckResult(
                hasUpdate = hasUpdate,
                latestVersionName = latest.tagName.takeIf { it.isNotBlank() },
                latestVersionCode = null,
                releaseNotes = latest.body,
                downloadUrl = safeDownloadUrl(latest.htmlUrl),
                source = SOURCE_API,
            )
        }
        logFailure("releases/latest 路径", release.exceptionOrNull())
        throw IOException(
            "更新检查失败：镜像与 API 两条路径均不可用（${mirror.exceptionOrNull()?.javaClass?.simpleName} / ${release.exceptionOrNull()?.javaClass?.simpleName}）",
        )
    }

    /** 清单里没有该平台分区时的可读错误（UI 会把它当 Failed 的 detail 展示） */
    private fun missingPlatformMessage(platform: String?): String = platformMissingMessage(platform)

    /**
     * 清单里的下载地址必须过白名单；不可信地址一律回落到 Releases 页，
     * 绝不把第三方镜像塞来的任意 URL 直接交给系统下载器。
     */
    private fun safeDownloadUrl(raw: String?): String {
        val url = raw?.trim().orEmpty()
        if (url.isEmpty()) return GITHUB_RELEASES_URL
        if (UpdateUrlPolicy.isTrustedDownloadUrl(url)) return url
        GigiLog.w(TAG, "拒绝不可信下载地址：$url")
        return GITHUB_RELEASES_URL
    }

    /**
     * 当前版本可见的公告（min/maxVersion 过滤）。
     * 「同 id 不再重复提示」的已读记录属于 UI/持久化职责，本方法不管，避免数据层藏状态。
     */
    suspend fun announcementsForCurrentVersion(): List<Announcement> =
        api.fetchAnnouncements().value.filter { shouldShowAnnouncement(it, currentVersionName) }

    /**
     * update.json 判定：versionName 可比时以它为准；判不出来（字段缺失或写成 "next" 之类）
     * 才退化到 versionCode。两条都给不出结论时返回 false（不误报）。
     */
    private fun decideUpdate(info: UpdateInfo): Boolean {
        if (info.versionName.isNotBlank()) {
            return isNewerVersion(info.versionName, currentVersionName)
        }
        return info.versionCode > 0 && info.versionCode > currentVersionCode
    }

    private fun isNotFound(error: Throwable): Boolean =
        error is IOException && error.message?.startsWith("HTTP 404") == true

    private fun logFailure(label: String, error: Throwable?) {
        if (error != null && error !is CancellationException) {
            GigiLog.w(TAG, "$label 失败：${error.javaClass.simpleName}: ${error.message}")
        }
    }

    /**
     * 只兜网络/解析异常的 catch：runCatching 会连 CancellationException 一起吞掉，
     * 那样取消协程会被误判成「一次失败的请求」继续往下走，故必须原样上抛。
     */
    private inline fun <T> ioCatching(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            Result.failure(error)
        }

    companion object {
        const val TAG: String = "GIGI.UpdateChecker"
        const val SOURCE_API: String = "api:github"
        const val SOURCE_NONE: String = "none"
    }
}

/**
 * 清单里没有需要平台分区时的可读错误文案（P2-5）。
 * 单独抽出来是因为这是「不能误报已是最新」的**唯一出口**：UI 会原样显示这段文字，
 * 所以它必须点名平台、并指出 update.json 的哪个键没配。
 */
internal fun platformMissingMessage(platform: String?): String =
    if (platform.isNullOrBlank()) {
        "更新检查失败：清单里没有可用的版本信息"
    } else {
        "清单暂无 $platform 平台版本（update.json 的 platforms.$platform 未配置）"
    }
