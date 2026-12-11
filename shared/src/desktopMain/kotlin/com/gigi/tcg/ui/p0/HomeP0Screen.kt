// 主页（P0-D / P1-2 文案接入）：my_home_page 三态（加载/失败/成功）+ 两张数据卡。
// 🔴 P1-2：中文全部走 Res.string.*；错误正文是服务端返回，按 %1$s 塞进 p0_home_failed。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.p0_home_failed
import com.gigi.tcg.shared.generated.p0_home_hint
import com.gigi.tcg.shared.generated.p0_home_ladder
import com.gigi.tcg.shared.generated.p0_home_peak
import com.gigi.tcg.shared.generated.p0_uid_server
import org.jetbrains.compose.resources.stringResource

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
            .onFailure { error = it.message ?: it::class.simpleName ?: "?" }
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
                Text(
                    stringResource(Res.string.p0_home_failed, error.orEmpty()),
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { reloadKey++ }) { Text(stringResource(RetryLabel)) }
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
                                stringResource(Res.string.p0_uid_server, account.uid, container.serverName(account.serverId)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        StatCard(stringResource(Res.string.p0_home_ladder), info?.ladderScore?.toString() ?: DASH)
                        StatCard(stringResource(Res.string.p0_home_peak), info?.peakScore?.toString() ?: DASH)
                    }

                    Text(
                        stringResource(Res.string.p0_home_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 缺数据的占位符（不是文案，不参与翻译） */
private const val DASH = "—"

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
