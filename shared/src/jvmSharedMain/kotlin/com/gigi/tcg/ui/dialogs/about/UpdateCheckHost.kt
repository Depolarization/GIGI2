// 检查更新的结果托管（2026-12-15 从 AboutDialog 拆出）。
//
// 为什么要单独的宿主：更新入口搬到「我的」页的卡片条目后，点击不再发生在对话框里，
// 结果弹窗的宿主必须跟着上移，否则「检查中→有结果」的跃迁没有稳定的组合位置。
//
// 仍沿用原口径（原 AboutDialog 注释里的三条，行为不变）：
// ① VM 挂在宿主作用域，跨开关复用；上一轮遗留的终态不弹，只消费**本次点击**引起的
//    Checking→终态跃迁（checkRequested 标记）。
// ② 结果不叠在说明之上：说明对话框与结果弹窗互斥（说明由 GigiNavHost 的 aboutOpen 控制，
//    本宿主不参与，所以二者天然不会同时出现）。
// ③ 标记存普通 remember，旋转/重组后重置，不会重复弹。

package com.gigi.tcg.ui.dialogs.about

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_update_check
import com.gigi.tcg.shared.generated.about_update_dialog_download
import com.gigi.tcg.shared.generated.about_update_dialog_source
import com.gigi.tcg.shared.generated.about_update_dialog_title
import com.gigi.tcg.shared.generated.about_update_dialog_versions
import com.gigi.tcg.shared.generated.about_update_download_started
import com.gigi.tcg.shared.generated.about_update_status_failed
import com.gigi.tcg.shared.generated.about_update_status_up_to_date
import com.gigi.tcg.shared.generated.action_close
import com.gigi.tcg.shared.generated.common_unknown
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigi.tcg.data.github.GITHUB_RELEASES_URL
import com.gigi.tcg.data.github.UpdateUrlPolicy
import com.gigi.tcg.ui.about.AboutViewModel
import com.gigi.tcg.ui.about.UpdateState
import com.gigi.tcg.ui.about.isCheckFinished
import com.gigi.tcg.ui.about.rememberLinkOpener
import com.gigi.tcg.ui.components.LocalToast

/**
 * 挂在「我的」页（或任何持有 [AboutViewModel] 的宿主）上的更新结果出口。
 *
 * 只渲染**结果弹窗**；「检查中」的视觉反馈由入口行自己负责（trailing 转圈 + 禁点）。
 */
@Composable
fun UpdateCheckHost(container: GigiContainer, viewModel: AboutViewModel) {
    val openUrl = rememberLinkOpener()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var checkRequested by remember { mutableStateOf(false) }
    var pendingResult by remember { mutableStateOf<UpdateState?>(null) }
    LaunchedEffect(updateState) {
        val state = updateState
        if (state is UpdateState.Checking) {
            checkRequested = true
        } else if (checkRequested && state.isCheckFinished) {
            pendingResult = state
            checkRequested = false
        }
    }

    pendingResult?.let { result ->
        UpdateResultDialog(
            container = container,
            state = result,
            onOpenUrl = openUrl,
            onClose = { pendingResult = null },
        )
    }
}

@Composable
private fun UpdateResultDialog(
    container: GigiContainer,
    state: UpdateState,
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit,
) {
    when (state) {
        is UpdateState.Available -> {
            val info = state.info
            val unknown = stringResource(Res.string.common_unknown)
            // P1-4c：系统下载器与权限都走平台口。P2-5：桌面 updateDownloader 已是真身
            // （Windows ZIP → ~/Downloads/GIGI），不再是「一律回落浏览器」。
            val downloader = container.updateDownloader
            val requestStorage = LocalPlatform.current.rememberStoragePermissionRequest()
            val toast = LocalToast.current
            val startedText = stringResource(Res.string.about_update_download_started)
            val target = info.downloadUrl?.takeIf { it.isNotBlank() } ?: GITHUB_RELEASES_URL

            // 入队成功才算「已开始下载」；返回 null 一律回落浏览器（判据见 UpdateDownloader.enqueue）
            // V52：候选链镜像优先（国内直连 16KB/s），清单带 sha256 才允许套镜像
            val candidates = remember(target, info.sha256) {
                UpdateUrlPolicy.downloadCandidates(target, info.sha256)
            }
            val startSystemDownload: () -> Boolean = {
                val started = downloader?.enqueue(
                    candidates = candidates,
                    versionName = info.latestVersionName,
                    expectedSha256 = info.sha256,
                ) == true
                if (started) toast(startedText)
                started
            }
            AlertDialog(
                onDismissRequest = onClose,
                title = { Text(stringResource(Res.string.about_update_dialog_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            stringResource(
                                Res.string.about_update_dialog_versions,
                                container.appVersionName,
                                info.latestVersionName ?: unknown,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        info.releaseNotes?.takeIf { it.isNotBlank() }?.let { notes ->
                            Spacer(Modifier.size(8.dp))
                            Text(notes, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(Res.string.about_update_dialog_source, info.source),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            when {
                                // 只有「文件直链」才配走本平台下载通道；页面型 URL 一律交给浏览器
                                downloader == null || !downloader.isDirectAsset(target) -> onOpenUrl(target)
                                // 写公共 Download 目录要运行时权限：先申请，拿到再入队；被拒则回落浏览器
                                else -> requestStorage { granted ->
                                    // 系统下载器不可用（被停用等）也不静默
                                    if (!granted || !startSystemDownload()) onOpenUrl(target)
                                }
                            }
                            onClose()
                        },
                    ) { Text(stringResource(Res.string.about_update_dialog_download)) }
                },
                dismissButton = {
                    TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) }
                },
            )
        }
        is UpdateState.UpToDate -> SimpleResultDialog(
            title = stringResource(Res.string.about_update_check),
            message = stringResource(Res.string.about_update_status_up_to_date, state.source),
            onClose = onClose,
        )
        is UpdateState.Failed -> SimpleResultDialog(
            title = stringResource(Res.string.about_update_check),
            message = stringResource(Res.string.about_update_status_failed),
            detail = state.message,
            onClose = onClose,
        )
        else -> Unit
    }
}

@Composable
private fun SimpleResultDialog(
    title: String,
    message: String,
    onClose: () -> Unit,
    detail: String? = null,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                Text(message)
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) }
        },
    )
}