// P1-3b：落盘 / 更新检查 / 公告 / Bug 上报的 VM 端口。
//
// 四条链在 app 侧都握着 Context（MediaStore、SharedPreferences、BuildConfig 版本号、
// 设备信息），因此 :shared 只声明「VM 需要什么」，实现留在 :app：
// - [ImageSaverPort]      → CardImageSaver（卡牌详情保存卡面 / 技能图标）
// - [QrAlbumPort]         → CardImageSaver + contentResolver（登录二维码落相册 / 登录成功删除）
// - [UpdateCheckPort]     → UpdateChecker（更新检查 + 当前版本可见公告）
// - [BugReportPort]       → BugReporter（GitHub Issue 链接 / 可复制反馈正文）
// - [AnnouncementReadStore] → AnnouncementStore（公告已读持久化）

package com.gigi.tcg.di

import androidx.compose.ui.graphics.ImageBitmap
import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.UpdateCheckResult

/** 网络图片 → 相册。失败抛异常（调用方按异常文案提示） */
interface ImageSaverPort {

    /**
     * 直链下载并落相册。
     * @param subDir 类型子目录（已本地化的目录名），null = 落相册根
     * @param accountUid 再挂一级 UID 目录；null/空串逐级省略
     */
    suspend fun saveImage(
        url: String,
        name: String,
        extension: String,
        mimeType: String,
        subDir: String?,
        accountUid: String?,
    )
}

/** 二维码专有的相册通道（登录页 V27-E） */
interface QrAlbumPort {

    /**
     * 保存二维码 PNG。位图沿用状态机持有的同一实例，不重新编码。
     * @return 入库句柄（Android 为 MediaStore uri 串；API 24-28 无条目时为 null ⇒ 无从删除）
     */
    suspend fun saveQrPng(payload: ImageBitmap, baseName: String, subDir: String): String?

    /** 静默删除已保存的二维码（登录成功那一刻调用；实现须吞掉一切异常） */
    suspend fun deleteSavedQr(handle: String?)

    /** 相册相对路径（Toast 文案参数），如 Pictures/GIGI/二维码 */
    fun albumRelativePath(subDir: String): String
}

/** 更新检查（镜像优先、失败回落 GitHub API，判定逻辑留在 app 数据层） */
interface UpdateCheckPort {
    suspend fun check(): UpdateCheckResult

    /** 当前版本可见的公告（版本区间过滤由数据层做，已读过滤在 VM） */
    suspend fun announcementsForCurrentVersion(): List<Announcement>
}

/** Bug 上报（正文里的设备 / 版本信息由 app 实现补） */
interface BugReportPort {
    fun buildIssueUrl(summary: String): String
    fun buildCopyableReport(): String
}

/** 公告已读持久化 */
interface AnnouncementReadStore {
    fun readIds(): Set<String>
    fun markRead(id: String)
}
