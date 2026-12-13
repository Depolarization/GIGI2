// 组牌器的卡面小件（V57）：卡面 / 空位 / 张数角标。
// 样式沿用「我的卡组」卡面的口径（160:275 比例、8dp 圆角、左上角 ×N 角标 = scrim 半透明底 +
// inverseOnSurface 字），卡池与抽屉共用，不在两处各画一份。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.deckbuilder_unknown_card
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.components.CARD_FACE_ASPECT_RATIO
import com.gigi.tcg.ui.components.ContextMenuItem
import com.gigi.tcg.ui.components.DeckCardShape
import com.gigi.tcg.ui.components.DesktopContextMenuArea

private val SLOT_CORNER = 8.dp
private val SLOT_DASH = 6.dp
private val SLOT_STROKE = 1.dp

/**
 * 一张牌的卡面。[badgeText] 是左上角角标（卡池 = `n/max`，抽屉 = `×n`；null 不画）。
 * [onClick] 为 null 表示卡面不可点；[onLongClick] 与 [onClick] 可以只给一个。
 * [enabled] = false 时点击 / 长按都不触发（导入 / 产出在途时锁住卡池）。
 * 卡面统一走 [AppImage] 的默认 shimmer + crossfade，与卡牌图鉴列表同一套加载动画。
 * 资料缺失（[DeckCard.name] 为 null）时盖一层「未知卡牌」：缩略图为空会让 AppImage 画破图占位，对玩家没有信息量。
 */
@Composable
internal fun DeckCardFace(
    card: DeckCard,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onCountClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    contextMenu: List<ContextMenuItem> = emptyList(),
) {
    // clip 在 clickable 之前：点击水波纹才会被圆角裁掉（反过来会溢出成直角）
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val base = modifier
        .clip(DeckCardShape)
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .then(
            if (hovered && enabled) {
                Modifier.border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                    shape = DeckCardShape,
                )
            } else {
                Modifier
            },
        )
    val interactive = when {
        onClick == null && onLongClick == null -> base
        onLongClick == null -> base
            .hoverable(hoverSource, enabled = enabled)
            .clickable(enabled = enabled, onClick = onClick!!)
        // 长按与点击同时存在：combinedClickable 才有两个手势位；点按语义不变
        else -> base
            .hoverable(hoverSource, enabled = enabled)
            .combinedClickable(
                enabled = enabled,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick,
            )
    }
    val face: @Composable () -> Unit = {
        Box(
            modifier = interactive,
            contentAlignment = Alignment.Center,
        ) {
        AppImage(
            model = card.thumbUrl,
            contentDescription = card.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
        if (card.name == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.deckbuilder_unknown_card),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp),
                )
            }
        }
        if (badgeText != null) {
            CountBadge(
                text = badgeText,
                modifier = Modifier.align(Alignment.TopStart),
                onClick = onCountClick,
                enabled = enabled,
            )
        }
        }
    }
    // P2-6：桌面右键入口（菜单项由调用点给，动作复用原业务回调）；Android actual 直接渲染 face
    DesktopContextMenuArea(items = contextMenu) { face() }
}

/** 角色空位：虚线框 +「空位」，提示这里还能放一张角色牌 */
@Composable
internal fun EmptyRoleSlot(modifier: Modifier = Modifier, label: String) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier.drawBehind {
            drawRoundRect(
                color = outline,
                cornerRadius = CornerRadius(SLOT_CORNER.toPx(), SLOT_CORNER.toPx()),
                style = Stroke(
                    width = SLOT_STROKE.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(SLOT_DASH.toPx(), SLOT_DASH.toPx())),
                ),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 让调用方按 160:275 给卡面定尺寸的便捷修饰（「我的卡组」同一比例） */
internal fun Modifier.cardFaceAspectRatio(): Modifier = aspectRatio(CARD_FACE_ASPECT_RATIO)

/**
 * 张数角标：配色照 MyDecksPage 的 DeckCardTile（scrim 半透明黑底 + inverseOnSurface，压在图上两主题都可读）。
 * V58：抽屉里可点 ⇒ 清空这一叠（卡面本身的点按仍走详情，互不冲突）。
 */
@Composable
private fun CountBadge(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val base = modifier
        .padding(3.dp)
        .clip(RoundedCornerShape(4.dp))
        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
        // clickable 放在内层 padding 之前：可见角标整块都算热区（否则边缘 5dp/1dp 会落到卡面的详情点击）
        .let { if (onClick != null) it.clickable(enabled = enabled, onClick = onClick) else it }
        .padding(horizontal = 5.dp, vertical = 1.dp)
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        color = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = base,
    )
}
