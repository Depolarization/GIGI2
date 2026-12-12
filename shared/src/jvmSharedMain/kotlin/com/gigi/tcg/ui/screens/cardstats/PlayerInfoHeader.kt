// P1-4b：从 app 的 ui/screens/cardstats/CardStatsRoute.kt 抽出（原文件的尾段），
// 因为首页 HomeRoute 直接 import 本组件，而首页按本棒要迁进 :shared —— 跨模块后
// internal 不再可见，故整体改为 public（同包同名 ⇒ app 侧 PlayerInfoCard 与首页调用点零改动）。
package com.gigi.tcg.ui.screens.cardstats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.theme.tierColor

/**
 * 玩家信息头的几何常量（首页个人信息卡与卡牌统计页共用，单一来源）。
 */
internal const val PLAYER_INFO_AVATAR_DP = 64
internal const val PLAYER_INFO_TEXT_COLUMN_GAP_DP = 12
internal const val PLAYER_INFO_UID_LINE_GAP_DP = 4

/**
 * 玩家信息头：64dp 头像 + 文本列（**昵称 / 段位 / UID 三行纵向分列**）。
 * 首页个人信息卡照抄本结构，段位无值时整段不渲染（不是渲染占位）。
 *
 * 🔴 **V41/V43：昵称与段位必须纵向分列，不得合回单个 Text。**
 * V37-3 曾按用户建议把两者合并成**单个** Text + `SpanStyle` 染色（见上方历史 KDoc），
 * 但单Text + `maxLines=1` ⇒ **整行共用一个省略号**，长昵称会把段位截进省略号里
 * （玩家侧实测复现，弹窗那边同轮已改）。现行口径：
 *  昵称 `titleMedium`+Bold+`maxLines=3` / 段位 `titleSmall`+Medium+`tierColor` /
 *  UID `bodySmall`+onSurfaceVariant，同一 `Column` 同一 start ⇒ 三行左缘天然对齐。
 *
 * 🔴 **本函数所在文件在 V44 被整文件 `git checkout` 回退过一次，V41/V43 的纵向分列被连带撤销**
 * ⇒ 连带打挂 `StatsRowMetricsTest` / `HomeProfileLayoutTest` / `HomeReloadModeTest` 三个测试。
 * 教训：**不要对多轮共改的文件做整文件回退**，改前先 `git diff`确认没有别人的成果混在里面。
 *
 * 身份块内不加行间距（靠字号 + 颜色区分层级），仅段位 ↔ UID 走 [PLAYER_INFO_UID_LINE_GAP_DP]。
 */
@Composable
fun PlayerInfoHeader(
    avatarUrl: String?,
    nickname: String,
    tier: String,
    uid: String,
    modifier: Modifier = Modifier,
) {
    // tier 为空 ⇒ 整段不渲染（不是渲染占位）；段位名未命中色表时 tierColor 回落到
    // onSurfaceVariant，文字照旧显示，只是不着色（与旧结构同一口径）。
    // 🔴 tierColor() 是 @Composable：Text 的**具名实参在组合期求值**，所以可以像弹窗侧
    // （PlayerDetailDialog.HeaderRow，已真机验证）那样直接内联调用，不必先存成局部 val。
    // ⚠️ 措辞纪律：本函数体位于 HomeProfileLayoutTest 的 nickLineChunk 切片内，而该切片
    // **不剔除注释**，故此处不得出现 V37-3 时代的行内染色 API 名（写了会被断言判挂）。
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Avatar(url = avatarUrl, size = PLAYER_INFO_AVATAR_DP.dp, contentDescription = nickname)
        Column(Modifier.weight(1f).padding(start = PLAYER_INFO_TEXT_COLUMN_GAP_DP.dp)) {
            Text(
                text = nickname,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                // 🔴 V41：允许多行，否则长昵称会与段位抢同一行的省略号
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            if (tier.isNotEmpty()) {
                Text(
                    text = tier,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = tierColor(tier),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(PLAYER_INFO_UID_LINE_GAP_DP.dp))
            // UID 与昵称/段位同一 Column、同一 start ⇒ 左缘天然对齐
            Text(
                uid,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
