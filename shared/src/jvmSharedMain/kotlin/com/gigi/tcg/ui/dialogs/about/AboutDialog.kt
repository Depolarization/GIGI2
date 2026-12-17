// 「说明」对话框外壳（原「关于 GIGI」）：正文交给 AboutScreen，底部只留 [关闭]。
//
// 2026-12-15 改造：更新检查从本对话框拆出去，成为「我的」页「关于」卡片里的独立条目
// （标题「检查更新」+ 副标题=版本名），结果弹窗由 UpdateCheckHost 统一托管。
// 理由：更新是**动作**，和「读说明」不是同一类操作；塞在说明底部既不可发现（要先进对话框），
// 又让一个只读页面挂着会发网络请求的按钮。搬走后本对话框回归纯说明。
//
// 仍保留的三个约定：
// ① 反馈入口不丢 —— AboutScreen 正文里有 B 站主页链接（appendLink(BILIBILI_FEEDBACK_URL)）。
// ② 文案全走 R.string（项目符号 / 分隔符 / 括号都不写死在代码里）。
// ③ 链接跳转的「无浏览器 → 复制 + 提示」兜底在 rememberLinkOpener 里。

package com.gigi.tcg.ui.dialogs.about

import com.gigi.tcg.di.GigiContainer

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_title
import com.gigi.tcg.shared.generated.action_close
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.gigi.tcg.ui.about.AboutScreen
import com.gigi.tcg.ui.about.rememberAboutViewModel

@Composable
fun AboutDialog(container: GigiContainer, onClose: () -> Unit) {
    val viewModel = rememberAboutViewModel(container)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.about_title)) },
        text = { AboutScreen(viewModel = viewModel) },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}