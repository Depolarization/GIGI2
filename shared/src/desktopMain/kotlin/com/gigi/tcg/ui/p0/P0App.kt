// P0 桌面壳根（P0-D）：darkColorScheme + 顶栏三 tab + 登录/主页/图鉴/账户。
// 未登录只显示登录页；登录成功/退出一律回读容器（凭据仓库是唯一事实源）。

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.setSingletonImageLoaderFactory
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.desktop.DesktopAppContainer

private val TABS = listOf("主页", "图鉴", "账户")

@Composable
fun P0App(container: DesktopAppContainer) {
    // Coil 3 单例：网络抓取复用容器的 OkHttp（同一连接池/同一超时口径）
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
            .build()
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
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
                            else -> AccountP0Screen(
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

@Composable
private fun TopBar(uid: String, tab: Int, onTab: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("GIGI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(16.dp))
        TABS.forEachIndexed { index, label ->
            val selected = index == tab
            Text(
                text = label,
                modifier = Modifier
                    .clickable { onTab(index) }
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent,
                        RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        Spacer(Modifier.weight(1f))
        Text("uid $uid", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 账户 tab：P0 只做「当前账户 + 退出登录」，多账户管理留 P1 */
@Composable
private fun AccountP0Screen(container: DesktopAppContainer, account: StoredAccount, onLogout: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("当前账户", style = MaterialTheme.typography.headlineSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(account.avatarUrl(), size = 72.dp)
            Column {
                Text(account.displayName(), style = MaterialTheme.typography.titleLarge)
                Text(
                    "uid ${account.uid} · ${container.serverName(account.serverId)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onLogout) { Text("退出登录") }
        Text(
            "P0 只做单账户竖切；多账户切换、头像回填、续命在 P1 接入。",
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
