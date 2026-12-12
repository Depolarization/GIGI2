// P1-4a：桌面壳的 GigiContainer 适配（只为「排行榜」这一条竖切提供最小可用容器）。
//
// 为什么要这一层：RankRoute/RankViewModel 迁进 :shared 后要求的是 GigiContainer（平台无关契约），
// 而 DesktopAppContainer 是 P0 期的手工装配体（只装载网络/凭据/两页取数口），并不实现该契约。
// 本棒的口径是「验证跨模块 UI 能编译能起」，不是「桌面接入真实榜单数据」：
// - 真能提供的（json / authManager / credentialStore）直接委托 DesktopAppContainer；
// - 榜单取数通道（凭据 + 排行榜接口）留到 P2 桌面数据层，这里抛一个**带人话文案**的 ApiError，
//   于是页面上看到的是明确的「待接入」错误态 + 可用的重试按钮，而不是一个假 Loading；
// - 组牌器/卡牌详情/关于页的 7 个端口桌面侧尚未接线，一律抛 UnsupportedOperationException
//   （这些入口在桌面壳里还是 P0 占位，不会被触达；P2-4 接桌面实现时逐个替换）。
package com.gigi.tcg.desktop

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.API_ERROR_KIND_RETCODE
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.CredentialVault
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.UpdateCheckResult
import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRolesData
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
import com.gigi.tcg.data.model.OtherHomePageData
import com.gigi.tcg.data.model.RankData
import com.gigi.tcg.data.repo.Catalog
import com.gigi.tcg.data.repo.RankTab
import com.gigi.tcg.data.repo.WikiListData
import com.gigi.tcg.di.AnnouncementReadStore
import com.gigi.tcg.di.BugReportPort
import com.gigi.tcg.di.CardsquarePort
import com.gigi.tcg.di.DeckDraftPort
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.di.GigiRepositoryPort
import com.gigi.tcg.di.ImageSaverPort
import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.di.UpdateDownloaderPort
import com.gigi.tcg.di.QrAlbumPort
import com.gigi.tcg.di.UpdateCheckPort
import com.gigi.tcg.domain.CardDetailCache
import com.gigi.tcg.domain.deck.DeckDraft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** 桌面侧「未接入」统一文案：直接当 ErrorState 的正文显示，用户能看懂这是待办不是网络故障 */
internal const val DESKTOP_RANK_PENDING_TEXT = "桌面端排行榜数据通道待 P2 接入，本页仅用于验证跨模块 UI"

class DesktopGigiContainer(private val desktop: DesktopAppContainer) : GigiContainer {

    override val json: Json get() = desktop.json

    override val authManager: AuthManager get() = desktop.auth

    override val credentialStore: CredentialVault get() = desktop.store

    override val cardDetailCache: CardDetailCache = CardDetailCache()

    override val appVersionName: String = "desktop-preview"

    /** P1-4c：桌面端还没有自己的版本号注入链，先给 0（关于页只展示、不参与判定） */
    override val appVersionCode: Int = 0

    // ===== 榜单取数：唯一真正被本棒 UI 触达的端口 =====

    override val repo: GigiRepositoryPort = object : GigiRepositoryPort {

        override suspend fun fetchRankCached(uid: String, server: ServerId, tab: RankTab, force: Boolean): RankData =
            throw ApiError(
                kind = API_ERROR_KIND_RETCODE,
                message = DESKTOP_RANK_PENDING_TEXT,
            )

        // 其余 14 个取数口本棒不触达（桌面壳没有对应页面），一律抛未实现以免静默返回假数据
        override suspend fun fetchLoginInfo(server: ServerId): LoginInfoData = notWired()

        override suspend fun fetchOtherHomePage(code: String, myUid: String, server: ServerId): OtherHomePageData =
            notWired()

        override suspend fun fetchCardDetail(entryPageId: Int): EntryPageData = notWired()

        override suspend fun fetchCardWikiListCached(force: Boolean): WikiListData = notWired()

        override suspend fun fetchGcgCardListCached(uid: String, server: ServerId, force: Boolean): GcgCardListData =
            notWired()

        override suspend fun fetchGcgBasicInfo(uid: String, server: ServerId, force: Boolean): GcgBasicInfoData? =
            notWired()

        override suspend fun fetchMyHomePageCached(uid: String, server: ServerId, force: Boolean): MyHomePageData =
            notWired()

        override suspend fun fetchGameRecordsCached(uid: String, server: ServerId, force: Boolean): GameRecordsData =
            notWired()

        override suspend fun fetchGcgDeckListCached(uid: String, server: ServerId, force: Boolean): GcgDeckListData =
            notWired()

        override suspend fun fetchGcgCardBackListCached(
            uid: String,
            server: ServerId,
            force: Boolean,
        ): GcgCardBackListData = notWired()

        override suspend fun fetchGcgMatchListCached(uid: String, server: ServerId, force: Boolean): GcgMatchListData =
            notWired()

        override suspend fun fetchGcgChallengeScheduleCached(
            uid: String,
            server: ServerId,
            force: Boolean,
        ): GcgChallengeScheduleData = notWired()

        override suspend fun fetchGcgChallengeRecordCached(
            uid: String,
            server: ServerId,
            scheduleId: Int,
            force: Boolean,
        ): GcgChallengeRecordData = notWired()

        override fun clearPrivateCache() = Unit
    }

    // ===== 会话/账户内存态：桌面壳是「扫码登录才建会话」，本棒不接登录，
    // 因此 sessionUid 给一个占位值，好让排行榜真的走一次「请求 → 错误态」，
    // 从而把 TabRow / Pager / ErrorState / 重试 这一整条链路渲染出来（而不是停在 Loading）。

    private val _sessionUid = MutableStateFlow<String?>("desktop-preview")
    override val sessionUid: StateFlow<String?> = _sessionUid.asStateFlow()

    private val _currentServer = MutableStateFlow(ServerId.DEFAULT)
    override val currentServer: StateFlow<ServerId> = _currentServer.asStateFlow()

    private val _accounts = MutableStateFlow<List<StoredAccount>>(emptyList())
    override val accounts: StateFlow<List<StoredAccount>> = _accounts.asStateFlow()

    private val _activeAccountUid = MutableStateFlow<String?>(null)
    override val activeAccountUid: StateFlow<String?> = _activeAccountUid.asStateFlow()

    override fun selectServer(server: ServerId) {
        _currentServer.value = server
    }

    override fun updateSession(uid: String?) {
        _sessionUid.value = uid
    }

    override fun refreshAccounts() {
        _accounts.value = runCatching { desktop.store.accounts() }.getOrDefault(emptyList())
    }

    override fun activateAccount(uid: String): Boolean = false

    // ===== P1-3b 的 7 个端口：桌面侧尚未接线（对应页面仍是 P0 占位） =====

    override val cardsquare: CardsquarePort = object : CardsquarePort {
        override suspend fun roles(force: Boolean): Catalog<CardsquareRolesData> = notWired()

        override suspend fun actionCards(roleIds: Collection<Int>, force: Boolean): Catalog<CardsquareActionsData> =
            notWired()

        override suspend fun decodeCode(code: String): CardsquareDecodeData = notWired()

        override suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String = notWired()
    }

    override val deckDraftStore: DeckDraftPort = object : DeckDraftPort {
        override fun load(): DeckDraft = notWired()

        override fun save(draft: DeckDraft) = notWired()
    }

    override val imageSaver: ImageSaverPort = object : ImageSaverPort {
        override suspend fun saveImage(
            url: String,
            name: String,
            extension: String,
            mimeType: String,
            subDir: String?,
            accountUid: String?,
        ): String? = notWired()
    }

    /** P2 待接：桌面还没有「落盘到用户图片目录」的实现，关于页的更新下载也还没接 */
    override val updateDownloader: UpdateDownloaderPort? = null

    /** P2 待接：桌面偏好只存进程内存（重启不保留），等有配置文件落点再接 */
    override val uiPrefs: UiPrefsPort = object : UiPrefsPort {
        private val map = mutableMapOf<String, String>()

        override fun get(key: String): String? = map[key]

        override fun put(key: String, value: String) {
            map[key] = value
        }
    }

    override val qrAlbum: QrAlbumPort = object : QrAlbumPort {
        override suspend fun saveQrPng(payload: androidx.compose.ui.graphics.ImageBitmap, baseName: String, subDir: String): String? =
            notWired()

        override suspend fun deleteSavedQr(handle: String?) = notWired()

        override fun albumRelativePath(subDir: String): String = notWired()
    }

    override val updateCheck: UpdateCheckPort = object : UpdateCheckPort {
        override suspend fun check(): UpdateCheckResult = notWired()

        override suspend fun announcementsForCurrentVersion(): List<Announcement> = notWired()
    }

    override val bugReport: BugReportPort = object : BugReportPort {
        override fun buildIssueUrl(summary: String): String = notWired()

        override fun buildCopyableReport(): String = notWired()
    }

    override val announcementReads: AnnouncementReadStore = object : AnnouncementReadStore {
        override fun readIds(): Set<String> = emptySet()

        override fun markRead(id: String) = Unit
    }

    // 返回 Nothing ⇒ 任何 `= notWired()` 的赋值点都能通过类型检查（也省掉泛型推断）
    private fun notWired(): Nothing =
        throw UnsupportedOperationException("桌面端该能力尚未接线（P1-4a 只做排行榜竖切，P2-4 再接）")
}
