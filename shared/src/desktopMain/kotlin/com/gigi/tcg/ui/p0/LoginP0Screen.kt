// 登录页（P0-D / P1-2 文案接入）：扫码 → 轮询 → 交换 → 落盘。
// 状态机全部复用 shared 的 AuthManager，本页只做「把 QrSession/AuthFinalizeResult 翻成界面」。
// 🔴 P1-2：状态文案改成持有 StringResource（LaunchedEffect 里只赋值资源，不做组合期调用），
//   动态正文（服务端/异常 message）单独放 errorText，渲染时才拼。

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
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.error_qr_failed
import com.gigi.tcg.shared.generated.login_choose_role_title
import com.gigi.tcg.shared.generated.login_qr_image_desc
import com.gigi.tcg.shared.generated.login_status_choose_role
import com.gigi.tcg.shared.generated.login_status_generating
import com.gigi.tcg.shared.generated.p0_app_subtitle
import com.gigi.tcg.shared.generated.p0_credential_local_only
import com.gigi.tcg.shared.generated.p0_exchange_failed
import com.gigi.tcg.shared.generated.p0_login_cancelled
import com.gigi.tcg.shared.generated.p0_login_expired
import com.gigi.tcg.shared.generated.p0_login_finalizing
import com.gigi.tcg.shared.generated.p0_login_failed_title
import com.gigi.tcg.shared.generated.p0_login_no_role
import com.gigi.tcg.shared.generated.p0_login_scanned
import com.gigi.tcg.shared.generated.p0_login_subtitle
import com.gigi.tcg.shared.generated.p0_login_waiting
import com.gigi.tcg.shared.generated.p0_qr_loading
import com.gigi.tcg.shared.generated.p0_qr_refresh
import com.gigi.tcg.shared.generated.p0_region_unsupported
import com.gigi.tcg.shared.generated.p0_role_candidate
import com.gigi.tcg.shared.generated.p0_role_candidate_level
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val QR_PIXELS = 420

@Composable
fun LoginP0Screen(container: DesktopAppContainer, onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()

    var qrUrl by remember { mutableStateOf<String?>(null) }
    var statusRes by remember { mutableStateOf(Res.string.login_status_generating) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var noRoleNotice by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<AuthFinalizeResult.BoundRole>>(emptyList()) }
    var confirmedCookies by remember { mutableStateOf<List<String>>(emptyList()) }
    var reloadKey by remember { mutableStateOf(0) }

    val exchangeFailedText = stringResource(Res.string.p0_exchange_failed)
    val scanHint = stringResource(Res.string.p0_login_subtitle)

    LaunchedEffect(reloadKey) {
        errorText = null
        noRoleNotice = false
        candidates = emptyList()
        qrUrl = null
        statusRes = Res.string.login_status_generating

        val created = try {
            container.auth.createQrLogin()
        } catch (e: Exception) {
            statusRes = Res.string.error_qr_failed
            errorText = e.message ?: exchangeFailedText
            return@LaunchedEffect
        }
        qrUrl = created.url
        statusRes = Res.string.p0_login_waiting

        container.auth.pollQrStatus(created).collect { session ->
            when (session) {
                QrSession.Polling -> statusRes = Res.string.p0_login_waiting
                QrSession.Scanned -> statusRes = Res.string.p0_login_scanned
                QrSession.Expired -> {
                    statusRes = Res.string.p0_login_expired
                    reloadKey++
                }
                QrSession.Cancelled -> {
                    statusRes = Res.string.p0_login_cancelled
                    reloadKey++
                }
                is QrSession.Confirmed -> {
                    confirmedCookies = session.cookieFragments
                    statusRes = Res.string.p0_login_finalizing
                    val result = try {
                        container.auth.finalize(session.cookieFragments)
                    } catch (e: Exception) {
                        errorText = e.message ?: exchangeFailedText
                        statusRes = Res.string.p0_login_failed_title
                        return@collect
                    }
                    when (result) {
                        is AuthFinalizeResult.Success -> onLoggedIn()
                        is AuthFinalizeResult.SelectRole -> {
                            candidates = result.candidates
                            statusRes = Res.string.login_status_choose_role
                        }
                        is AuthFinalizeResult.NoRole -> {
                            statusRes = Res.string.p0_login_failed_title
                            noRoleNotice = true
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
            Text(
                "$BRAND · ${stringResource(Res.string.p0_app_subtitle)}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                scanHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box(
                modifier = Modifier
                    .size((QR_PIXELS + 40).dp)
                    .background(Color.White, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = remember(qrUrl) {
                    qrUrl?.let { url -> runCatching { QrEncoder.encodeSkiaImage(url, QR_PIXELS).toComposeImageBitmap() }.getOrNull() }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(Res.string.login_qr_image_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(QR_PIXELS.dp),
                    )
                } else {
                    Text(stringResource(Res.string.p0_qr_loading), color = Color.Black)
                }
            }

            Text(stringResource(statusRes), style = MaterialTheme.typography.bodyLarge)
            if (noRoleNotice) {
                Text(
                    stringResource(Res.string.p0_login_no_role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            errorText?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            if (candidates.isNotEmpty()) {
                Text(stringResource(Res.string.login_choose_role_title), style = MaterialTheme.typography.titleMedium)
                candidates.forEach { candidate ->
                    val server = ServerId.from(candidate.region)
                    val unsupportedText = stringResource(Res.string.p0_region_unsupported, candidate.region.orEmpty())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            if (server == null) {
                                errorText = unsupportedText
                                return@OutlinedButton
                            }
                            scope.launch {
                                runCatching { container.auth.finalize(confirmedCookies, server) }
                                    .onSuccess { r ->
                                        when (r) {
                                            is AuthFinalizeResult.Success -> onLoggedIn()
                                            is AuthFinalizeResult.NoRole -> noRoleNotice = true
                                            is AuthFinalizeResult.SelectRole -> Unit
                                        }
                                    }
                                    .onFailure { errorText = it.message ?: exchangeFailedText }
                            }
                        }) {
                            Text(roleLabel(candidate))
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { reloadKey++ }) { Text(stringResource(Res.string.p0_qr_refresh)) }
                if (errorText != null) {
                    OutlinedButton(onClick = { reloadKey++ }) { Text(stringResource(RetryLabel)) }
                }
            }
            Text(
                stringResource(Res.string.p0_credential_local_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 角色候选按钮文案：有等级带 Lv，无等级走三参版本（避免给 3 参模板塞第 4 个参数） */
@Composable
private fun roleLabel(candidate: AuthFinalizeResult.BoundRole): String {
    val region = candidate.regionName ?: candidate.region.orEmpty()
    val nickname = candidate.nickname ?: ""
    val level = candidate.level
    return if (level != null) {
        stringResource(Res.string.p0_role_candidate_level, region, nickname, candidate.uid, level.toString())
    } else {
        stringResource(Res.string.p0_role_candidate, region, nickname, candidate.uid)
    }
}
