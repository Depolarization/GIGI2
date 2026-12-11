// 主页（P0-D）：my_home_page 三态（加载/失败/成功）+ 两张数据卡。P0 只做一个数据块，不铺满整页。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.background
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gigi.tcg.data.auth.StoredAccount
import com.gigi.tcg.data.model.MyHomePageData
import com.gigi.tcg.desktop.DesktopAppContainer

@Composable
fun HomeP0Screen(container: DesktopAppContainer, account: StoredAccount) {
    var loading by remember(account.uid) { mutableStateOf(true) }
    var error by remember(account.uid) { mutableStateOf<String?>(null) }
    var data by remember(account.uid) { mutableStateOf<MyHomePageData?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(account.uid, reloadKey) {
        loading = true
        error = null
        runCatching { container.fetchHome(account) }
            .onSuccess { data = it }
            .onFailure { error = it.message ?: "加载失败" }
        loading = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("加载失败：$error", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { reloadKey++ }) { Text("重试") }
            }
            else -> {
                val info = data?.pageInfo
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Avatar(info?.avatarUrl ?: account.avatarUrl(), size = 88.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                info?.nickname ?: account.displayName(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "uid ${account.uid} · ${container.serverName(account.serverId)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        StatCard("天梯分", info?.ladderScore?.toString() ?: "—")
                        StatCard("巅峰分", info?.peakScore?.toString() ?: "—")
                    }

                    Text(
                        "P0 竖切只验链路：头像 / 昵称 / 区服 / 两张分数卡。完整主页在 P1 对齐。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    }
}
