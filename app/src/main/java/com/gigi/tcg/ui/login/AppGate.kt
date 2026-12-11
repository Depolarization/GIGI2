// 登录态门控：对齐 web App.tsx AuthGate + auth.tsx AuthProvider 语义——
// 1) 本地有凭据 → 立即渲染主界面（设计 §3.5：零等待，检测在后台并行）；
// 2) sessionUid 语义：会话内曾成功登录后，单次 -500004/网络失败不得踢下线，
//    仅明确凭据失效码（-100/-101，isAuthFailureError 集中判定）才回登录页；
// 3) 登录成功（容器 sessionUid 已写）→ 切主界面。
// 退出登录经 LocalLogout 暴露（🔴 不改 GigiNavHost，接入由后续任务在页面侧完成）。

package com.gigi.tcg.ui.login

import android.app.Application
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.GigiApp
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.isAuthFailureError
import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.model.LoginInfoData
import com.gigi.tcg.di.AppContainer
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.gigi.tcg.ui.navigation.GigiNavHost

/** 退出登录回调：清密文 + 删 Keystore 别名 + 内存会话重置（设计红线 4） */
val LocalLogout = compositionLocalOf<() -> Unit> { {} }

data class AccountActions(
    val switchAccount: (String) -> Unit,
    val addAccount: () -> Unit,
    val logout: () -> Unit,
)

val LocalAccountActions = compositionLocalOf<AccountActions> {
    AccountActions({}, {}, {})
}

// P1-3：GateUiState / 纯函数 / GateViewModel 已迁 :shared（同包同名，仍可直接引用）。

@Composable
fun AppGate(viewModel: GateViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        if (state is GateUiState.Main) viewModel.observeMain()
    }

    val app = LocalContext.current.applicationContext as Application
    CompositionLocalProvider(
        LocalLogout provides { viewModel.logout() },
        LocalAccountActions provides AccountActions(
            switchAccount = viewModel::switchAccount,
            addAccount = viewModel::addAccount,
            logout = viewModel::logout,
        ),
    ) {
        when (val current = state) {
            is GateUiState.Main -> {
                // GigiNavHost 始终留在组合里：addAccount 只叠加/摘除覆盖层，不切分支，
                // 导航栈与滚动位置在"添加账号→返回"路径上自然保留（V7B 核心）。
                Box(Modifier.fillMaxSize()) {
                    GigiNavHost()
                    if (current.addAccount) {
                        val loginViewModel: LoginViewModel = viewModel(
                            key = "login-add-account",
                            factory = LoginViewModel.factory(app, true),
                        )
                        val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
                        LaunchedEffect(loginViewModel) { loginViewModel.begin() }
                        // 🔴 VM 挂在 Activity 级 ViewModelStore、跨组合进出持久；不重置会让"第二次添加账号"
                        // 读到残留的 LoggedIn，被 LaunchedEffect(loginState) 立即消费 ⇒ 叠加层闪退（V7E）。
                        DisposableEffect(loginViewModel) {
                            onDispose { loginViewModel.cancel() }
                        }
                        // 不透明全屏覆盖：盖住顶栏与底部导航，阻断穿透点击
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            LoginScreen(
                                viewModel = loginViewModel,
                                expiredNotice = false,
                                addAccount = true,
                                onCancelAddAccount = {
                                    loginViewModel.cancel()
                                    viewModel.cancelAddAccount()
                                },
                            )
                        }
                        LaunchedEffect(loginState) {
                            (loginState as? LoginUiState.LoggedIn)?.let { viewModel.onLoggedIn(it.uid) }
                        }
                    }
                }
            }

            is GateUiState.Login -> {
                val loginViewModel: LoginViewModel = viewModel(
                    key = if (current.addAccount) "login-add-account" else "login",
                    factory = LoginViewModel.factory(app, current.addAccount),
                )
                val loginState by loginViewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(loginViewModel) { loginViewModel.begin() }
                // 防御性对称（V7E）：当前状态机已产不出 Login(addAccount=true)，但 key="login"/
                // "login-add-account" 的 VM 同样跨组合持久，退出本分支时必须重置残留终态。
                DisposableEffect(loginViewModel) {
                    onDispose { loginViewModel.cancel() }
                }
                LoginScreen(
                    viewModel = loginViewModel,
                    expiredNotice = current.expiredNotice,
                    addAccount = current.addAccount,
                    onCancelAddAccount = if (current.addAccount) {
                        {
                            loginViewModel.cancel()
                            viewModel.cancelAddAccount()
                        }
                    } else {
                        null
                    },
                )
                LaunchedEffect(loginState) {
                    (loginState as? LoginUiState.LoggedIn)?.let { viewModel.onLoggedIn(it.uid) }
                }
            }

            GateUiState.Unauthenticated -> Unit
        }
    }
}
