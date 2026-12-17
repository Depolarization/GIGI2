// P1-3：ViewModel 去 Android 化的**容器契约**。
//
// 背景：9 个携带 Application 的 VM 原来都靠 `(app as GigiApp).container` 直接拿 AppContainer（拿着
// android Context 的具体类）。要让它们搬进 :shared 的 JVM 族源集，必须把「VM 需要什么」抽成
// 平台无关的接口：repo 用端口（[GigiRepositoryPort] 等），账户/会话用 StateFlow，平台能力
// （二维码落相册等）用端口。Android 侧由 AppContainer 实现，桌面侧由 DesktopAppContainer 实现。
//
// 🔴 红线：本文件及所有迁移后的 VM 不得出现 `android.*`，也不得引用 `com.gigi.tcg.R`。

package com.gigi.tcg.di

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.CredentialVault
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.model.EntryPageData
import com.gigi.tcg.data.model.GameRecordsData
import com.gigi.tcg.data.model.GcgBasicInfoData
import com.gigi.tcg.data.model.GcgCardBackListData
import com.gigi.tcg.data.model.GcgCardListData
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.data.model.GcgChallengeScheduleData
import com.gigi.tcg.data.model.GcgDeckListData
import com.gigi.tcg.data.model.GcgMatchListData
import com.gigi.tcg.data.model.LoginInfoData
import com.gigi.tcg.data.model.MyHomePageData
import com.gigi.tcg.data.model.RankData
import com.gigi.tcg.data.model.OtherHomePageData
import com.gigi.tcg.data.repo.RankTab
import com.gigi.tcg.data.repo.WikiListData
import com.gigi.tcg.domain.CardDetailCache
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

/**
 * ViewModel 侧的依赖容器。
 *
 * 只暴露「VM 真正用到」的成员，不是 AppContainer 的镜像：新增成员必须同时给出 VM 调用点，
 * 否则就是在替后续棒提前设计接口。
 */
interface GigiContainer {

    /** 带凭据的米游社主通道（账户数据）。叫 repo 而非 repository：:app 的 AppContainer 仍保留
     *  具体类型的 repository 给未迁移的页面用，两者不能同名 */
    val repo: GigiRepositoryPort

    val authManager: AuthManager

    /** 凭据库（平台无关契约；Android=Keystore，桌面=DPAPI） */
    val credentialStore: CredentialVault

    /** 详情解析结果缓存（容器级，跨 VM 生命周期） */
    val cardDetailCache: CardDetailCache

    // ===== P1-3b：组牌器 / 卡牌详情 / 登录 / 关于页的端口（实现均在 :app） =====

    /** JSON 编解码器（CardDetailParser 需要；与容器内其它组件同一实例） */
    val json: Json

    /** 卡牌广场公开目录 + 分享码编解码 */
    val cardsquare: CardsquarePort

    /** 组牌器图片导入：本地卡组图识别（官方目录特征索引按需同步） */
    val deckImageImport: DeckImageImportPort

    /** 组牌草稿持久化 */
    val deckDraftStore: DeckDraftPort

    /** 网络图片 → 相册（卡牌详情保存） */
    val imageSaver: ImageSaverPort

    /** 二维码落相册 / 删除（登录页） */
    val qrAlbum: QrAlbumPort

    /** 更新检查 + 公告拉取（关于页） */
    val updateCheck: UpdateCheckPort

    /** Bug 上报正文 / 链接（关于页） */
    val bugReport: BugReportPort

    /** 公告已读持久化（关于页） */
    val announcementReads: AnnouncementReadStore

    /** 应用版本名（关于页公告过滤用；Android 取 BuildConfig.VERSION_NAME） */
    val appVersionName: String

    /** 应用版本号（关于页「版本」行展示 name (code)） */
    val appVersionCode: Int

    /**
     * 系统下载器通道（关于页「去下载」）。P1-4c：null = 本平台没有系统下载器
     * （桌面端），对话框据此直接回落「用浏览器打开」，不弹「已开始下载」的假成功。
     */
    val updateDownloader: UpdateDownloaderPort?

    /** 纯界面偏好（组牌器行动牌布局等）；Android = SharedPreferences，桌面 = 进程内 */
    val uiPrefs: UiPrefsPort

    // ===== 会话/账户内存态（只读投影） =====

    val sessionUid: StateFlow<String?>

    val currentServer: StateFlow<ServerId>

    val accounts: StateFlow<List<StoredAccount>>

    val activeAccountUid: StateFlow<String?>

    // ===== 会话/账户内存态（写入口，语义与 AppContainer 完全一致） =====

    fun selectServer(server: ServerId)

    fun updateSession(uid: String?)

    /** 从凭据区刷新账户内存态（只读不落盘，决策见 app 的 planAccountRefresh） */
    fun refreshAccounts()

    /** 激活账户：置激活 + 同步 sessionUid/服务器 + 刷新账户态；返回是否成功 */
    fun activateAccount(uid: String): Boolean
}

/**
 * 主通道端口（GigiRepository 的 VM 可见子集）。
 *
 * 方法签名与 `app/.../data/repo/GigiRepository` **逐字一致**（含默认参数），这样 VM 里的调用
 * 表达式搬过去一个字都不用改。实现由 app 的 [AppContainer] 用适配器委托给真身，
 * 桌面侧将来接自己的实现。
 */
interface GigiRepositoryPort {

    suspend fun fetchLoginInfo(server: ServerId): LoginInfoData

    suspend fun fetchOtherHomePage(code: String, myUid: String, server: ServerId): OtherHomePageData

    suspend fun fetchCardDetail(entryPageId: Int): EntryPageData

    suspend fun fetchCardWikiListCached(force: Boolean = false): WikiListData

    suspend fun fetchGcgCardListCached(uid: String, server: ServerId, force: Boolean = false): GcgCardListData

    suspend fun fetchGcgBasicInfo(uid: String, server: ServerId, force: Boolean = false): GcgBasicInfoData?

    suspend fun fetchMyHomePageCached(uid: String, server: ServerId, force: Boolean = false): MyHomePageData

    suspend fun fetchGameRecordsCached(uid: String, server: ServerId, force: Boolean = false): GameRecordsData

    suspend fun fetchGcgDeckListCached(uid: String, server: ServerId, force: Boolean = false): GcgDeckListData

    suspend fun fetchGcgCardBackListCached(uid: String, server: ServerId, force: Boolean = false): GcgCardBackListData

    suspend fun fetchGcgMatchListCached(uid: String, server: ServerId, force: Boolean = false): GcgMatchListData

    suspend fun fetchGcgChallengeScheduleCached(
        uid: String,
        server: ServerId,
        force: Boolean = false,
    ): GcgChallengeScheduleData

    /**
     * 排行榜（巅峰/赛事两 Tab）。P1-4a 追加：RankViewModel 迁入 shared 后要经端口取数，
     * 签名与 `GigiRepository.fetchRankCached` 逐字一致（含默认参数）。
     */
    suspend fun fetchRankCached(uid: String, server: ServerId, tab: RankTab, force: Boolean = false): RankData

    suspend fun fetchGcgChallengeRecordCached(
        uid: String,
        server: ServerId,
        scheduleId: Int,
        force: Boolean = false,
    ): GcgChallengeRecordData

    /** 退出登录后清进程级私有缓存（首页 profile/records 等） */
    fun clearPrivateCache()
}
