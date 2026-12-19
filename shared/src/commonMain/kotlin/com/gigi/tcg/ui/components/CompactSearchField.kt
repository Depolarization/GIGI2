// V62（方案 D）：组牌器 / 天梯 / 图鉴共用的紧凑搜索框。48dp 高、全圆角胶囊、surfaceContainerHigh 底，
// 与图鉴的 KeywordField 视觉一致；不再用 OutlinedTextField（边框 + 56dp 高在组牌器里过重）。
//
// 左右对称 48dp 触控槽位：左槽 20dp Search，右槽「24dp 圆底 + 16dp ×」。
// 清空槽位常驻占位（空态 alpha=0 且 disabled、不挂点击），输入区宽度零跳动。

package com.gigi.tcg.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.deckbuilder_search_clear
import org.jetbrains.compose.resources.stringResource

@Composable
fun CompactSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    /** P2-7：桌面上按硬件 Enter 的语义（不传 = 只把焦点交还给页面）；Android 不受影响 */
    onSubmit: (() -> Unit)? = null,
) {
    // 几何（48dp 胶囊，两侧外边距对等）：
    // - 左 / 右槽位各 48dp 触控槽，槽内 contentAlignment = Center；
    // - 左槽 20dp Search（onSurfaceVariant）；右槽 24dp 圆底（surfaceContainerHighest）+ 16dp Close（onSurfaceVariant）；
    // - 48dp 槽内 24dp 圆居中 ⇒ 圆缘距槽缘 (48-24)/2 = 12dp；槽贴胶囊边（外 padding 0）⇒ 圆右缘距胶囊右边 12dp（口径 10–12dp）；
    //   左 20dp 图标居中 ⇒ 图标缘距胶囊左边 (48-20)/2 = 14dp。
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 0.dp, end = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左槽：Search 图标（48dp 触控槽，与右槽同一套尺寸 / 对齐规范）
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            // P2-7：桌面加硬件 Enter（提交）/ Esc（清空并离开输入框）；手机上本修饰符原样返回
            modifier = Modifier
                .weight(1f)
                .desktopKeyHandling(onSubmit = onSubmit, onClear = { onValueChange("") }),
            singleLine = true,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        // 右槽：清空按钮常驻占位。空态 alpha=0 且 enabled=false（不挂点击、不出现占位灰圆）；
        // 输入后整体淡入，槽位宽度不变 ⇒ 文字区宽度零跳动。
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    enabled = value.isNotEmpty(),
                    onClick = { onValueChange("") },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 🔴 alpha 必须在 background 之前：Compose 的 alpha 只作用于其后的图层，写在后面只会淡出 Icon，
            // 圆底仍不透明常驻（真机反馈 bug）。alpha 在前 ⇒ 空态圆底 + 叉号整体不可见。
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .alpha(if (value.isNotEmpty()) 1f else 0f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(Res.string.deckbuilder_search_clear),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
