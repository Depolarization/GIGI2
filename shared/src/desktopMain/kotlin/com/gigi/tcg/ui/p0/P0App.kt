// P0 桌面壳根（P0-D / P1-2 文案接入）：darkColorScheme + 顶栏三 tab + 登录/主页/图鉴/账户。
// 未登录只显示登录页；登录成功/退出一律回读容器（凭据仓库是唯一事实源）。
// 🔴 P1-2：本文件已无中文硬编码，全部走 Compose Resources（com.gigi.tcg.shared.generated.Res）。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.ui.platform.DesktopGigiPlatform
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.screens.rank.RankRoute
import com.gigi.tcg.desktop.DesktopAppContainer
import com.gigi.tcg.desktop.DesktopGigiContainer
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.account_label
import com.gigi.tcg.shared.generated.action_retry
import com.gigi.tcg.shared.generated.my_account_current
import com.gigi.tcg.shared.generated.nav_rank
import com.gigi.tcg.shared.generated.p0_account_hint
import com.gigi.tcg.shared.generated.p0_logout
import com.gigi.tcg.shared.generated.p0_tab_home
import com.gigi.tcg.shared.generated.p0_tab_wiki
import com.gigi.tcg.shared.generated.p0_uid
import com.gigi.tcg.shared.generated.p0_uid_server
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** 品牌名不参与翻译（无 app_name 资源键，与 Android 侧一致） */
internal const val BRAND = "GIGI"

// P1-4a：第 2 项「排行榜」是本次竖切的落地入口（RankRoute 已迁 :shared），其余页仍为 P0 实现。
private val TABS = listOf(
    Res.string.p0_tab_home,
    Res.string.p0_tab_wiki,
    Res.string.nav_rank,
    Res.string.account_label,
)

@Composable
fun P0App(container: DesktopAppContainer) {
    // Coil 3 单例：网络抓取复用容器的 OkHttp（同一连接池/同一超时口径）
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
            .build()
    }

    // P1-4a：桌面侧的 GigiContainer 适配（排行榜竖切需要），随壳创建一次即可
    val gigiContainer = remember { DesktopGigiContainer(container) }
    // 平台能力入口（剪贴板/打开链接）：与 Android 侧同一 CompositionLocal，桌面实现走 AWT/Desktop
    val platform = remember { DesktopGigiPlatform() }

    MaterialTheme(colorScheme = darkColorScheme()) {
        CompositionLocalProvider(LocalPlatform provides platform) {
            Surface(modifier = Modifier.fillMaxSize()) {
                var account by remember { mutableStateOf(container.activeAccount()) }
                var tab by remember { mutableStateOf(0) }

                val current = account
                if (current == null) {
                    LoginP0Screen(container) { account = container.activeAccount() }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        TopBar(uid = current.uid, tab = tab, onTab = { tab = it })
                        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
                            when (tab) {
                                0 -> HomeP0Screen(container, current)
                                1 -> WikiP0Screen(container)
                                // P1-4a 竖切：排行榜页与 Android 完全同一份 RankRoute（:shared），
                                // 行点击打开玩家详情弹窗尚未迁（P1-4b），这里先给空回调。
                                2 -> RankRoute(container = gigiContainer, onOpenPlayerDetail = { _, _ -> })
                                3 -> AccountP0Screen(
                                    container = container,
                                    account = current,
                                    onLogout = {
                                        container.logout()
                                        account = null
                                        tab = 0
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(uid: String, tab: Int, onTab: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(BRAND, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(16.dp))
        TABS.forEachIndexed { index, label ->
            val selected = index == tab
            Text(
                text = stringResource(label),
                modifier = Modifier
                    .clickable { onTab(index) }
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(stringResource(Res.string.p0_uid, uid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 账户 tab：P0 只做「当前账户 + 退出登录」，多账户管理留 P1 */
@Composable
private fun AccountP0Screen(container: DesktopAppContainer, account: StoredAccount, onLogout: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.my_account_current), style = MaterialTheme.typography.headlineSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(account.avatarUrl(), size = 72.dp)
            Column {
                Text(account.displayName(), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(Res.string.p0_uid_server, account.uid, container.serverName(account.serverId)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onLogout) { Text(stringResource(Res.string.p0_logout)) }
        Text(
            stringResource(Res.string.p0_account_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 头像：Coil3 静态图，失败/无 URL 一律灰色圆形占位（不出现破图图标） */
@Composable
internal fun Avatar(url: String?, size: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(percent = 50)
    if (url.isNullOrBlank()) {
        Box(modifier = Modifier.width(size).height(size).background(MaterialTheme.colorScheme.surfaceVariant, shape))
        return
    }
    AsyncImage(
        model = url,
        contentDescription = null,
        modifier = Modifier.width(size).height(size).background(MaterialTheme.colorScheme.surfaceVariant, shape),
        clipToBounds = true,
    )
}

/** StoredAccount.avatar 是可空字段，这里只做空安全的取值收敛 */
internal fun StoredAccount.avatarUrl(): String? = avatar?.takeIf { it.isNotBlank() }

/** 重试按钮的两处文案同源（登录页/主页/图鉴），集中在这里避免键名散落 */
internal val RetryLabel: StringResource get() = Res.string.action_retry
