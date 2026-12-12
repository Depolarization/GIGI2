// 组牌器的分享码导入对话框（V57，V61 去粘贴按钮）：单行输入 + 取消 / 导入。
// 输入框右侧不再有剪贴板按钮，粘贴交给系统键盘 / 长按；导入失败在对话框内联具体原因并保留输入。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.deckbuilder_import
import com.gigi.tcg.shared.generated.deckbuilder_import_hint
import com.gigi.tcg.shared.generated.deckbuilder_import_length_error
import com.gigi.tcg.shared.generated.deckbuilder_import_overwrite_hint
import com.gigi.tcg.shared.generated.deckbuilder_import_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
 * [onConfirm] 只在输入去空白后恰好 68 字符时才会被调用（[normalizeShareCode]）。
 * V61：粘贴按钮已移除；输入长度不对时点「导入」会在框下给本地提示，服务端 / 网络错误由 [errorText] 内联。
 * [importing] 为 true 时确认键显示进度并禁止重复提交；关闭对话框仍允许。
 */
@Composable
internal fun DeckImportDialog(
    existingRoleCount: Int,
    existingActionCount: Int,
    errorText: String? = null,
    importing: Boolean = false,
    onTextChange: () -> Unit = {},
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val hint = stringResource(Res.string.deckbuilder_import_hint)
    val lengthError = stringResource(Res.string.deckbuilder_import_length_error, SHARE_CODE_LENGTH)
    val normalized = normalizeShareCode(text)
    val localError = if (attempted && text.isNotBlank() && normalized == null) lengthError else null
    val hasExistingDeck = existingRoleCount + existingActionCount > 0
    val shownError = errorText ?: localError

    fun submit() {
        if (importing) return
        val code = normalizeShareCode(text)
        if (code == null) {
            attempted = true
        } else {
            attempted = false
            onConfirm(code)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // 标题块承接「这是什么 + 会覆盖什么」，正文只留输入框：不再单列一段帮助文案
        title = {
            Column {
                Text(stringResource(Res.string.deckbuilder_import_title))
                if (hasExistingDeck) {
                    Text(
                        text = stringResource(
                            Res.string.deckbuilder_import_overwrite_hint,
                            existingRoleCount,
                            existingActionCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        text = {
            // 正文限高 0.8 倍可用高并可滚动：小窗不裁切；宽度在 280~560dp 之间自适应，窄屏手机不受上限挤压。
            // 注意 maxHeight 只有进 BoxWithConstraints 的 scope 才有，所以限高挂在它的内层容器上
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxHeight * 0.8f)
                        .verticalScroll(rememberScrollState()),
                ) {
                OutlinedTextField(
                    value = text,
                    // 分享码是 Base64 字符集：输入过程直接剔除空白，省得「粘贴带换行」被误判成非法长度
                    onValueChange = { input ->
                        text = input.filterNot(Char::isWhitespace)
                        attempted = false
                        onTextChange()
                    },
                    modifier = Modifier
                        // 顺序要紧：widthIn 在外、fillMaxWidth 在内（先夹到 280~560，再填满）
                        .widthIn(min = 280.dp, max = 560.dp)
                        .fillMaxWidth()
                        // P2-7：桌面硬件 Enter = 导入（与 IME「完成」同一 submit 入口）、Esc = 关闭；
                        // 手机不挂该修饰符，IME 行为逐字不变
                        .desktopKeyHandling(onSubmit = { submit() }, onClear = onDismiss),
                    // 占位符写清长度要求，输入后由支持文本承担同一件事，两者不会同时出现
                    placeholder = { Text(hint) },
                    singleLine = true,
                    isError = shownError != null,
                    supportingText = if (shownError != null) {
                        { Text(shownError, color = MaterialTheme.colorScheme.error) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        // Compose 1.9 起用 autoCorrectEnabled（可空）取代已弃用的 autoCorrect：false = 明确关闭联想纠正
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = text.isNotBlank() && !importing) {
                if (importing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    // 覆盖语义已由标题下的短句承担，按钮只留动作词，避免同屏重复两次「覆盖」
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
