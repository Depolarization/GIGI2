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

/**
 * 一次落盘的结果（P2-4：把「保存成功 / 用户取消」从 `String?` 里拆出来）。
 *
 * 为什么不能继续用 `String?`：null 同时表示三件不同的事 —— Android API<29「已保存但没有句柄」
 * （要提示成功，只是没得「查看」）、桌面用户点了取消（**必须完全静默**）、以及实现没接（假成功）。
 * 语义收敛为两个分支：
 * - [Saved]：字节已落盘。`handle` = 可回指的句柄 —— Android 是 MediaStore uri，桌面是绝对路径；
 *   `handle == null` 仅表示「已保存但平台给不出句柄」，调用方仍按成功处理（只少一个「查看」入口）。
 * - [Cancelled]：用户主动取消（桌面文件对话框）⇒ 不提示、不关闭、不复位错误态。
 * 失败仍走异常（异常 message 就是已本地化的可读文案），保持三端调用点的 try/catch 不变。
 */
sealed interface ImageSaveResult {

    data class Saved(val handle: String?) : ImageSaveResult

    data object Cancelled : ImageSaveResult
}

/** [ImageSaveResult.Saved] 才出「成功」提示；`Cancelled` 一律静默（调用点的唯一判据） */
val ImageSaveResult.announcesSuccess: Boolean
    get() = this is ImageSaveResult.Saved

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
    ): ImageSaveResult
}

/** 二维码专有的相册通道（登录页 V27-E） */
interface QrAlbumPort {

    /**
     * 保存二维码 PNG。位图沿用状态机持有的同一实例，不重新编码。
     * @return [ImageSaveResult.Saved.handle] = 入库句柄（Android 为 MediaStore uri 串，API 24-28 无条目时为 null
     *   ⇒ 无从删除；桌面为绝对路径）
     */
    suspend fun saveQrPng(payload: ImageBitmap, baseName: String, subDir: String): ImageSaveResult

    /** 静默删除已保存的二维码（登录成功那一刻调用；实现须吞掉一切异常） */
    suspend fun deleteSavedQr(handle: String?)

    /** 相册相对路径（Toast 文案参数），如 Pictures/GIGI/二维码 */
    fun albumRelativePath(subDir: String): String
}

/** 更新检查（镜像优先、失败回落 GitHub API；判定实现见 shared data/github/UpdateChecker） */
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

/**
 * 更新包的「系统下载器」通道（P1-4c）。关于页要判断某个链接是不是可直下的**安装包/压缩包**，
 * 以及把它交给本平台的下载通道——Android = DownloadManager（通知栏进度、完成后可点安装），
 * 桌面 = DesktopUpdateDownloader（OkHttp 下载到 `~/Downloads/GIGI`，sha256 校验后资源管理器选中）。
 *
 * P2-5：`isDirectApk` → `isDirectAsset`。名字去平台化是因为桌面发的是 `.zip`；
 * 各实现只认自己的后缀（Android = `.apk`，桌面 = `.zip`），语义不变。
 */
interface UpdateDownloaderPort {

    /** 是否「可直接交给本平台下载通道的文件直链」（判据只看 path 末段后缀） */
    fun isDirectAsset(url: String): Boolean

    /**
     * 入队下载。@return true = 下载真的启动了；**false 表示没启动**，调用方必须回落浏览器，
     * 绝不能把 false 当成「已开始下载」而静默。
     */
    fun enqueue(candidates: List<String>, versionName: String?, expectedSha256: String?): Boolean
}
/**
 * 轻量 UI 偏好（P1-4c）：组牌器「行动牌布局」这类**纯界面记忆**原先直接写 SharedPreferences。
 * 改成端口后页面只认 key/value；Android 依旧是 SharedPreferences（同名文件），
 * 桌面用进程内 Properties（重启不保留 —— 桌面还没有偏好落盘实现，记 P2）。
 */
interface UiPrefsPort {
    fun get(key: String): String?
    fun put(key: String, value: String)
}