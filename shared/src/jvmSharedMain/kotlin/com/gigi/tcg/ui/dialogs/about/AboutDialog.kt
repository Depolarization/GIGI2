package com.gigi.tcg.ui.dialogs.about

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_title
import com.gigi.tcg.shared.generated.about_update_check
import com.gigi.tcg.shared.generated.about_update_checking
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.gigi.tcg.ui.about.AboutScreen
import com.gigi.tcg.ui.about.UpdateState
import com.gigi.tcg.ui.about.isCheckFinished
import com.gigi.tcg.ui.about.rememberAboutViewModel
import com.gigi.tcg.ui.about.rememberLinkOpener
import com.gigi.tcg.ui.components.LocalToast
// V40-D：「去下载」优先走**系统下载器**（通知栏进度 + 完成后可点开安装），不再一律丢给浏览器。
// 🔴 系统下载器改变的是「下载体验」（进度、断点续传、装完可点），**不改变可达性**：
// 维护者给的是 GitHub release 直链时，github.com 本机实测 000（超时），浏览器与下载器同样连不上；
// 想让国内用户真能下到，只能由维护者在仓库 update.json 里配一个国内可达的直链（详见 UpdateDownloader KDoc）。
// 非直链（releases 列表页 / tag 详情页）与系统下载器不可用 ⇒ 一律回落浏览器，绝不静默。
//
// 关于对话框外壳（V10-B / V10-E）：正文交给 AboutScreen，按钮语义收拢到本对话框底部一行。
// V10-E：三枚按钮在窄屏下互相挤压（用户真机反馈），移除「反馈」只保留
// [检查更新]（Checking 期禁用防重复触发）[关闭]。反馈入口不丢 —— AboutScreen 正文里
// 已有 B 站主页链接（appendLink(BILIBILI_FEEDBACK_URL)），点正文即可跳转。
// Material3 AlertDialog 只有 confirm/dismiss 两个槽位，为保「同一行、顺序固定」把两枚
// TextButton 一起放进 confirmButton 的 Row 里。
//
// 检查结果不叠在「关于」之上：AboutDialog 整体换成结果弹窗，二者互斥。宿主 GigiNavHost
// 是 `if (aboutOpen) AboutDialog(...)`，先调 onClose 会连结果弹窗一起卸载，所以「关闭关于」
// 用内容整体替换实现，用户点掉结果弹窗时才真正 onClose 退出。
// VM 挂在 Activity 作用域：上一轮遗留的终态不再弹结果，只消费本次点出来的 Checking→终态跃迁；
// 标记存普通 remember，旋转后随组合体重置，不会重复弹。

@Composable
fun AboutDialog(container: GigiContainer, onClose: () -> Unit) {
    val viewModel = rememberAboutViewModel(container)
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

    val result = pendingResult
    if (result != null) {
        UpdateResultDialog(container = container, state = result, onOpenUrl = openUrl, onClose = onClose)
        return
    }

    val checking = updateState is UpdateState.Checking
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.about_title)) },
        text = { AboutScreen(viewModel = viewModel) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = viewModel::checkUpdate,
                    enabled = !checking,
                ) {
                    Text(
                        stringResource(
                            if (checking) Res.string.about_update_checking
                            else Res.string.about_update_check,
                        ),
                    )
                }
                TextButton(onClick = onClose) {
                    Text(stringResource(Res.string.action_close))
                }
            }
        },
    )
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
                                // Q- 写公共 Download 目录要运行时权限：先申请，拿到再入队；被拒则回落浏览器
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
