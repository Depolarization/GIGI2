// 组牌器的分享码导入对话框（V57）：单行输入 + 「粘贴」+ 取消 / 导入。
// 输入框范式照 PlayerQueryDialog（OutlinedTextField + KeyboardActions）。
// 剪贴板读取沿用工程现口径 LocalClipboardManager（已废弃，但 PlayerDetailDialog / MyDecksPage 都在用它，不在本棒单独换新 API）。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.gigi.tcg.R
import com.gigi.tcg.ui.components.LocalToast

/**
 * [onConfirm] 只在输入去空白后恰好 68 字符时才会被调用（[normalizeShareCode]），与「导入」按钮的可用态同一判据。
 * 粘贴按钮读系统剪贴板：剪贴板里没有合法长度的内容时只提示、不改输入框。
 */
@Composable
internal fun DeckImportDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val showToast = LocalToast.current
    val hint = stringResource(R.string.deckbuilder_import_hint)
    val pasteLabel = stringResource(R.string.deckbuilder_import_paste)
    val clipboardEmpty = stringResource(R.string.deckbuilder_clipboard_empty)
    val canConfirm = normalizeShareCode(text) != null

    fun submit() {
        normalizeShareCode(text)?.let(onConfirm)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.deckbuilder_import_title)) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    // 分享码是 Base64 字符集：输入过程直接剔除空白，省得「粘贴带换行」被误判成非法长度
                    onValueChange = { input -> text = input.filterNot(Char::isWhitespace) },
                    modifier = Modifier.weight(1f),
                    label = { Text(hint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        // Compose 1.9 起用 autoCorrectEnabled（可空）取代已弃用的 autoCorrect：false = 明确关闭联想纠正
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                IconButton(onClick = {
                    @Suppress("DEPRECATION")
                    val pasted = clipboard.getText()?.text.orEmpty()
                    val normalized = normalizeShareCode(pasted)
                    if (normalized == null) {
                        showToast(clipboardEmpty)
                    } else {
                        text = normalized
                    }
                }) {
                    Icon(imageVector = Icons.Outlined.ContentPaste, contentDescription = pasteLabel)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = canConfirm) {
                Text(stringResource(R.string.deckbuilder_import))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
