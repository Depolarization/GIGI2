// 玩家信息页的分区外壳（GIGI2 #2，2026-12-18 晚版式重定）。
//
// 外壳规格对齐 Arco 首页数据卡：12dp 圆角 / surfaceContainerLow+1dp tonal / 16dp 内边距 /
// 标题 titleMedium（onSurface，不再是设置卡那种小号 primary 标题）/ 标题→内容 12dp。
//
// 2026-12-19 用户口径：加载态不再自绘分区骨架/灰块占位，统一复用工程共享 LoadingView；
// 本文件只保留真实内容分区共用的卡片外壳与版式常量。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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

/** 卡面真实比例 160:275（接口 covers / 荣誉角色卡面 / 收藏页同一口径） */
const val CARD_FACE_ASPECT: Float = 160f / 275f
