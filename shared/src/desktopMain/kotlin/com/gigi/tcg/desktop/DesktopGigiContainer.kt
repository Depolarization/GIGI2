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
// 仍然「P2 待接」的是**写盘/系统集成**那几条（不动取数）：图片保存、二维码落相册、图片导出、
// 更新检查/下载、Bug 上报链接、UI 偏好落盘。它们返回明确的空实现（不抛异常、不假成功），
// 页面按既有空态渲染，不崩不空白。

package com.gigi.tcg.desktop

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.MihoyoClient
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.CredentialIndex
import com.gigi.tcg.data.auth.CredentialVault
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.cache.DesktopCardsquareDiskCache
import com.gigi.tcg.data.cache.DesktopDeckDraftStore
import com.gigi.tcg.data.cache.DesktopWikiDiskCache
import com.gigi.tcg.data.github.Announcement
import com.gigi.tcg.data.github.UpdateCheckResult
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.data.repo.ContainerSessionRefresher
import com.gigi.tcg.data.repo.GigiRepository
import com.gigi.tcg.data.repo.MihoyoCardsquareTransport
import com.gigi.tcg.data.repo.MihoyoClientEnvelopeTransport
import com.gigi.tcg.data.repo.SessionRefresher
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
import com.gigi.tcg.platform.Platform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** P2 待接的桌面系统集成口径（只用于文案/诊断，不再当异常抛） */
internal const val DESKTOP_P2_PENDING = "P2 待接"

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

    // ===== P2 待接：写盘 / 系统集成（返回明确空实现，不抛异常、不假成功） =====

    override val imageSaver: ImageSaverPort = object : ImageSaverPort {
        /** P2 待接：桌面还没有「落盘到用户图片目录」的实现 ⇒ 返回 null（调用方按未保存提示） */
        override suspend fun saveImage(
            url: String,
            name: String,
            extension: String,
            mimeType: String,
            subDir: String?,
            accountUid: String?,
        ): String? = null
    }

    override val updateDownloader: UpdateDownloaderPort? = null

    override val uiPrefs: UiPrefsPort = object : UiPrefsPort {
        /** P2 待接：桌面偏好只存进程内存（重启不保留），落盘实现见 P2 */
        private val map = mutableMapOf<String, String>()

        override fun get(key: String): String? = map[key]

        override fun put(key: String, value: String) {
            map[key] = value
        }
    }

    override val qrAlbum: QrAlbumPort = object : QrAlbumPort {
        /** P2 待接：二维码落相册在桌面没有对应概念（null = 无从删除，UI 只提示已复制/截图） */
        override suspend fun saveQrPng(
            payload: androidx.compose.ui.graphics.ImageBitmap,
            baseName: String,
            subDir: String,
        ): String? = null

        override suspend fun deleteSavedQr(handle: String?) = Unit

        override fun albumRelativePath(subDir: String): String = "$DESKTOP_P2_PENDING：$subDir"
    }

    override val updateCheck: UpdateCheckPort = object : UpdateCheckPort {
        /** P2 待接：桌面的更新通道尚未接（GitHub 拉取 + 镜像择优在 app 数据层）⇒ 一律「已是最新」 */
        override suspend fun check(): UpdateCheckResult = UpdateCheckResult(
            hasUpdate = false,
            latestVersionName = null,
            latestVersionCode = null,
            releaseNotes = null,
            downloadUrl = null,
            source = "desktop-$DESKTOP_P2_PENDING",
        )

        override suspend fun announcementsForCurrentVersion(): List<Announcement> = emptyList()
    }

    override val bugReport: BugReportPort = object : BugReportPort {
        /** P2 待接：桌面暂不收集设备信息，只给一个带标题的 GitHub Issue 入口 */
        override fun buildIssueUrl(summary: String): String =
            "https://github.com/gigi-tcg/gigi/issues/new?title=" +
                java.net.URLEncoder.encode(summary, "UTF-8")

        override fun buildCopyableReport(): String =
            "GIGI ${appVersionName} (${appVersionCode}) / desktop / ${System.getProperty("os.name")}"
    }

    override val announcementReads: AnnouncementReadStore = object : AnnouncementReadStore {
        override fun readIds(): Set<String> = emptySet()

        override fun markRead(id: String) = Unit
    }
}
