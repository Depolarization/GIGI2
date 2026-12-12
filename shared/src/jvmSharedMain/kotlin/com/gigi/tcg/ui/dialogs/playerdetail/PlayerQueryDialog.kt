// 玩家查询弹窗：移植 web/src/components/PlayerQueryDialog.tsx。
// 校验对齐原版——仅接受 9 位纯数字，不符合提示"UID不符合格式"且不发请求。
// 本任务不提供全局 controller：合法提交仅回调 onSubmit(uid)，由调用页负责关闭并 openPlayerDetail。

package com.gigi.tcg.ui.dialogs.playerdetail

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_cancel
import com.gigi.tcg.shared.generated.action_query
import com.gigi.tcg.shared.generated.error_uid_invalid
import com.gigi.tcg.shared.generated.query_title
import com.gigi.tcg.shared.generated.query_uid_hint
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.gigi.tcg.ui.components.desktopKeyHandling

@Composable
fun PlayerQueryDialog(onSubmit: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val invalidUidError = stringResource(Res.string.error_uid_invalid)

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.length != 9 || trimmed.any { !it.isDigit() }) {
            error = invalidUidError
            return
        }
        error = ""
        onSubmit(trimmed)
    }

    AlertDialog(
        onDismissRequest = {
            error = ""
            onClose()
        },
        title = { Text(stringResource(Res.string.query_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.filter(Char::isDigit).take(9)
                        error = ""
                    },
                    // P2-7：桌面硬件 Enter = 查询（与 IME「完成」同一入口）、Esc = 取消关闭；
                    // 手机上 desktopKeyHandling 直接返回原 Modifier，IME 行为不变
                    modifier = Modifier
                        .fillMaxWidth()
                        .desktopKeyHandling(
                            onSubmit = { submit() },
                            onClear = {
                                error = ""
                                onClose()
                            },
                        ),
                    label = { Text(stringResource(Res.string.query_uid_hint)) },
                    singleLine = true,
                    isError = error.isNotEmpty(),
                    supportingText = { if (error.isNotEmpty()) Text(error) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) { Text(stringResource(Res.string.action_query)) }
        },
        dismissButton = {
            TextButton(onClick = {
                error = ""
                onClose()
            }) { Text(stringResource(Res.string.action_cancel)) }
        },
    )
}
