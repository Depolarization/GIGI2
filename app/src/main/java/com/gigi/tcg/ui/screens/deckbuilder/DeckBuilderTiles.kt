// 组牌器的卡面小件（V57）：卡面 / 空位 / 张数角标。
// 样式沿用「我的卡组」卡面的口径（160:275 比例、8dp 圆角、左上角 ×N 角标 = scrim 半透明底 +
// inverseOnSurface 字），卡池与抽屉共用，不在两处各画一份。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gigi.tcg.R
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.screens.my.CARD_FACE_ASPECT_RATIO
import com.gigi.tcg.ui.screens.my.DeckCardShape
import com.gigi.tcg.ui.screens.my.cardCountLabel

private val SLOT_CORNER = 8.dp
private val SLOT_DASH = 6.dp
private val SLOT_STROKE = 1.dp

/**
 * 一张牌的卡面。[count] 为携带张数（> 1 才画角标，口径同「我的卡组」）；[onClick] 为 null 表示不可点。
 * 资料缺失（[DeckCard.name] 为 null）时盖一层「未知卡牌」：缩略图为空会让 AppImage 画破图占位，对玩家没有信息量。
 */
@Composable
internal fun DeckCardFace(
    card: DeckCard,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onClick: (() -> Unit)? = null,
) {
    // clip 在 clickable 之前：点击水波纹才会被圆角裁掉（反过来会溢出成直角）
    val base = modifier
        .clip(DeckCardShape)
        .background(MaterialTheme.colorScheme.surfaceVariant)
    Box(
        modifier = if (onClick != null) base.clickable(onClick = onClick) else base,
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
                    text = stringResource(R.string.deckbuilder_unknown_card),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp),
                )
            }
        }
        val countLabel = cardCountLabel(count, stringResource(R.string.my_deck_card_count_prefix))
        if (countLabel != null) {
            CountBadge(text = countLabel, modifier = Modifier.align(Alignment.TopStart))
        }
    }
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

/** 张数角标：配色照 MyDecksPage 的 DeckCardTile（scrim 半透明黑底 + inverseOnSurface，压在图上两主题都可读） */
@Composable
private fun CountBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        color = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = modifier
            .padding(3.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
