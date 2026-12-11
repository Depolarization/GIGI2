// 登录页（P0-D）：扫码 → 轮询 → 交换 → 落盘。状态机全部复用 shared 的 AuthManager，
// 本页只做「把 QrSession/AuthFinalizeResult 翻成界面」，不复制任何登录逻辑。

package com.gigi.tcg.ui.p0

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.auth.AuthFinalizeResult
import com.gigi.tcg.data.auth.QrSession
import com.gigi.tcg.desktop.DesktopAppContainer
import com.gigi.tcg.platform.QrEncoder
import kotlinx.coroutines.launch

private const val QR_PIXELS = 420

@Composable
fun LoginP0Screen(container: DesktopAppContainer, onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()

    var qrUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("正在生成二维码…") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<AuthFinalizeResult.BoundRole>>(emptyList()) }
    var confirmedCookies by remember { mutableStateOf<List<String>>(emptyList()) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        errorText = null
        candidates = emptyList()
        qrUrl = null

        val created = try {
            container.auth.createQrLogin()
        } catch (e: Exception) {
            status = "二维码生成失败"
            errorText = e.message ?: "网络请求失败"
            return@LaunchedEffect
        }
        qrUrl = created.url
        status = "等待扫码"

        container.auth.pollQrStatus(created).collect { session ->
            when (session) {
                QrSession.Polling -> status = "等待扫码"
                QrSession.Scanned -> status = "已扫码，请在手机上确认"
                QrSession.Expired -> {
                    status = "二维码已过期，正在刷新…"
                    reloadKey++
                }
                QrSession.Cancelled -> {
                    status = "已取消，正在刷新…"
                    reloadKey++
                }
                is QrSession.Confirmed -> {
                    confirmedCookies = session.cookieFragments
                    status = "正在完成登录…"
                    val result = try {
                        container.auth.finalize(session.cookieFragments)
                    } catch (e: Exception) {
                        errorText = e.message ?: "凭据交换失败"
                        status = "登录失败"
                        return@collect
                    }
                    when (result) {
                        is AuthFinalizeResult.Success -> onLoggedIn()
                        is AuthFinalizeResult.SelectRole -> {
                            candidates = result.candidates
                            status = "该账号绑定了多个角色，请选择要登录的角色"
                        }
                        is AuthFinalizeResult.NoRole -> {
                            status = "无法登录"
                            errorText = "该账号未绑定可登录的国服原神角色"
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Text("GIGI · Windows 版", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "用米游社 App 扫码登录（P0 竖切）",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box(
                modifier = Modifier
                    .size(QR_PIXELS.dp + 40.dp)
                    .background(Color.White, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = remember(qrUrl) {
                    qrUrl?.let { url -> runCatching { QrEncoder.encodeSkiaImage(url, QR_PIXELS).toComposeImageBitmap() }.getOrNull() }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "登录二维码",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(QR_PIXELS.dp),
                    )
                } else {
                    Text("二维码加载中…", color = Color.Black)
                }
            }

            Text(status, style = MaterialTheme.typography.bodyLarge)
            errorText?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            if (candidates.isNotEmpty()) {
                Text("选择角色", style = MaterialTheme.typography.titleMedium)
                candidates.forEach { candidate ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val server = ServerId.from(candidate.region)
                            if (server == null) {
                                errorText = "角色区服不在支持范围：${candidate.region}"
                                return@OutlinedButton
                            }
                            scope.launch {
                                val result = runCatching { container.auth.finalize(confirmedCookies, server) }
                                result.onSuccess { r ->
                                    when (r) {
                                        is AuthFinalizeResult.Success -> onLoggedIn()
                                        is AuthFinalizeResult.NoRole -> errorText = "该账号未绑定可登录的国服原神角色"
                                        is AuthFinalizeResult.SelectRole -> Unit
                                    }
                                }.onFailure { errorText = it.message ?: "凭据交换失败" }
                            }
                        }) {
                            Text(
                                "${candidate.regionName ?: candidate.region} · ${candidate.nickname ?: "未命名"} · uid ${candidate.uid}" +
                                    (candidate.level?.let { " · Lv.$it" } ?: ""),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { reloadKey++ }) { Text("刷新二维码") }
                if (errorText != null) {
                    OutlinedButton(onClick = { reloadKey++ }) { Text("重试") }
                }
            }
            Spacer(Modifier.width(1.dp))
            Text(
                "凭据只存在本机（DPAPI 加密），不会上传",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
