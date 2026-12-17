// P1-4d：桌面壳的 GigiContainer 实现 —— 取数链路全部接真（P1-4a 的桩已删除）。
//
// 装配口径与 Android 的 AppContainer 完全一致（同一份 GigiRepository / CardsquareRepository /
// ContainerSessionRefresher / planAccountRefresh，全部住在 :shared）：
//   repo          = GigiRepository(MihoyoClientEnvelopeTransport(desktop.client), DesktopWikiDiskCache, json,
//                                   sessionRefresher = ContainerSessionRefresher(desktop.store ↔ desktop.auth))
//   cardsquare    = CardsquareRepository(MihoyoCardsquareTransport(desktop.client), DesktopCardsquareDiskCache, json)
//   deckDraftStore= DesktopDeckDraftStore(%APPDATA%\GIGI)
//   会话/账户态   = 凭据库（DPAPI）+ planAccountRefresh，与 Android 同一套兜底
//
// P2-4：图片保存（卡面/卡背/技能图标）与二维码落盘真身（DesktopImageSaver）。
// P2-5：更新检查（UpdateChecker.check("windows")）与 Windows ZIP 下载（DesktopUpdateDownloader）
//       接真 —— P1-4c 遗留的两处 P2 桩已全部删除。

package com.gigi.tcg.desktop

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.MihoyoClient
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.CredentialIndex
import com.gigi.tcg.data.auth.CredentialVault
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.cache.DesktopAnnouncementReadStore
import com.gigi.tcg.data.cache.DesktopCardsquareDiskCache
import com.gigi.tcg.data.cache.DesktopDeckDraftStore
import com.gigi.tcg.data.cache.DesktopUiPrefsStore
import com.gigi.tcg.data.cache.DesktopWikiDiskCache
import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.UPDATE_PLATFORM_WINDOWS
import com.gigi.tcg.data.github.UpdateCheckResult
import com.gigi.tcg.data.github.UpdateChecker
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.data.repo.ContainerSessionRefresher
import com.gigi.tcg.data.repo.GigiRepository
import com.gigi.tcg.data.repo.MihoyoCardsquareTransport
import com.gigi.tcg.data.repo.MihoyoClientEnvelopeTransport
import com.gigi.tcg.data.repo.SessionRefresher
import com.gigi.tcg.data.update.DesktopUpdateDownloader
import com.gigi.tcg.data.update.defaultDownloadsRoot
import com.gigi.tcg.di.AccountRefreshPlan
import com.gigi.tcg.di.AnnouncementReadStore
import com.gigi.tcg.di.BugReportPort
import com.gigi.tcg.di.CardsquarePort
import com.gigi.tcg.di.CardsquarePortAdapter
import com.gigi.tcg.di.DeckDraftPort
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.di.GigiRepositoryPort
import com.gigi.tcg.di.GigiRepositoryPortAdapter
import com.gigi.tcg.di.ImageSaverPort
import com.gigi.tcg.di.QrAlbumPort
import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.di.UpdateCheckPort
import com.gigi.tcg.di.UpdateDownloaderPort
import com.gigi.tcg.di.planAccountRefresh
import com.gigi.tcg.domain.CardDetailCache
import com.gigi.tcg.platform.DesktopBugReport
import com.gigi.tcg.platform.DesktopReveal
import com.gigi.tcg.platform.Platform
import com.gigi.tcg.ui.platform.DesktopImageSaver
import com.gigi.tcg.ui.platform.awtChooseImageTarget
import com.gigi.tcg.ui.platform.defaultPicturesRoot
import com.gigi.tcg.ui.platform.downloadBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

class DesktopGigiContainer(private val desktop: DesktopAppContainer) : GigiContainer {

    override val json: Json get() = desktop.json

    override val authManager: AuthManager get() = desktop.auth

    override val credentialStore: CredentialVault get() = desktop.store

    override val cardDetailCache: CardDetailCache = CardDetailCache()

    override val appVersionName: String = Platform.env.versionName

    override val appVersionCode: Int = Platform.env.versionCode

    private val dataDir = Platform.env.dataDir

    // ===== 取数链路（全真） =====

    private val wikiDiskCache = DesktopWikiDiskCache(dataDir.resolve("cache"))

    private val apiTransport = MihoyoClientEnvelopeTransport(desktop.client)

    /** 静默续命真身：与 Android 同一个 ContainerSessionRefresher，只是凭据换 DPAPI（desktop.store） */
    private val sessionRefresher: SessionRefresher = ContainerSessionRefresher(
        accounts = { desktop.store.accounts() },
        activeUid = { desktop.store.activeUid() },
        refresh = { account -> desktop.auth.refreshStoredSession(account) },
        onRefreshed = { refreshed ->
            refreshAccounts()
            updateSession(refreshed.gameUid)
        },
    )

    val repository: GigiRepository = GigiRepository(
        transport = apiTransport,
        wikiDiskCache = wikiDiskCache,
        json = desktop.json,
        sessionRefresher = sessionRefresher,
    )

    override val repo: GigiRepositoryPort = GigiRepositoryPortAdapter(repository)

    private val cardsquareDiskCache = DesktopCardsquareDiskCache(dataDir.resolve("cache"))

    private val cardsquareRepository = CardsquareRepository(
        transport = MihoyoCardsquareTransport(desktop.client),
        diskCache = cardsquareDiskCache,
        json = desktop.json,
    )

    override val cardsquare: CardsquarePort = CardsquarePortAdapter(cardsquareRepository)

    override val deckImageImport: com.gigi.tcg.di.DeckImageImportPort by lazy {
        com.gigi.tcg.domain.deck.image.DeckImageImporter(
            cardsquare = cardsquare,
            http = desktop.http,
            cacheDir = dataDir.resolve("cache/deck-image"),
        )
    }

    override val deckDraftStore: DeckDraftPort = DesktopDeckDraftStore(dataDir)

    // ===== 会话/账户内存态：与 AppContainer 同一套语义（planAccountRefresh 兜底脏 activeUid） =====

    private val _sessionUid = MutableStateFlow<String?>(null)
    override val sessionUid: StateFlow<String?> = _sessionUid.asStateFlow()

    private val _currentServer = MutableStateFlow(ServerId.DEFAULT)
    override val currentServer: StateFlow<ServerId> = _currentServer.asStateFlow()

    private val _accounts = MutableStateFlow<List<StoredAccount>>(emptyList())
    override val accounts: StateFlow<List<StoredAccount>> = _accounts.asStateFlow()

    private val _activeAccountUid = MutableStateFlow<String?>(null)
    override val activeAccountUid: StateFlow<String?> = _activeAccountUid.asStateFlow()

    init {
        refreshAccounts()
    }

    override fun selectServer(server: ServerId) {
        _currentServer.value = server
    }

    override fun updateSession(uid: String?) {
        _sessionUid.value = uid
    }

    override fun refreshAccounts() {
        // DPAPI 索引损坏会抛（fail-fast 红线）：容器构造期不能因此崩壳，按未登录处理并留日志
        val stored = runCatching { desktop.store.accounts() }.getOrDefault(emptyList())
        val plan: AccountRefreshPlan = runCatching {
            planAccountRefresh(stored, desktop.store.activeUid())
        }.getOrDefault(AccountRefreshPlan(activeUid = null, server = ServerId.DEFAULT, uidToPersist = null))
        _accounts.value = stored
        plan.uidToPersist?.let { uid -> runCatching { desktop.store.setActiveUid(uid) } }
        _activeAccountUid.value = plan.activeUid
        _currentServer.value = plan.server
    }

    override fun activateAccount(uid: String): Boolean {
        val account = runCatching { desktop.store.accounts() }.getOrDefault(emptyList())
            .firstOrNull { it.uid == uid } ?: return false
        if (!CredentialIndex.isSafeUid(uid)) return false
        if (runCatching { desktop.store.cookieHeaderFor(uid) }.getOrNull() == null) return false
        desktop.store.setActiveUid(uid)
        updateSession(account.uid)
        selectServer(account.server())
        refreshAccounts()
        return true
    }

    // ===== 写盘 / 系统集成 =====
    //
    // P2-4：图片保存（卡面/卡背/技能图标）+ 二维码落盘已接真身（DesktopImageSaver：直链下载 →
    // FileDialog(SAVE) → 原子写；取消 ⇒ ImageSaveResult.Cancelled）。仍然「P2 待接」的只剩
    // 更新检查/下载两条（返回明确空实现：updateDownloader=null ⇒ 关于页回落浏览器）。

    private val imageSaverImpl = DesktopImageSaver(
        http = desktop.http,
        picturesRoot = defaultPicturesRoot(),
        chooseTarget = ::awtChooseImageTarget,
        fetchBytes = { url -> downloadBytes(desktop.http, url) },
    )

    override val imageSaver: ImageSaverPort = imageSaverImpl

    override val updateDownloader: UpdateDownloaderPort = DesktopUpdateDownloader(
        http = desktop.http,
        downloadsRoot = defaultDownloadsRoot(),
        reveal = DesktopReveal::select,
        dataDir = dataDir,
    )

    /** 组牌器布局等 UI 偏好：真身落 %APPDATA%\GIGI\ui_prefs.properties（原子写，键名同 Android） */
    override val uiPrefs: UiPrefsPort = DesktopUiPrefsStore(dataDir)

    /** 二维码落盘（P2-4）：不弹对话框，直接落 ~/Pictures/GIGI/二维码/扫码登录_yyyy-MM-dd.png */
    override val qrAlbum: QrAlbumPort = imageSaverImpl

    /**
     * 更新检查（P2-5 真身）：同一套 UpdateChecker，只在取数时带 `windows` 平台分区。
     * 公告沿用同一个 checker（版本区间过滤口径与本机版本名一致）。
     */
    private val updateChecker = UpdateChecker(
        http = desktop.http,
        json = desktop.json,
        currentVersionName = Platform.env.versionName,
        currentVersionCode = Platform.env.versionCode,
    )

    override val updateCheck: UpdateCheckPort = object : UpdateCheckPort {
        override suspend fun check(): UpdateCheckResult = updateChecker.check(UPDATE_PLATFORM_WINDOWS)

        override suspend fun announcementsForCurrentVersion(): List<Announcement> =
            updateChecker.announcementsForCurrentVersion()
    }

    /**
     * Bug 报告：真身带设备快照（版本 / OS / JVM / 屏幕 / 数据目录 / 日志末 80 行），
     * 敏感值（当前激活 uid）交给报告层全文抹除；字段与红线见 DesktopBugReport。
     */
    override val bugReport: BugReportPort = DesktopBugReport(
        dataDir = dataDir,
        versionName = appVersionName,
        versionCode = appVersionCode,
        sensitiveValues = { listOfNotNull(runCatching { desktop.store.activeUid() }.getOrNull()) },
    )

    /** 公告已读：真身落 %APPDATA%\GIGI\announcement_reads.txt（每行一个 id，去重，上限 200） */
    override val announcementReads: AnnouncementReadStore = DesktopAnnouncementReadStore(dataDir)
}
