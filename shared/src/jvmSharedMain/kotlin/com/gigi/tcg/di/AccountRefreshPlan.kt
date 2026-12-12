// P1-4d：账户内存态决策（原在 :app 的 AppContainer.kt，internal）——下沉 :shared 后 Android 与桌面
// 共用同一份 cold-start 兜底逻辑（桌面容器需要一模一样的行为，否则两端「当前用哪个号/哪台服」会分叉）。

package com.gigi.tcg.di

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.auth.StoredAccount

/** [refreshAccounts] 的纯决策结果（内存态要写的激活 uid / 服务器 / 需回写盘的 uid）。 */
data class AccountRefreshPlan(
    val activeUid: String?,
    val server: ServerId,
    val uidToPersist: String?,
)

/**
 * 账户内存态决策，纯函数：不碰 Context / CredentialStore，JVM 单测能直接复现冷启动崩溃路径。
 *
 * 判据（🔴 V36-0 审计 P1：原实现 `storedAccounts.first { it.uid == activeUid }` 无兜底）：
 * - `storedActiveUid == null` → 回落首个账户，并要求回写盘（既有行为，保持不变）；
 * - `storedActiveUid != null` 却**在账户表里查不到**（凭据被部分清除、DataStore 写入中断、
 *   多账号切换时序异常都会造成落盘 activeUid 与账户表错配）⇒ 判定为**脏值**：`first { }` 当时直接抛
 *   `NoSuchElementException`，而 `refreshAccounts()` 由 `init` 调用 ⇒ **冷启动即崩**。
 *   现在复位为 null + 服务器兜到 [ServerId.DEFAULT]。**不回落首个账户**：那个账户的凭据未必还有效，
 *   替用户悄悄切号会让「当前在用哪个号」不可预期，不如回到未登录态由用户自己选。
 * - 命中账户 → 服务器取该账户 [StoredAccount.server]（与 null 分支同为「拿不到就 DEFAULT」的兜底语义）。
 */
fun planAccountRefresh(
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
