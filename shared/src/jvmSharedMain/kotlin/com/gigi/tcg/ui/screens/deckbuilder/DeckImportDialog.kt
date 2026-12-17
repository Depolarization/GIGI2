// 组牌器的分享码导入对话框（极简）：标题 + 单行输入 + 取消 / 导入。
// 输入框不设占位/帮助/警告/错误文案；导入结果统一走底部 Snackbar（成功 / 失败）。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.deckbuilder_import
import com.gigi.tcg.shared.generated.deckbuilder_import_hint
import com.gigi.tcg.shared.generated.deckbuilder_import_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.components.desktopKeyHandling

/**
 * [onConfirm] 收到去空白后的原始输入，由调用方规范化并校验长度。
 * [importing] 为 true 时确认键显示进度并禁止重复提交。
 */
@Composable
internal fun DeckImportDialog(
    importing: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (!importing && text.isNotBlank()) onConfirm(text)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.deckbuilder_import_title)) },
        text = {
            OutlinedTextField(
                value = text,
                // 分享码是 Base64 字符集：输入过程直接剔除空白，省得「粘贴带换行」被误判成非法长度
                onValueChange = { input -> text = input.filterNot(Char::isWhitespace) },
                modifier = Modifier
                    // 顺序要紧：widthIn 在外、fillMaxWidth 在内（先夹到 280~560，再填满）
                    .widthIn(min = 280.dp, max = 560.dp)
                    .fillMaxWidth()
                    // 桌面硬件 Enter = 导入，Esc = 关闭；手机不挂该修饰符
                    .desktopKeyHandling(onSubmit = { submit() }, onClear = onDismiss),
                placeholder = { Text(stringResource(Res.string.deckbuilder_import_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                enabled = !importing,
            )
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = text.isNotBlank() && !importing) {
                if (importing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(Res.string.deckbuilder_import))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}