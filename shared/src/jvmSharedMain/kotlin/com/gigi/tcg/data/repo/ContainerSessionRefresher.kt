// P1-4d：续命端口真身（原在 :app 的 AppContainer.kt）——随 GigiRepository 一起下沉 :shared，
// 让 Android 与桌面共用同一份「凭据 → AuthManager.refreshStoredSession → 回写会话态」编排。
//
// 语义：激活账户不出索引 / 无激活态时不动网络，直接 false；
// 网络/凭据异常折算 false（GigiRepository 据此抛原错误），CancellationException 照抛不吞。

package com.gigi.tcg.data.repo

import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.auth.StoredAccount
import kotlinx.coroutines.CancellationException

class ContainerSessionRefresher(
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
