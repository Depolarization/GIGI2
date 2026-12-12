// P1-3：从 app 的 `ui/login/AppGate.kt` 拆出的**平台无关**部分：登录态门控状态机 + 三个纯函数。
// 组合层（LocalLogout / LocalAccountActions / AppGate 可组合函数）仍留在 app —— 那部分要
// Android 的 Context / CompositionLocal，属 UI，不在本棒迁移范围。
//
// 依赖全部换成 [GigiContainer]：账户/会话走 StateFlow，凭据走 CredentialVault，
// 日志走 GigiLog（原来是 android.util.Log）。

package com.gigi.tcg.ui.login

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.api.isAuthFailureError
import com.gigi.tcg.data.model.LoginInfoData
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.platform.GigiLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface GateUiState {
    /** 启动瞬态：本地凭据读取（Keystore 解密）尚未完成 */
    data object Unauthenticated : GateUiState

    data class Login(
        val expiredNotice: Boolean = false,
        val addAccount: Boolean = false,
    ) : GateUiState

    /**
     * 主界面态。addAccount=true 是"叠加层"标记：AppGate 仍在 Main 分支内（GigiNavHost
     * 不离开组合、导航栈与滚动位置保留），仅在其上盖一层添加账号 LoginScreen；
     * 🔴 添加账号的进入/退出不切分支、不 invalidateVerification（V7B）。
     */
    data class Main(val verified: Boolean, val addAccount: Boolean = false) : GateUiState
}

/**
 * 启动播种判定（P0-1，纯函数便于 JVM 测）：本地有凭据且已有激活账户索引时，
 * 该账户 uid（= gameUid，见 CredentialStore.adoptActiveCookie 落盘语义）即可直接作为会话 uid。
 * 无凭据 → null（登录页）；旧版单槽（有 cookie 无账户索引）→ null，交由 observeMain 校验后收养。
 */
internal fun seededSessionUid(hasCookie: Boolean, activeAccountUid: String?): String? =
    if (hasCookie) activeAccountUid else null

/**
 * 校验请求重试判定（P0-2，纯函数便于 JVM 测）：仅"非鉴权失败"的瞬时错误可退避重试，
 * 且未超出尝试上限。鉴权失败（-100/-101）走既有续命/登出路径，不在此重试。
 */
internal fun shouldRetryVerify(t: Throwable, attempt: Int, maxAttempts: Int): Boolean =
    t !is CancellationException && !isAuthFailureError(t) && attempt in 1..maxAttempts

/**
 * 旧版单槽凭据被收养为正式账户时的服务器归属（纯函数便于 JVM 测）。
 * 🔴 以 login/info 响应的 region 为准：e_hk4e_token 是 per-角色 的（2026-09-28 实测），
 * 渠道服账户的 token 让该接口恒返回 cn_qd01，而 currentServer 在冷启动（尚无激活账户）时
 * 恒为默认官服——直接采用会把渠道服账户错标成官服，此后所有请求的 badge_region/server
 * 全错。region 缺失/非法（非国服注册表值）时回落 [fallback]，不引入新失败面。
 */
internal fun accountServerFor(loginRegion: String?, fallback: ServerId): ServerId =
    ServerId.from(loginRegion) ?: fallback

/** P1-3：依赖改为平台无关的 [GigiContainer]；Android 工厂在 app 侧 */
class GateViewModel(private val container: GigiContainer) : ViewModel() {

    private val _uiState = MutableStateFlow<GateUiState>(GateUiState.Unauthenticated)
    val uiState: StateFlow<GateUiState> = _uiState.asStateFlow()

    private var verifiedForCurrentSession = false
    private var verificationJob: Job? = null
    private var verificationGeneration = 0L
    private var logoutJob: Job? = null

    private fun invalidateVerification() {
        verificationGeneration++
        verificationJob?.cancel()
        verificationJob = null
        verifiedForCurrentSession = false
    }

    init {
        container.refreshAccounts()
        val hasCookie = runCatching { container.credentialStore.cookieHeader() != null }
            .getOrDefault(false)
        // 设计 1（零等待）：本地凭据的账户 uid 即 gameUid（adoptActiveCookie/activateAccount
        // 均以 account.uid 作会话身份），有激活账户就先播种 sessionUid，页面不必等校验请求返回。
        seededSessionUid(hasCookie, container.activeAccountUid.value)?.let { container.updateSession(it) }
        _uiState.value = if (hasCookie) GateUiState.Main(verified = false) else GateUiState.Login()
    }

    fun observeMain() {
        if (verifiedForCurrentSession) return
        verifiedForCurrentSession = true
        val generation = ++verificationGeneration
        val server = container.currentServer.value
        verificationJob = viewModelScope.launch {
            try {
                handleVerifyAttempt(generation, server)
            } finally {
                if (generation == verificationGeneration) verificationJob = null
            }
        }
    }

    /**
     * 单次校验闭环：请求（瞬时失败退避重试 1s/2s/3s，最多 MAX_VERIFY_ATTEMPTS 次）→
     * 成功收养/落会话；鉴权失败走续命分支（行为不变）；重试用尽的瞬时失败保持 Main，
     * 仅复位 verifiedForCurrentSession 供后续再触发，🔴 绝不回登录页（设计 2）。
     */
    private suspend fun handleVerifyAttempt(generation: Long, server: ServerId) {
        var attempt = 0
        var loginInfo: LoginInfoData? = null
        while (loginInfo == null) {
            attempt++
            val result = runCatching { container.repo.fetchLoginInfo(server) }
            loginInfo = when {
                result.isSuccess -> result.getOrThrow()
                result.exceptionOrNull() is CancellationException ->
                    throw result.exceptionOrNull() as CancellationException
                else -> {
                    val error = result.exceptionOrNull() as Throwable
                    if (generation != verificationGeneration) return
                    if (isAuthFailureError(error)) {
                        handleAuthFailure(generation, error)
                        return
                    }
                    if (!shouldRetryVerify(error, attempt, MAX_VERIFY_ATTEMPTS)) {
                        GigiLog.w(
                            TAG,
                            "verify retry exhausted ($attempt/$MAX_VERIFY_ATTEMPTS): " +
                                "${error.javaClass.simpleName}: ${error.message}",
                        )
                        verifiedForCurrentSession = false
                        return
                    }
                    GigiLog.w(TAG, "verify retry $attempt/$MAX_VERIFY_ATTEMPTS: ${error.javaClass.simpleName}: ${error.message}")
                    delay(attempt * VERIFY_RETRY_BASE_MS)
                    null
                }
            }
        }
        if (generation != verificationGeneration) return
        val uid = loginInfo.gameUid
        if (uid.isNullOrEmpty()) {
            if (container.sessionUid.value == null && container.activeAccountUid.value == null) {
                _uiState.value = GateUiState.Login(expiredNotice = true)
            }
            return
        }
        val store = container.credentialStore
        val activeUid = store.activeUid()
        if (activeUid == null || store.accounts().none { it.uid == activeUid }) {
            // 归属服务器以 login/info 的 region 为准（见 accountServerFor）：渠道服账户的
            // token 让该接口恒返回 cn_qd01，而此处 server 变量来自 currentServer，冷启动恒为
            // 默认官服，直接采用会把渠道服账户错标成官服。
            store.adoptActiveCookie(uid, accountServerFor(loginInfo.region, server), loginInfo.nickname)
        }
        if (generation != verificationGeneration) return
        container.refreshAccounts()
        container.updateSession(uid)
        _uiState.value = GateUiState.Main(verified = true)
    }

    /** 鉴权失败（-100/-101）：先静默续命，成功则落新会话，失败才登出回登录页（既有行为不变）。 */
    private suspend fun handleAuthFailure(generation: Long, error: Throwable) {
        val store = container.credentialStore
        val account = store.accounts().firstOrNull { it.uid == store.activeUid() }
        val refreshed = account?.let {
            try {
                container.authManager.refreshStoredSession(it)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                null
            }
        }
        if (generation != verificationGeneration) return
        if (refreshed is AuthFinalizeResult.Success) {
            container.refreshAccounts()
            container.updateSession(refreshed.gameUid)
            _uiState.value = GateUiState.Main(verified = true)
        } else {
            container.updateSession(null)
            verifiedForCurrentSession = false
            _uiState.value = GateUiState.Login(expiredNotice = true)
        }
    }

    fun onLoggedIn(uid: String) {
        invalidateVerification()
        container.refreshAccounts()
        container.updateSession(uid)
        verifiedForCurrentSession = true
        _uiState.value = GateUiState.Main(verified = true)
    }

    fun switchAccount(uid: String) {
        invalidateVerification()
        if (!container.activateAccount(uid)) {
            verifiedForCurrentSession = true
            _uiState.value = GateUiState.Main(verified = true)
            return
        }
        container.repo.clearPrivateCache()
        _uiState.value = GateUiState.Main(verified = false)
        observeMain()
    }

    fun addAccount() {
        if (container.credentialStore.cookieHeader() == null) {
            _uiState.value = GateUiState.Login()
            return
        }
        // 🔴 不调 invalidateVerification()：添加账号是叠加层，不该重跑启动校验（V7B）
        val verified = (_uiState.value as? GateUiState.Main)?.verified ?: true
        _uiState.value = GateUiState.Main(verified = verified, addAccount = true)
    }

    fun cancelAddAccount() {
        val current = _uiState.value
        if (current is GateUiState.Main) {
            // 只摘掉叠加层：Main 分支不切换 ⇒ GigiNavHost 不重建，导航栈/滚动保留
            _uiState.value = current.copy(addAccount = false)
        } else {
            // 兜底：确实没 cookie 的情况
            container.updateSession(null)
            _uiState.value = GateUiState.Login()
        }
    }

    fun logout() {
        if (logoutJob?.isActive == true) return
        invalidateVerification()
        val operationGeneration = verificationGeneration
        logoutJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val store = container.credentialStore
                val activeUid = store.activeUid()
                val next = if (activeUid == null) {
                    store.clearLegacy()
                    store.accounts().firstOrNull()
                } else {
                    store.removeAccount(activeUid).firstOrNull()
                }
                if (operationGeneration != verificationGeneration) return@launch
                container.repo.clearPrivateCache()
                if (next != null && container.activateAccount(next.uid)) {
                    _uiState.value = GateUiState.Main(verified = false)
                    observeMain()
                } else {
                    container.refreshAccounts()
                    container.updateSession(null)
                    _uiState.value = GateUiState.Login()
                }
            } finally {
                logoutJob = null
            }
        }
    }

    companion object {
        private const val TAG = "GigiGate"
        private const val MAX_VERIFY_ATTEMPTS = 3
        private const val VERIFY_RETRY_BASE_MS = 1_000L
    }
}
