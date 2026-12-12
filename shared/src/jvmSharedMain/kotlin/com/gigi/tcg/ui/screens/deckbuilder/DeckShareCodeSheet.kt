// 组牌器分享码面板（V60/P0）：生成成功后用 ModalBottomSheet 展示 68 字符，
// 复制 / 分享都由玩家在面板里主动点——不再像 V59 那样一生成就写剪贴板 + 弹 Snackbar。
// 面板只在 [code] 非 null 时出现；关闭后由 Route 置空，草稿不变时下次直接复用 ViewModel 缓存。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_close
import com.gigi.tcg.shared.generated.action_share
import com.gigi.tcg.shared.generated.deckbuilder_copied
import com.gigi.tcg.shared.generated.deckbuilder_copy
import com.gigi.tcg.shared.generated.deckbuilder_share_code_hint
import com.gigi.tcg.shared.generated.deckbuilder_share_code_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeckShareCodeSheet(code: String?, onDismiss: () -> Unit) {
    if (code == null) return
    // P1-4c：复制 / 分享都走平台口
    val platform = LocalPlatform.current
    val shareLabel = stringResource(Res.string.action_share)
    var copied by remember(code) { mutableStateOf(false) }
    // 「已复制」只亮一下，避免玩家以为按钮卡住了
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // 内容限高 0.8 倍可用高并可滚动；宽上限 560dp 后居中，超宽屏不无限拉伸，窄屏手机不被压缩
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.8f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Column(
                modifier = Modifier
                    // 顺序要紧：widthIn 在外、fillMaxWidth 在内（先夹到 560，再填满这 560）
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
            ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(Res.string.deckbuilder_share_code_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 8.dp),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(Res.string.action_close),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    text = code,
                    // 68 位分享码允许折行：窄面板内不横向溢出，仍可整段选中复制
                    softWrap = true,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(12.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.deckbuilder_share_code_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        platform.copyToClipboard(code)
                        copied = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(
                            if (copied) Res.string.deckbuilder_copied else Res.string.deckbuilder_copy,
                        ),
                    )
                }
                Button(
                    onClick = { platform.share(code) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(shareLabel)
                }
            }
            }
            }
        }
    }
}
