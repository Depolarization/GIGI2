// 玩家信息页的分区外壳与骨架（GIGI2 #2，2026-12-18 晚版式重定）。
//
// 外壳规格对齐 Arco 首页数据卡：12dp 圆角 / surfaceContainerLow+1dp tonal / 16dp 内边距 /
// 标题 titleMedium（onSurface，不再是设置卡那种小号 primary 标题）/ 标题→内容 12dp。
// 骨架与内容共用同一张卡，落地时不跳高度。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.components.ShimmerBox

/** 卡片圆角（与 Arco 数据卡同档） */
internal val PLAYER_CARD_SHAPE = RoundedCornerShape(12.dp)

/** 卡片内边距（Arco 数据卡 lg） */
internal val PLAYER_CARD_PADDING = 16.dp

/** 卡片标题 → 内容间距（Arco md） */
internal val PLAYER_TITLE_GAP = 12.dp

/** 分区卡片外壳：标题行（标题 + 可选计数 + 可选副标题）+ 内容 */
@Composable
fun PlayerSectionCard(
    title: String,
    count: Int = 0,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PLAYER_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(PLAYER_CARD_PADDING)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (count > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.height(PLAYER_TITLE_GAP))
            content()
        }
    }
}

/** 单个分区的骨架：标题立即出现（让用户知道下面会有什么），内容用扫光条占位 */
@Composable
fun PlayerSectionSkeleton(
    title: String,
    rows: Int = 2,
    modifier: Modifier = Modifier,
) {
    PlayerSectionCard(title = title, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(rows.coerceAtLeast(1)) { index ->
                ShimmerBox(
                    Modifier
                        .fillMaxWidth(if (index == 0) 0.9f else 0.6f)
                        .height(if (index == 0) 22.dp else 14.dp),
                )
            }
        }
    }
}

/**
 * 身份头骨架：56dp 圆 + 两条短条（昵称 24 / UID 16）+ 段位块骨架（徽章 42.5×36 + 名称/星级条 16）。
 * 右块 36 + 2 + 16 = 54dp ≤ 头像 56dp，与真实卡同形同高（卡高仍 88dp）。
 */
@Composable
fun PlayerIdentitySkeleton(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PLAYER_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(PLAYER_CARD_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShimmerBox(Modifier.size(56.dp), shape = CircleShape)
            Spacer(Modifier.width(12.dp))
            // 与真实文本同高：titleMedium 行高 24dp + bodySmall 行高 16dp = 40dp（行盒直接相接）
            Column(Modifier.weight(1f)) {
                ShimmerBox(Modifier.fillMaxWidth(0.6f).height(24.dp))
                ShimmerBox(Modifier.fillMaxWidth(0.4f).height(16.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ShimmerBox(Modifier.size(width = 42.5.dp, height = 36.dp))
                Spacer(Modifier.height(2.dp))
                ShimmerBox(Modifier.size(width = 44.dp, height = 16.dp))
            }
        }
    }
}

/**
 * 展示角色格骨架：3 列 × 2 行，每格 = 卡面比例 shimmer + 两行文字条，与真实格子同尺寸 ⇒ 落地时不跳动。
 */
@Composable
fun ShowcaseGridSkeleton(modifier: Modifier = Modifier, count: Int = 3) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(count.coerceAtLeast(1)) {
                    Column(Modifier.weight(1f)) {
                        ShimmerBox(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(CARD_FACE_ASPECT),
                            shape = RoundedCornerShape(8.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.7f).height(12.dp))
                        Spacer(Modifier.height(4.dp))
                        ShimmerBox(Modifier.fillMaxWidth(0.45f).height(10.dp))
                    }
                }
            }
        }
    }
}

/** 卡面真实比例 160:275（接口 covers / 荣誉角色卡面 / 收藏页同一口径） */
const val CARD_FACE_ASPECT: Float = 160f / 275f