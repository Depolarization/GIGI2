// 设置区条目（2026-12-19 四项卡框设置口径）：
// 下载卡：角色牌边框（默认普通）、行动牌边框（默认普通）；
// 导出卡：角色牌边框（默认钻卡）、行动牌边框（默认普通）、字体；
// 字体条目文案 = 实际生效字体名（系统字体 / 思源黑体 / 已保存本地字体），不混入下载状态词；
//   未安装点「思源黑体」弹下载确认对话框（体积 / 进度 / 失败重试），成功才写 prefs；
//   「本地字体…」选文件 → 输入显示名（≤6 码点、拒绝同名）→ 私有目录落盘。
// 卡框当前值提升为 Compose 状态：选中后本地 state 与 prefs 同步更新，菜单底色与右侧文本立即刷新；
// 下拉菜单锚定条目右缘（TopEnd 内层 Box），不遮左侧图标/文字。

package com.gigi.tcg.ui.screens.my

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Portrait
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigi.tcg.di.UiPrefsPort
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.action_reselect
import com.gigi.tcg.shared.generated.action_save
import com.gigi.tcg.shared.generated.deck_frame_style_diamond
import com.gigi.tcg.shared.generated.deck_frame_style_gold
import com.gigi.tcg.shared.generated.deck_frame_style_normal
import com.gigi.tcg.shared.generated.font_action_cancel
import com.gigi.tcg.shared.generated.font_action_download
import com.gigi.tcg.shared.generated.font_action_retry
import com.gigi.tcg.shared.generated.font_download_size
import com.gigi.tcg.shared.generated.font_local_entry
import com.gigi.tcg.shared.generated.font_local_name_error_duplicate
import com.gigi.tcg.shared.generated.font_local_pick_invalid
import com.gigi.tcg.shared.generated.font_local_name_error_empty
import com.gigi.tcg.shared.generated.font_local_name_error_long
import com.gigi.tcg.shared.generated.font_local_name_error_save
import com.gigi.tcg.shared.generated.font_local_name_title
import com.gigi.tcg.shared.generated.font_setting_entry_label
import com.gigi.tcg.shared.generated.font_state_available
import com.gigi.tcg.shared.generated.font_state_failed
import com.gigi.tcg.shared.generated.font_state_offline
import com.gigi.tcg.shared.generated.font_state_system
import com.gigi.tcg.shared.generated.font_state_verify_failed
import com.gigi.tcg.shared.generated.font_state_downloading
import com.gigi.tcg.shared.generated.frame_style_action_title
import com.gigi.tcg.shared.generated.frame_style_role_title
import com.gigi.tcg.ui.export.DeckFrameStyle
import com.gigi.tcg.ui.export.FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY
import com.gigi.tcg.ui.export.FRAME_STYLE_ACTION_EXPORT_PREF_KEY
import com.gigi.tcg.ui.export.FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY
import com.gigi.tcg.ui.export.FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY
import com.gigi.tcg.ui.export.frameStyleActionDownload
import com.gigi.tcg.ui.export.frameStyleActionExport
import com.gigi.tcg.ui.export.frameStyleCharacterDownload
import com.gigi.tcg.ui.export.frameStyleCharacterExport
import com.gigi.tcg.ui.export.font.FontChoice
import com.gigi.tcg.ui.export.font.FontDownloadStatus
import com.gigi.tcg.ui.export.font.FontSettingState
import com.gigi.tcg.ui.export.font.FontSettingsViewModel
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.export.font.LocalFontNameError
import com.gigi.tcg.ui.export.font.LocalFontRecord
import com.gigi.tcg.ui.export.font.formatFontSizeMiB
import com.gigi.tcg.ui.export.font.localFontBaseName
import com.gigi.tcg.ui.export.font.validateLocalFontName
import com.gigi.tcg.ui.platform.rememberLocalFontPicker
import org.jetbrains.compose.resources.stringResource

/** 下载卡 · 角色牌边框条目（详情页角色静态卡面下载样式） */
@Composable
internal fun CharacterDownloadStyleEntryRow(prefs: UiPrefsPort) {
    FrameStyleRow(
        label = stringResource(Res.string.frame_style_role_title),
        leadingIcon = Icons.Outlined.Portrait,
        initial = prefs.frameStyleCharacterDownload(),
        onPick = { prefs.put(FRAME_STYLE_CHARACTER_DOWNLOAD_PREF_KEY, it.name.lowercase()) },
    )
}

/** 下载卡 · 行动牌边框条目（详情页行动静态卡面下载样式） */
@Composable
internal fun ActionDownloadStyleEntryRow(prefs: UiPrefsPort) {
    FrameStyleRow(
        label = stringResource(Res.string.frame_style_action_title),
        leadingIcon = Icons.Outlined.Style,
        initial = prefs.frameStyleActionDownload(),
        onPick = { prefs.put(FRAME_STYLE_ACTION_DOWNLOAD_PREF_KEY, it.name.lowercase()) },
    )
}

/** 导出卡 · 角色牌边框条目（导出图角色牌槽位样式） */
@Composable
internal fun CharacterExportFrameEntryRow(prefs: UiPrefsPort) {
    FrameStyleRow(
        label = stringResource(Res.string.frame_style_role_title),
        leadingIcon = Icons.Outlined.Portrait,
        initial = prefs.frameStyleCharacterExport(),
        onPick = { prefs.put(FRAME_STYLE_CHARACTER_EXPORT_PREF_KEY, it.name.lowercase()) },
    )
}

/** 导出卡 · 行动牌边框条目（导出图行动牌槽位样式） */
@Composable
internal fun ActionExportFrameEntryRow(prefs: UiPrefsPort) {
    FrameStyleRow(
        label = stringResource(Res.string.frame_style_action_title),
        leadingIcon = Icons.Outlined.Style,
        initial = prefs.frameStyleActionExport(),
        onPick = { prefs.put(FRAME_STYLE_ACTION_EXPORT_PREF_KEY, it.name.lowercase()) },
    )
}

/**
 * 样式下拉条目：行高 / 内边距 / 图标尺寸 / 文字基线与同页其他 EntryRow 一致；
 * 选中态只用底色、不加勾选图标；当前值由 Compose 状态持有，onPick 同步更新 state 与 prefs。
 */
@Composable
private fun FrameStyleRow(
    label: String,
    leadingIcon: ImageVector,
    initial: DeckFrameStyle,
    onPick: (DeckFrameStyle) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(initial) }
    Box(Modifier.fillMaxWidth()) {
        EntryRow(
            label = label,
            leadingIcon = leadingIcon,
            trailing = styleLabel(current),
            onClick = { open = true },
            showChevron = false,
        )
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DeckFrameStyle.entries.forEach { style ->
                    DropdownMenuItem(
                        modifier = if (style == current) {
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        } else {
                            Modifier
                        },
                        text = { Text(styleLabel(style)) },
                        onClick = {
                            current = style
                            onPick(style)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun styleLabel(style: DeckFrameStyle): String = when (style) {
    DeckFrameStyle.Normal -> stringResource(Res.string.deck_frame_style_normal)
    DeckFrameStyle.Gold -> stringResource(Res.string.deck_frame_style_gold)
    DeckFrameStyle.Diamond -> stringResource(Res.string.deck_frame_style_diamond)
}

/** 字体条目：右侧只显实际生效字体名；未安装点「思源黑体」走下载确认对话框；本地字体在下拉内选择 */
@Composable
internal fun FontEntryRow(viewModel: FontSettingsViewModel) {
    var open by remember { mutableStateOf(false) }
    var confirmOpen by remember { mutableStateOf(false) }
    var nameDialogOpen by rememberSaveable { mutableStateOf(false) }
    // 选到合法文件后带入名称框的预填名（去最后一级后缀，保留原字符不截断）
    var pendingName by rememberSaveable { mutableStateOf("") }
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val selected = state.effectiveChoice
    val toastAction = LocalToastAction.current
    // 文案在组合作用域解析，非法回调内只持有文案与重选动作
    val invalidText = stringResource(Res.string.font_local_pick_invalid)
    val reselectLabel = stringResource(Res.string.action_reselect)
    var pickerLauncher: (() -> Unit)? = null
    val pickLocalFont = rememberLocalFontPicker(
        onPicked = { bytes, _, fileName ->
            viewModel.addLocalFont(bytes)
            pendingName = localFontBaseName(fileName)
            nameDialogOpen = true
        },
        onInvalid = {
            // 不可渲染 / 读取失败：不弹名称框、不拷贝不写配置；提示条 action 重开系统选择器
            toastAction(invalidText, reselectLabel, SnackbarDuration.Long) { pickerLauncher?.invoke() }
        },
    )
    pickerLauncher = pickLocalFont
    // 下载成功（Available）即关闭确认对话框，右侧落到「思源黑体」
    LaunchedEffect(state.status) {
        if (state.status is FontDownloadStatus.Available) confirmOpen = false
    }
    // 确认框打开时若清单体积尚未就绪（刚进页面/上次拉取失败）补拉一次，避免显示「约 — MiB」
    LaunchedEffect(confirmOpen) {
        if (confirmOpen) viewModel.ensureManifest()
    }
    // 选中本地字体（落盘成功后 effectiveChoice 回到 Local）即关闭名称对话框
    LaunchedEffect(selected) {
        if (selected is FontChoice.Local) nameDialogOpen = false
    }
    Box {
        EntryRow(
            label = stringResource(Res.string.font_setting_entry_label),
            leadingIcon = Icons.Outlined.TextFields,
            trailing = fontDisplayName(selected, state.localFonts),
            onClick = { open = true },
            showChevron = false,
        )
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    modifier = if (selected == FontChoice.System) {
                        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    } else {
                        Modifier
                    },
                    text = { Text(stringResource(Res.string.font_state_system)) },
                    onClick = {
                        viewModel.selectSystem()
                        open = false
                    },
                )
                DropdownMenuItem(
                    modifier = if (selected == FontChoice.NotoSansCjkSc) {
                        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    } else {
                        Modifier
                    },
                    text = { Text(stringResource(Res.string.font_state_available)) },
                    onClick = {
                        if (state.installed) {
                            viewModel.selectNotoSans()
                        } else {
                            confirmOpen = true
                        }
                        open = false
                    },
                )
                state.localFonts.forEach { record ->
                    DropdownMenuItem(
                        modifier = if (selected is FontChoice.Local && selected.id == record.id) {
                            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        } else {
                            Modifier
                        },
                        text = { Text(record.name) },
                        onClick = {
                            viewModel.selectLocal(record.id)
                            open = false
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.font_local_entry)) },
                    onClick = {
                        pickLocalFont()
                        open = false
                    },
                )
            }
        }
    }
    if (confirmOpen) {
        FontDownloadConfirmDialog(
            state = state,
            onDownload = { viewModel.requestNotoSans() },
            onRetry = { viewModel.requestNotoSans() },
            onDismiss = { confirmOpen = false },
        )
    }
    if (nameDialogOpen) {
        LocalFontNameDialog(
            initialName = pendingName,
            state = state,
            onConfirm = { name -> viewModel.confirmLocalFont(name) },
            onDismiss = {
                viewModel.cancelLocalFont()
                nameDialogOpen = false
            },
        )
    }
}

/** 实际生效字体 → 展示名（系统字体 / 思源黑体 / 本地字体显示名；不含状态词、体积或百分比） */
@Composable
private fun fontDisplayName(choice: FontChoice, localFonts: List<LocalFontRecord>): String = when (choice) {
    FontChoice.NotoSansCjkSc -> stringResource(Res.string.font_state_available)
    is FontChoice.Local -> localFonts.firstOrNull { it.id == choice.id }?.name
        ?: stringResource(Res.string.font_state_system)
    FontChoice.System -> stringResource(Res.string.font_state_system)
}

/**
 * 本地字体名称输入对话框：[initialName] 为所选文件名去后缀后的预填名（可能超长 / 为空），
 * 仍走既有 validateLocalFontName 校验；预填超 6 码点时错误视图直接显示超长错误、保存禁用，不静默截断。
 * 错误走输入框错误视图（isError + supportingText），不弹 Toast。
 */
@Composable
private fun LocalFontNameDialog(
    initialName: String,
    state: FontSettingState,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    val error = validateLocalFontName(name, state.localFonts.map { it.name })
    val errorText = when (error) {
        LocalFontNameError.Empty -> stringResource(Res.string.font_local_name_error_empty)
        LocalFontNameError.TooLong -> stringResource(Res.string.font_local_name_error_long)
        LocalFontNameError.Duplicate -> stringResource(Res.string.font_local_name_error_duplicate)
        null -> ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.font_local_name_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = error != null,
                    supportingText = { Text(errorText) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Text),
                )
                if (state.localSaveError != null) {
                    Text(
                        stringResource(Res.string.font_local_name_error_save),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = error == null) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

/** 下载确认对话框：未安装时点「思源黑体」弹出；显示体积 / 下载进度 / 失败原因，可重试或关闭 */
@Composable
private fun FontDownloadConfirmDialog(
    state: FontSettingState,
    onDownload: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val status = state.status
    val downloading = status is FontDownloadStatus.Downloading
    val failed = status is FontDownloadStatus.Failed ||
        status is FontDownloadStatus.VerifyFailed ||
        status is FontDownloadStatus.Offline
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.font_state_available)) },
        text = {
            Column {
                when {
                    downloading -> Text(
                        stringResource(
                            Res.string.font_state_downloading,
                            (status as FontDownloadStatus.Downloading).percent,
                        ),
                    )
                    failed -> Text(
                        state.errorMessage ?: stringResource(
                            when (status) {
                                FontDownloadStatus.VerifyFailed -> Res.string.font_state_verify_failed
                                FontDownloadStatus.Offline -> Res.string.font_state_offline
                                else -> Res.string.font_state_failed
                            },
                        ),
                    )
                    else -> Text(
                        stringResource(Res.string.font_download_size, formatFontSizeMiB(state.totalBytes)),
                    )
                }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.font_action_cancel))
                }
                failed -> Row {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.font_action_cancel))
                    }
                    TextButton(onClick = onRetry) {
                        Text(stringResource(Res.string.font_action_retry))
                    }
                }
                else -> Row {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.font_action_cancel))
                    }
                    TextButton(onClick = onDownload) {
                        Text(stringResource(Res.string.font_action_download))
                    }
                }
            }
        },
    )
}
