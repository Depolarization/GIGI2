// 手写依赖容器（禁用 Hilt/Dagger）：GigiApp 持有单实例，页面经 ViewModel 取用 repository。

package com.gigi.tcg.di

import com.gigi.tcg.di.AndroidUiPrefsPort
import com.gigi.tcg.di.UiPrefsPort

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.gigi.tcg.BuildConfig
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.CredentialSource
import com.gigi.tcg.data.api.MihoyoClient
import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.auth.AuthManager
import com.gigi.tcg.data.auth.CredentialStore
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.cache.CardsquareDiskCache
import com.gigi.tcg.data.cache.DeckDraftStore
import com.gigi.tcg.data.cache.WikiDiskCache
import com.gigi.tcg.data.github.BugReporter
import com.gigi.tcg.data.github.GitHubApi
import com.gigi.tcg.data.github.UpdateChecker
import com.gigi.tcg.data.github.UpdateDownloader
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.data.repo.GigiApiTransport
import com.gigi.tcg.data.repo.GigiRepository
import com.gigi.tcg.data.repo.MihoyoCardsquareTransport
import com.gigi.tcg.data.repo.MihoyoClientEnvelopeTransport
import com.gigi.tcg.data.repo.RankTab
import com.gigi.tcg.data.repo.SessionRefresher
import com.gigi.tcg.domain.CardDetailCache
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.attach
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * [AppContainer.refreshAccounts] 的纯决策结果（内存态要写的激活 uid / 服务器 / 需回写盘的 uid）。
 */
internal data class AccountRefreshPlan(
    val activeUid: String?,
    val server: ServerId,
    val uidToPersist: String?,
)

/**
 * 账户内存态决策，从 [AppContainer.refreshAccounts] 抽出为顶层 internal 纯函数：
 * 不碰 Context / CredentialStore，JVM 单测能直接复现冷启动崩溃路径（AppContainerTest）。
 *
 * 判据（🔴 V36-0 审计 P1：原实现 `storedAccounts.first { it.uid == activeUid }` 无兜底）：
 * - `storedActiveUid == null` → 回落首个账户，并要求回写盘（既有行为，保持不变）；
 * - `storedActiveUid != null` 却**在账户表里查不到**（凭据被部分清除、DataStore 写入中断、
 *   多账号切换时序异常都会造成落盘 activeUid 与账户表错配）⇒ 判定为**脏值**：`first { }` 当时直接抛
 *   `NoSuchElementException`，而 `refreshAccounts()` 由 `init` 调用 ⇒ **冷启动即崩**。
 *   现在复位为 null + 服务器兜到 [ServerId.DEFAULT]。**不回落首个账户**：那个账户的凭据未必还有效，
 *   替用户悄悄切号会让「当前在用哪个号」不可预期，不如回到未登录态由用户自己选。
 *   脏值的落盘纠正留在内存复位这一步：`CredentialStore.setActiveUid(uid: String)` 只能写非空 uid、
 *   写不回 null，加清除口要动 CredentialStore（不在本棒独占文件内），故此处不越界。
 * - 命中账户 → 服务器取该账户 [StoredAccount.server]（与 null 分支同为「拿不到就 DEFAULT」的兜底语义）。
 */
internal fun planAccountRefresh(
    storedAccounts: List<StoredAccount>,
    storedActiveUid: String?,
): AccountRefreshPlan {
    val activeUid = storedActiveUid ?: storedAccounts.firstOrNull()?.uid
    if (activeUid == null) {
        return AccountRefreshPlan(activeUid = null, server = ServerId.DEFAULT, uidToPersist = null)
    }
    val matched = storedAccounts.firstOrNull { it.uid == activeUid }
        ?: return AccountRefreshPlan(activeUid = null, server = ServerId.DEFAULT, uidToPersist = null)
    return AccountRefreshPlan(
        activeUid = activeUid,
        server = matched.server(),
        uidToPersist = activeUid.takeIf { storedActiveUid == null },
    )
}

class AppContainer(private val appContext: Context) : GigiContainer {
    /** 应用级作用域：导出等「离开页面也要跑完」的动作挂这里，不随 Composable 销毁取消 */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    override val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = false
    }

    override val credentialStore: CredentialStore by lazy { CredentialStore(appContext) }

    val credentialSource: CredentialSource get() = credentialStore

    val wikiDiskCache: WikiDiskCache by lazy { WikiDiskCache(appContext) }

    /**
     * 卡牌详情解析结果缓存（报告 §8.5）：全屏详情页的 ViewModel 随回退栈销毁，
     * 缓存必须挂在容器上，退出再进同一张卡才不会重新请求。
     * key = "<lang>:<entryId>"（见 CardDetailViewModel），LRU 容量 200。
     */
    override val cardDetailCache: CardDetailCache by lazy { CardDetailCache() }

    /** P1-4c：组牌器纯界面偏好（键名 "deckbuilder_ui"，与迁移前同一份 SharedPreferences） */
    override val uiPrefs: UiPrefsPort by lazy { AndroidUiPrefsPort(appContext) }

    /** 全局共享 OkHttpClient：MihoyoClient 与 AuthManager 复用同一实例 */
    private val okHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            // 连接层自愈（DNS/TCP/TLS 换路由重试）：只覆盖 socket 段，与 MihoyoClient
            // 业务层退避（信封 retcode / 解析）语义不同、各管一段，不会重复计数。
            .retryOnConnectionFailure(true)
            .build()
    }

    override val authManager: AuthManager by lazy { AuthManager(okHttp, credentialStore, json) }

    private val mihoyoClient: MihoyoClient by lazy {
        MihoyoClient(okHttp, json, credentialStore)
    }

    // ===== 会话内存态（🔴 不落盘：本工程服务器选择与会话均仅存内存，
    // 对齐差异见探针——web 用 serverStorage 持久化服务器选择，此处刻意不做） =====

    private val _currentServer = MutableStateFlow<ServerId>(ServerId.DEFAULT)
    override val currentServer: StateFlow<ServerId> = _currentServer.asStateFlow()

    override fun selectServer(server: ServerId) {
        _currentServer.value = server
    }

    private val _sessionUid = MutableStateFlow<String?>(null)

    /** 会话内已登录标记（内存级，对齐 auth.tsx sessionUidRef 语义的容器侧镜像） */
    override val sessionUid: StateFlow<String?> = _sessionUid.asStateFlow()

    private val _accounts = MutableStateFlow<List<StoredAccount>>(emptyList())
    override val accounts: StateFlow<List<StoredAccount>> = _accounts.asStateFlow()

    private val _activeAccountUid = MutableStateFlow<String?>(null)
    override val activeAccountUid: StateFlow<String?> = _activeAccountUid.asStateFlow()

    init {
        // 文案桥接线自检：数据层/ViewModel 取三语文案的通道必须随容器就绪
        // （正常路径下 GigiApp.onCreate 已 attach；容器单独构造时兜底）
        if (!LocaleStrings.resolved) LocaleStrings.attach(appContext)
        refreshAccounts()
    }

    /**
     * 从凭据区刷新账户内存态（🔴 只读不落盘）。决策本体在纯函数 [planAccountRefresh]
     * （含脏 activeUid 的兜底，AppContainerTest 锁死），这里只做「读盘 → 写内存态 → 必要的回写」。
     */
    override fun refreshAccounts() {
        val storedAccounts = credentialStore.accounts()
        _accounts.value = storedAccounts
        val plan = planAccountRefresh(storedAccounts, credentialStore.activeUid())
        plan.uidToPersist?.let { credentialStore.setActiveUid(it) }
        _activeAccountUid.value = plan.activeUid
        _currentServer.value = plan.server
    }

    override fun activateAccount(uid: String): Boolean {
        val account = credentialStore.accounts().firstOrNull { it.uid == uid } ?: return false
        if (!CredentialStore.isSafeUid(uid)) return false
        if (credentialStore.cookieHeaderFor(uid) == null) return false
        credentialStore.setActiveUid(uid)
        updateSession(account.uid)
        selectServer(account.server())
        refreshAccounts()
        return true
    }

    override fun updateSession(uid: String?) {
        _sessionUid.value = uid
    }

    private val apiTransport: GigiApiTransport by lazy { MihoyoClientEnvelopeTransport(mihoyoClient) }

    /** 静默续命真身（设计 §3.3 续期）：激活账户 → AuthManager.refreshStoredSession →
     *  成功后同步容器会话态（等价 AppGate 既有用法：refreshAccounts + updateSession(gameUid)）。
     *  🔴 必须作为 repository 的构造参数注入——漏传即等于续命功能不存在。 */
    private val sessionRefresher: SessionRefresher by lazy {
        ContainerSessionRefresher(
            accounts = { credentialStore.accounts() },
            activeUid = { credentialStore.activeUid() },
            refresh = { account -> authManager.refreshStoredSession(account) },
            onRefreshed = { refreshed ->
                refreshAccounts()
                updateSession(refreshed.gameUid)
            },
        )
    }

    val repository: GigiRepository by lazy {
        GigiRepository(
            transport = apiTransport,
            wikiDiskCache = wikiDiskCache,
            json = json,
            sessionRefresher = sessionRefresher,
        )
    }

    /**
     * P1-3：给已迁到 :shared 的 ViewModel 用的纯委托端口。
     * 不改 GigiRepository 本体的签名（它的 `force = false` 默认参数被全 app 的调用点依赖，
     * 一旦改成「接口 override」就丢失默认值），因此用一层转发对象把 VM 可见子集暴露给 GigiContainer。
     */
    override val repo: GigiRepositoryPort by lazy {
        object : GigiRepositoryPort {
            override suspend fun fetchLoginInfo(server: ServerId) = repository.fetchLoginInfo(server)

            override suspend fun fetchOtherHomePage(code: String, myUid: String, server: ServerId) =
                repository.fetchOtherHomePage(code, myUid, server)

            override suspend fun fetchCardDetail(entryPageId: Int) = repository.fetchCardDetail(entryPageId)

            override suspend fun fetchCardWikiListCached(force: Boolean) =
                repository.fetchCardWikiListCached(force)

            override suspend fun fetchGcgCardListCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgCardListCached(uid, server, force)

            override suspend fun fetchGcgBasicInfo(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgBasicInfo(uid, server, force)

            override suspend fun fetchMyHomePageCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchMyHomePageCached(uid, server, force)

            override suspend fun fetchGameRecordsCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGameRecordsCached(uid, server, force)

            override suspend fun fetchGcgDeckListCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgDeckListCached(uid, server, force)

            override suspend fun fetchGcgCardBackListCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgCardBackListCached(uid, server, force)

            override suspend fun fetchGcgMatchListCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgMatchListCached(uid, server, force)

            override suspend fun fetchGcgChallengeScheduleCached(uid: String, server: ServerId, force: Boolean) =
                repository.fetchGcgChallengeScheduleCached(uid, server, force)

            override suspend fun fetchRankCached(uid: String, server: ServerId, tab: RankTab, force: Boolean) =
                repository.fetchRankCached(uid, server, tab, force)

            override suspend fun fetchGcgChallengeRecordCached(
                uid: String,
                server: ServerId,
                scheduleId: Int,
                force: Boolean,
            ) = repository.fetchGcgChallengeRecordCached(uid, server, scheduleId, force)

            override fun clearPrivateCache() = repository.clearPrivateCache()
        }
    }

    // ===== 组牌器（V57）：卡牌广场公开数据 + 组牌草稿 =====
    // 三者全部 by lazy：进组牌器才实例化，其余页面不多一条启动路径（口径同下方 GitHub 基础设施）。
    // 🔴 卡牌广场是**公开数据**：请求走 MihoyoClient 的公开通道（PublicDataTag，不带 Cookie），
    // 与上面带凭据的 GigiRepository 通道分开——公开目录不该把账户 Cookie 带出去。

    val cardsquareDiskCache: CardsquareDiskCache by lazy { CardsquareDiskCache(appContext) }

    /** 组牌草稿：只存卡牌 id，不含账户数据，因此不随退出登录清除 */
    override val deckDraftStore: DeckDraftStore by lazy { DeckDraftStore(appContext) }

    val cardsquareRepository: CardsquareRepository by lazy {
        CardsquareRepository(
            transport = MihoyoCardsquareTransport(mihoyoClient),
            diskCache = cardsquareDiskCache,
            json = json,
        )
    }

    /** 接线自检：单测经容器真实构造路径断言续命端口确已注入 repository（防"机制写了没接线"回归） */
    @VisibleForTesting
    internal fun isSessionRefreshWired(): Boolean = repository.isSessionRefreshWired()
    /** 接线自检：暴露注入 repository 的同一实例，供单测验证真身链（AuthManager）可达 */
    @VisibleForTesting
    internal val sessionRefresherForTest: SessionRefresher get() = sessionRefresher

    // ===== GitHub 基础设施（V9-D 预留：更新检查 / 公告 / Bug 上报数据层）=====
    // 🔴 三者全部 by lazy：UI 接线由后续棒做，本棒不接入任何调用点，急切求值等于凭空多一条启动路径。
    // GitHubApi 复用全局 okHttp（内部只 newBuilder 换超时）：公开仓库读取不需要凭据，
    // 也绝不能把米游社 Cookie 通道带到 GitHub 域名。

    val gitHubApi: GitHubApi by lazy { GitHubApi(okHttp, json) }

    val updateChecker: UpdateChecker by lazy {
        UpdateChecker(
            api = gitHubApi,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
        )
    }

    val bugReporter: BugReporter by lazy {
        BugReporter(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
        )
    }
    // ===== P1-3b：迁到 :shared 的 VM 所需端口的装配点 =====
    // 全部 by lazy + 纯转发（实现见 AndroidPorts.kt）：VM 只认这些接口，Application/Context 不出 app。

    override val cardsquare: CardsquarePort by lazy { CardsquarePortAdapter(cardsquareRepository) }

    override val imageSaver: ImageSaverPort by lazy { AndroidImageSaverPort(appContext) }

    override val qrAlbum: QrAlbumPort by lazy { AndroidQrAlbumPort(appContext) }

    override val updateCheck: UpdateCheckPort by lazy { AndroidUpdateCheckPort(updateChecker) }

    override val bugReport: BugReportPort by lazy { AndroidBugReportPort(bugReporter, appContext) }

    override val announcementReads: AnnouncementReadStore by lazy { announcementReadStore(appContext) }

    /** 关于页公告的版本过滤口径 = 安装包的版本名（与 UpdateChecker 同一来源） */
    override val appVersionName: String = BuildConfig.VERSION_NAME

    override val appVersionCode: Int = BuildConfig.VERSION_CODE

    /**
     * P1-4c：关于页「去下载」的系统下载器通道。只做纯转发——
     * isDirectApk 是纯字符串判据，enqueue 的 DownloadManager/通知装配全留在 [UpdateDownloader]。
     */
    override val updateDownloader: UpdateDownloaderPort = object : UpdateDownloaderPort {

        override fun isDirectApk(url: String): Boolean = UpdateDownloader.isDirectApk(url)

        override fun enqueue(
            candidates: List<String>,
            versionName: String?,
            expectedSha256: String?,
        ): Boolean = UpdateDownloader.enqueue(appContext, candidates, versionName, expectedSha256) != null
    }
}

/** 续命端口真身：激活账户不出索引/无激活态时不动网络，直接 false；
 *  网络/凭据异常折算 false（GigiRepository 据此抛原错误），CancellationException 照抛不吞。 */
internal class ContainerSessionRefresher(
    private val accounts: () -> List<StoredAccount>,
    private val activeUid: () -> String?,
    private val refresh: suspend (StoredAccount) -> AuthFinalizeResult,
    private val onRefreshed: (AuthFinalizeResult.Success) -> Unit,
) : SessionRefresher {

    override suspend fun refreshActive(): Boolean {
        val uid = activeUid() ?: return false
        val account = accounts().firstOrNull { it.uid == uid } ?: return false
        val result = try {
            refresh(account)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            return false
        }
        if (result !is AuthFinalizeResult.Success) return false
        onRefreshed(result)
        return true
    }
}
