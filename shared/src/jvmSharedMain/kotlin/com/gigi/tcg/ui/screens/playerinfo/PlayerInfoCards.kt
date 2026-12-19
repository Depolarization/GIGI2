// 玩家信息页的分区卡片（GIGI2 #2，2026-12-18 晚版式重定）。
//
// 版式基准：对齐 Arco 首页数据卡（ArcoSectionCard / KpiTile / ProfileCard）：
// - 卡片 12dp 圆角 + 16dp 内边距；分区标题 titleMedium；标题→内容 12dp；
// - 概览 = 2 列 KPI 网格：第一列指标文本左缘与标题左缘同点（都从卡片 16dp 开始），
//   每格上下 16dp（Arco KpiTile lg）+ 行间 12dp；数值统一 headlineMedium + tnum，
//   超宽按比例缩字号（绝不截断），各指标同字号；
// - 身份卡（2026-12-18 二次对齐 Arco ProfileCard）：56dp 头像 + 昵称 titleMedium 16/24 +
//   UID bodySmall 12/16 + 最右侧 36dp 段位块（徽章图标 + 图标下方段位名 labelMedium + 官方星形图标）；
// - 最近对局：对齐「收藏对局」三段式卡（两侧阵容簇 + 中间胜负/模式/时间），每场一张 Card。
//
// 2026-12-18 深夜（对照原神赛事官网个人主页）：
// - 官网段位表达 = 徽章图标 + 段位名 + 独立星形图标，不把 ★ 字符拼进大字号数值；
//   GIGI 概览因此移除「段位」指标（赤金★×n 在 28sp 下窄屏必触发省略），
//   改为挂在身份卡徽章图标下方；概览只留 5 格：天梯/巅峰 → 角色牌/行动牌 → 牌手等级（独占末行左列）。
//
// 2026-12-18 晚用户口径：
// - 无数据的卡片直接隐藏（展示角色/胜冠之试/最近对局/参赛经历均不再画空态文案）；
// - B 源 covers 只作同名角色卡面来源，未匹配的手牌不再进展示角色列表；
// - 隐私子块隐藏（is_hide_replays）仍走行级锁定条 PrivateRow，不静默吃掉。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.gigi.tcg.data.model.EntryExperience
import com.gigi.tcg.data.model.GcgHonorCharacter
import com.gigi.tcg.data.model.GcgMatch
import com.gigi.tcg.domain.Block
import com.gigi.tcg.domain.CardCatalog
import com.gigi.tcg.domain.PlayerChallenge
import com.gigi.tcg.domain.PlayerCollection
import com.gigi.tcg.domain.PlayerProfile
import com.gigi.tcg.domain.PlayerScores
import com.gigi.tcg.domain.ShowcaseCard
import com.gigi.tcg.domain.getTierStars
import com.gigi.tcg.domain.mergeShowcaseCards
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.common_unknown
import com.gigi.tcg.shared.generated.detail_history_section
import com.gigi.tcg.shared.generated.detail_points
import com.gigi.tcg.shared.generated.detail_proficiency
import com.gigi.tcg.shared.generated.detail_roles_section
import com.gigi.tcg.shared.generated.home_recent_games
import com.gigi.tcg.shared.generated.home_result_lose
import com.gigi.tcg.shared.generated.home_result_win
import com.gigi.tcg.shared.generated.my_challenge_entry
import com.gigi.tcg.shared.generated.my_challenge_honor_title
import com.gigi.tcg.shared.generated.my_challenge_win_unit
import com.gigi.tcg.shared.generated.player_collect_ratio
import com.gigi.tcg.shared.generated.player_identity_uid
import com.gigi.tcg.shared.generated.player_private_section
import com.gigi.tcg.shared.generated.player_self_badge
import com.gigi.tcg.shared.generated.player_section_overview
import com.gigi.tcg.shared.generated.score_ladder
import com.gigi.tcg.shared.generated.score_peak
import com.gigi.tcg.shared.generated.state_empty_response
import com.gigi.tcg.shared.generated.stats_action_collected
import com.gigi.tcg.shared.generated.stats_char_collected
import com.gigi.tcg.shared.generated.stats_player_level
import com.gigi.tcg.shared.generated.tier_badge_brass
import com.gigi.tcg.shared.generated.tier_badge_gold
import com.gigi.tcg.shared.generated.tier_badge_phantom
import com.gigi.tcg.shared.generated.tier_badge_silver
import com.gigi.tcg.shared.generated.tier_star
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.components.DesktopRefreshAction
import com.gigi.tcg.ui.components.ShimmerBox
import com.gigi.tcg.ui.components.tierName
import com.gigi.tcg.ui.screens.my.formatGcgDateTime
import com.gigi.tcg.ui.theme.LocalSemanticColors
import com.gigi.tcg.ui.theme.SemanticColors
import com.gigi.tcg.ui.theme.tierColor
import kotlin.math.max
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.stringResource

// ─────────── 版式尺寸（对齐 Arco 首页数据卡口径） ───────────

/** 身份卡头像：56dp（Arco 首页 ProfileCard `ProfileAvatarSize` 同档） */
private val PLAYER_AVATAR_SIZE = 56.dp

/** 身份卡最右段位徽章：emblem 原图 248×210（已从官方 392×278 徽章裁掉底部长条），
 *  高 36dp 对齐 Arco `ProfileBadgeSize`，按原图比例宽 42.5dp */
private val TIER_BADGE_WIDTH = 42.5.dp
private val TIER_BADGE_HEIGHT = 36.dp

/** 徽章下方的段位名 + 官方星形图标：36 + 2 + 16 = 54dp ≤ 头像 56dp ⇒ 卡高仍 88dp 不变。
 *  星形图取自赛事官网个人主页星级图标（44×42），10dp/颗、星距 1dp，最多 5 颗。 */
private val TIER_META_GAP = 2.dp
private val TIER_STAR_SIZE = 10.dp
private val TIER_STAR_GAP = 1.dp
private val TIER_NAME_STAR_GAP = 3.dp

/** 概览 KPI 网格：列间距 12dp（Arco md）、行间距 12dp（Arco md）；
 *  标签↔数值无额外间距（Arco KpiTile 的 label Row 与 value Box 直接相接，行高自带留白，
 *  实测行 pitch 268px = 16dp 上 + 52dp 内容 + 16dp 下 + 12dp 行间）；
 *  每格上下内边距 16dp（Arco KpiTile lg）⇒ 标题→首标签 12+16=28dp、行间 16+12+16=44dp、末行→卡底 16+16=32dp */
private val KPI_COLUMN_GAP = 12.dp
private val KPI_ROW_GAP = 12.dp
private val KPI_CELL_VERTICAL_PADDING = 16.dp

/** KPI 占位骨架高度：labelMedium 16 + headlineMedium lineHeight 36 = 52dp（无 label↔value 间距） */
private val KPI_SHIMMER_HEIGHT = 52.dp

/** KPI 数值字号下限（超宽按比例缩小但不低于此值；与 Arco KpiTile 同口径） */
private const val KPI_MIN_FONT_SP = 12f

/** 收藏对局三段式口径（与 MyFavoritesPage 同值，保证两处对局卡观感一致） */
private const val REPLAY_AVATAR_SIZE_DP = 32
private const val REPLAY_AVATAR_OVERLAP_DP = 8
private const val REPLAY_MAX_AVATARS = 4
private const val REPLAY_ROW_GAP_DP = 8
private const val REPLAY_CARD_PADDING_DP = 12

/**
 * 详情头像取值：接口头像优先，空白/缺失时回落到入口列表头像。
 * 两者都为空才返回 null（交给 Avatar 画灰底 Person 占位）——即"确实没有任何头像可用"。
 * 契约由 PlayerDetailAvatarTest 锁定（页面化后从弹窗原样迁来，语义不变）。
 */
fun resolveAvatarUrl(avatarUrl: String?, fallback: String?): String? =
    avatarUrl?.takeIf { it.isNotBlank() } ?: fallback?.takeIf { it.isNotBlank() }

/** 分区四态里只有 Data 有值；其余（含 Hidden/Absent）都返回 null */
private val <T> Block<T>.dataOrNull: T?
    get() = (this as? Block.Data<T>)?.value

// ---------------- 身份头 ----------------

@Composable
fun PlayerIdentityCard(
    profile: PlayerProfile,
    entryAvatar: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val nicknameText = profile.nickname ?: stringResource(Res.string.common_unknown)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = PLAYER_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        // 动作入口全部不在卡片里：⋮ 菜单在壳层顶栏最右（PlayerTopBarMenu），
        // 桌面刷新在内容最右（手机不渲染、不占宽）。段位（徽章 + 名称 + 星级）挂在最右侧，
        // 不占概览 KPI 格（官方赛事官网同款分工：段位属身份区，不进数据网格）。
        Row(
            modifier = Modifier.fillMaxWidth().padding(PLAYER_CARD_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(
                url = resolveAvatarUrl(profile.avatarUrl, entryAvatar),
                size = PLAYER_AVATAR_SIZE,
                contentDescription = profile.nickname,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = nicknameText,
                        style = MaterialTheme.typography.titleMedium,
                        // 单行省略（Arco ProfileCard 同构）：昵称再长也只会省略，不会吃掉 UID
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (profile.isSelf) {
                        Spacer(Modifier.width(6.dp))
                        SelfBadge()
                    }
                }
                // 两行节奏：titleMedium(24) + bodySmall(16) 行盒直接相接（Arco ProfileCard 同构，无额外间距）。
                // UID 前缀照抄 Arco ProfileCard 的 `account_uid`（"UID %1$s"，UID 与数字之间一个半角空格）。
                Text(
                    text = stringResource(Res.string.player_identity_uid, profile.uid),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TierBadge(score = profile.ladderScore)
            // 桌面刷新（手机直接返回、不占位）
            DesktopRefreshAction(refreshing = refreshing, onClick = onRefresh)
        }
    }
}

/** 段位徽章图：按天梯积分落档（黄铜/星银/赤金/影幻），无段位返回 null 不占位。 */
private fun tierBadgeResOf(score: Int?): DrawableResource? = when (getTierStars(score ?: 0).tier) {
    "黄铜", "黃銅", "Brass" -> Res.drawable.tier_badge_brass
    "星银", "星銀", "Silver" -> Res.drawable.tier_badge_silver
    "赤金", "Gold" -> Res.drawable.tier_badge_gold
    "影幻", "幻影", "Phantom" -> Res.drawable.tier_badge_phantom
    else -> null
}

/**
 * 身份卡最右的段位块（对照原神赛事官网个人主页的段位表达）：
 * 官网 = 徽章图标（带缎带）+ 段位名居中压在缎带上 + 下方独立星形图标（每颗一张 44×42 图，不是 ★ 字符）。
 * GIGI 的徽章是裁掉缎带的 36dp 纯 emblem（尺寸经用户确认合适），因此把段位名与星形图标放到图标下方：
 * 名称 labelMedium 12/16（tierColor 随主题取段位色）+ 官方星形图 10dp/颗（最多 5 颗）。
 * 无段位（score 空或 <1）整块不渲染，不留空占位。
 */
@Composable
private fun TierBadge(score: Int?) {
    val tier = score?.let { getTierStars(it) }?.takeIf { it.tier.isNotEmpty() } ?: return
    val res = tierBadgeResOf(score) ?: return
    val starBitmap = imageResource(Res.drawable.tier_star)
    Spacer(Modifier.width(8.dp))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            bitmap = imageResource(res),
            contentDescription = null,
            modifier = Modifier.size(width = TIER_BADGE_WIDTH, height = TIER_BADGE_HEIGHT),
        )
        Spacer(Modifier.height(TIER_META_GAP))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tierName(tier),
                style = MaterialTheme.typography.labelMedium,
                color = tierColor(tier.tier),
                maxLines = 1,
            )
            if (tier.stars > 0) {
                Spacer(Modifier.width(TIER_NAME_STAR_GAP))
                repeat(tier.stars) { index ->
                    if (index > 0) Spacer(Modifier.width(TIER_STAR_GAP))
                    Image(
                        bitmap = starBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(TIER_STAR_SIZE),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelfBadge() {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = stringResource(Res.string.player_self_badge),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

// ---------------- 概览 ----------------
//
// 固定顺序（2026-12-18 深夜，对照原神赛事官网个人主页后用户定稿）：
//   第一行：天梯积分    ｜ 巅峰积分
//   第二行：角色牌收集  ｜ 行动牌收集
//   第三行：牌手等级（独占末行左列，右列留空）
// 「段位」指标已移出概览：官网的段位是身份区的徽章图标 + 段位名 + 星形图标，不进数据网格；
// 挂到身份卡徽章下方后，「赤金★×5」也不再挤满 28sp 数值位触发省略。
// 第一列文本与标题同左缘（都从卡片 16dp 起），两列等宽 + 12dp 列间距，右边距由网格自然收齐。
// 任一行没有任何可展示内容即整行不画；数据源仍在加载时该格出骨架。

@Composable
fun PlayerOverviewCard(profile: PlayerProfile) {
    val scores = profile.scores
    val collection = profile.collection
    // 两条都既无数据也不在加载 ⇒ 整卡不渲染（由源级横幅说明原因）
    if (scores !is Block.Data && scores !is Block.Loading &&
        collection !is Block.Data && collection !is Block.Loading
    ) {
        return
    }
    val semantic = LocalSemanticColors.current
    val scoreValue = (scores as? Block.Data)?.value
    val collectionValue = (collection as? Block.Data)?.value
    val level = collectionValue?.level
    val showLevelRow = collection is Block.Loading || level != null
    val showCollectRow = collection is Block.Loading || collectionValue != null

    PlayerSectionCard(title = stringResource(Res.string.player_section_overview)) {
        Column(verticalArrangement = Arrangement.spacedBy(KPI_ROW_GAP)) {
            // 第一行：天梯积分 / 巅峰积分
            when {
                scores is Block.Loading -> KpiGridRow {
                    KpiShimmer(Modifier.weight(1f))
                    KpiShimmer(Modifier.weight(1f))
                }
                scoreValue != null -> KpiGridRow {
                    KpiMetric(
                        label = stringResource(Res.string.score_ladder),
                        value = scoreValue.ladder.toString(),
                        valueColor = semantic.win,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetric(
                        label = stringResource(Res.string.score_peak),
                        value = scoreValue.peak.toString(),
                        valueColor = semantic.gold,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // 第二行：角色牌收集 / 行动牌收集（无进度条，字号与其他指标一致；两项始终同行）
            if (showCollectRow) {
                when {
                    collection is Block.Loading -> KpiGridRow {
                        KpiShimmer(Modifier.weight(1f))
                        KpiShimmer(Modifier.weight(1f))
                    }
                    collectionValue != null -> KpiGridRow {
                        KpiMetric(
                            label = stringResource(Res.string.stats_char_collected),
                            value = collectText(collectionValue.avatarGained, collectionValue.avatarTotal),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        KpiMetric(
                            label = stringResource(Res.string.stats_action_collected),
                            value = collectText(collectionValue.actionGained, collectionValue.actionTotal),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            // 第三行：牌手等级（单独一行，仅左列一格；右列留空保持两列网格对齐）
            if (showLevelRow) {
                KpiGridRow {
                    when {
                        collection is Block.Loading -> KpiShimmer(Modifier.weight(1f))
                        else -> KpiMetric(
                            label = stringResource(Res.string.stats_player_level),
                            value = level?.toString() ?: "—",
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun KpiGridRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KPI_COLUMN_GAP),
        content = content,
    )
}

@Composable
private fun KpiShimmer(modifier: Modifier = Modifier) {
    // 与 KpiMetric 同几何：上下 16dp（KPI_CELL_VERTICAL_PADDING）+ 内容 52dp ⇒ 骨架/实载等高
    ShimmerBox(
        modifier
            .fillMaxWidth()
            .padding(vertical = KPI_CELL_VERTICAL_PADDING)
            .height(KPI_SHIMMER_HEIGHT),
    )
}

@Composable
internal fun KpiMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(vertical = KPI_CELL_VERTICAL_PADDING)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FittedKpiValue(value = value, color = valueColor)
    }
}

/**
 * 指标数值：headlineMedium(28/36) + tnum 等宽；超宽按可用宽度比例缩字号（下限 12sp），
 * 仍保持单行、不加省略号；lineHeight 不缩放 ⇒ 同行两格高度一致。口径同 Arco KpiTile。
 */
@Composable
private fun FittedKpiValue(value: String, color: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val baseStyle = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum")
        val widthPx = constraints.maxWidth
        val style = remember(value, measurer, widthPx, baseStyle) {
            val measuredPx = measurer.measure(
                text = AnnotatedString(value),
                style = baseStyle,
                softWrap = false,
                maxLines = 1,
            ).size.width
            baseStyle.copy(
                fontSize = fittedKpiFontSizeSp(
                    baseFontSizeSp = baseStyle.fontSize.value,
                    measuredWidthPx = measuredPx,
                    availableWidthPx = widthPx,
                ).sp,
            )
        }
        Text(
            text = value,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

/** 数值自适应字号（纯函数，口径与 Arco fittedKpiFontSizeSp 一致；供单测钉死「绝不截断」）。 */
internal fun fittedKpiFontSizeSp(
    baseFontSizeSp: Float,
    measuredWidthPx: Int,
    availableWidthPx: Int,
    minFontSizeSp: Float = KPI_MIN_FONT_SP,
): Float {
    if (baseFontSizeSp <= 0f || availableWidthPx <= 0 || measuredWidthPx <= availableWidthPx) {
        return baseFontSizeSp
    }
    val scaled = baseFontSizeSp * availableWidthPx.toFloat() / measuredWidthPx * 0.98f
    return scaled.coerceAtLeast(minFontSizeSp)
}

@Composable
private fun collectText(gained: Int?, total: Int?): String = when {
    gained != null && total != null -> stringResource(Res.string.player_collect_ratio, gained, total)
    gained != null -> gained.toString()
    else -> "—"
}

// ---------------- 展示角色（2026-12-18 晚：只展示 A 源 roles，带熟练度） ----------------
//
// 用户口径修正：B 源 covers 里的手牌没有熟练度，不再追加进展示角色列表；
// covers 仅作为同名角色卡面的高清新图来源（匹配不到时退回卡牌广场目录的角色 icon）。

@Composable
fun PlayerShowcaseCard(
    profile: PlayerProfile,
    catalog: CardCatalog,
    onRoleClick: (String?) -> Unit,
) {
    val roles = profile.roles
    // 隐私（A 屏蔽）/ 无数据 / 不可达 ⇒ 整卡隐藏；加载中才出骨架
    if (roles !is Block.Loading && roles !is Block.Data) return
    val roleList = roles.dataOrNull.orEmpty()
    val coverList = profile.covers.dataOrNull.orEmpty()
    val cards = remember(roleList, coverList, catalog) {
        mergeShowcaseCards(roleList, coverList, catalog)
    }
    if (roles is Block.Data && cards.isEmpty()) return
    PlayerSectionCard(
        title = stringResource(Res.string.detail_roles_section),
        count = cards.size,
    ) {
        if (cards.isNotEmpty()) {
            ShowcaseGrid(cards, onRoleClick)
        } else {
            ShowcaseGridSkeleton()
        }
    }
}

@Composable
private fun ShowcaseGrid(cards: List<ShowcaseCard>, onRoleClick: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(3).forEach { rowCards ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                rowCards.forEach { card -> ShowcaseTile(card, onRoleClick, Modifier.weight(1f)) }
                // 不足 3 个时补空位，避免最后一行被拉宽
                repeat(3 - rowCards.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShowcaseTile(
    card: ShowcaseCard,
    onRoleClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Surface 的 onClick 重载自带水波纹与点击语义（未解析出牌名的封面不可点）
    Surface(
        onClick = { onRoleClick(card.name) },
        enabled = !card.name.isNullOrBlank(),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(6.dp)) {
            AppImage(
                model = card.faceUrl,
                contentDescription = card.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CARD_FACE_ASPECT)
                    .clip(RoundedCornerShape(8.dp)),
                // 竖版卡面槽位等比完整放入，不再 Crop 裁边（报告 §5.1 #5）
                contentScale = ContentScale.Fit,
            )
            Text(
                text = card.name ?: stringResource(Res.string.common_unknown),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            )
            if (card.proficiency != null) {
                Text(
                    text = stringResource(Res.string.detail_proficiency, card.proficiency),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp, bottom = 2.dp),
                )
            }
        }
    }
}

// ---------------- 胜冠之试 ----------------

@Composable
fun PlayerChallengeCard(block: Block<PlayerChallenge>, onHonorClick: (String?) -> Unit) {
    if (block is Block.Loading) {
        PlayerSectionSkeleton(title = stringResource(Res.string.my_challenge_entry), rows = 2)
        return
    }
    // Hidden（B 10102）、Absent（无 challenge_basic）、Unavailable 都不渲染：无数据的卡片直接隐藏
    val challenge = block.dataOrNull ?: return
    // 本旬没有战绩且没有荣誉角色 ⇒ 整卡隐藏（不再画「该旬暂无战绩」空态）
    if (!challenge.hasData && challenge.honors.isEmpty()) return
    PlayerSectionCard(
        title = stringResource(Res.string.my_challenge_entry),
        count = challenge.honors.size,
        subtitle = challenge.scheduleName,
    ) {
        if (challenge.hasData) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = (challenge.winCnt ?: 0).toString(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(Res.string.my_challenge_win_unit),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if ((challenge.winCnt ?: 0) > 0 && !challenge.medalUrl.isNullOrBlank()) {
                    AppImage(
                        model = challenge.medalUrl,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
        }

        if (challenge.honors.isNotEmpty()) {
            if (challenge.hasData) Spacer(Modifier.height(12.dp))
            SubHeader(
                title = stringResource(Res.string.my_challenge_honor_title),
                count = challenge.honors.size,
            )
            HonorGrid(challenge.honors, onHonorClick)
        }
    }
}

@Composable
private fun HonorGrid(honors: List<GcgHonorCharacter>, onHonorClick: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        honors.chunked(3).forEach { rowHonors ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowHonors.forEach { honor ->
                    HonorCell(honor, onHonorClick, Modifier.weight(1f))
                }
                // 不足 3 个时补空位，避免最后一行被拉宽
                repeat(3 - rowHonors.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HonorCell(
    honor: GcgHonorCharacter,
    onHonorClick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !honor.name.isNullOrBlank()) { onHonorClick(honor.name) },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(CARD_FACE_ASPECT)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            AppImage(
                model = honor.cardFace ?: honor.cardIcon,
                contentDescription = honor.name,
                modifier = Modifier.fillMaxWidth().aspectRatio(CARD_FACE_ASPECT),
                // 竖版卡面槽位等比完整放入，不再 Crop 裁边（报告 §5.1 #5）
                contentScale = ContentScale.Fit,
            )
            val count = honor.hornorCnt ?: 0
            if (count > 0) {
                Text(
                    text = "✦ $count",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Text(
            text = honor.name ?: stringResource(Res.string.common_unknown),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

// ---------------- 最近对局 ----------------
//
// 2026-12-18 晚用户整改：列表布局对齐「我的收藏对局」（MyFavoritesPage.MatchRow）的三段式：
// 两侧等宽定柱（=两侧阵容簇宽度取大者）+ 簇上昵称下、按侧贴边；中间列胜负/模式/时间三行居中。
// 每场一张 Card（12dp 圆角、12dp 内边距；32dp 头像、8dp 叠压），与收藏对局同尺寸口径。

@Composable
fun PlayerReplaysCard(block: Block<List<GcgMatch>>) {
    if (block is Block.Loading) {
        PlayerSectionSkeleton(title = stringResource(Res.string.home_recent_games), rows = 2)
        return
    }
    if (block is Block.Hidden) {
        PlayerSectionCard(title = stringResource(Res.string.home_recent_games)) { PrivateRow() }
        return
    }
    val replays = block.dataOrNull
    // 无数据 / 不可达 ⇒ 整卡隐藏（不画「最近没有对局记录」空态）
    if (replays.isNullOrEmpty()) return
    PlayerSectionCard(
        title = stringResource(Res.string.home_recent_games),
        count = replays.size,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            replays.forEach { match -> ReplayRow(match) }
        }
    }
}

/** 与我的收藏对局同一算式：n 张 ⇒ 32 + (n-1)×24（1..4 = 32/56/80/104dp） */
private fun replayClusterWidth(avatarCount: Int): Int {
    val n = avatarCount.coerceIn(0, REPLAY_MAX_AVATARS)
    if (n <= 0) return 0
    return REPLAY_AVATAR_SIZE_DP + (n - 1) * (REPLAY_AVATAR_SIZE_DP - REPLAY_AVATAR_OVERLAP_DP)
}

@Composable
private fun ReplayRow(match: GcgMatch) {
    val semantic = LocalSemanticColors.current
    val isWin = match.isWin == true
    // 中轴恒定：两侧列同宽 = 两侧簇宽取大者（至少一枚头像宽托底，昵称有落点）
    val sideWidthDp = max(
        replayClusterWidth(match.self?.linups.orEmpty().size),
        replayClusterWidth(match.opposite?.linups.orEmpty().size),
    ).coerceAtLeast(REPLAY_AVATAR_SIZE_DP)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(REPLAY_CARD_PADDING_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(REPLAY_ROW_GAP_DP.dp),
        ) {
            // 己方侧：簇在上、昵称在簇下，贴列左缘
            Column(
                modifier = Modifier.width(sideWidthDp.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ReplayLineup(match.self?.linups)
                Text(
                    text = match.self?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(Res.string.state_empty_response),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 中间列：胜负 / 模式 / 时间三行居中（行内唯一 weight 承载者）
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(if (isWin) Res.string.home_result_win else Res.string.home_result_lose),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    // 语义色只作前景，不铺底色
                    color = if (isWin) semantic.win else semantic.lose,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = match.matchType.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatGcgDateTime(match.matchTime).orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 对手侧：同规格定宽列，镜像贴右缘
            Column(
                modifier = Modifier.width(sideWidthDp.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ReplayLineup(match.opposite?.linups)
                Text(
                    text = match.opposite?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(Res.string.state_empty_response),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 1~4 人头像簇：32dp、叠压 8dp，统一从左往右叠（offset + zIndex 反层，左侧压右侧）。 */
@Composable
private fun ReplayLineup(urls: List<String>?) {
    val list = urls.orEmpty().take(REPLAY_MAX_AVATARS)
    if (list.isEmpty()) return
    val step = REPLAY_AVATAR_SIZE_DP - REPLAY_AVATAR_OVERLAP_DP
    Box(
        modifier = Modifier.size(
            width = replayClusterWidth(list.size).dp,
            height = REPLAY_AVATAR_SIZE_DP.dp,
        ),
        contentAlignment = Alignment.CenterStart,
    ) {
        list.forEachIndexed { index, url ->
            Avatar(
                url = url,
                size = REPLAY_AVATAR_SIZE_DP.dp,
                contentDescription = null,
                modifier = Modifier
                    .offset(x = (step * index).dp)
                    .zIndex(-index.toFloat())
                    .border(1.dp, Color.White, CircleShape),
            )
        }
    }
}

// ---------------- 参赛经历 ----------------

@Composable
fun PlayerEntriesCard(block: Block<List<EntryExperience>>) {
    if (block is Block.Loading) {
        PlayerSectionSkeleton(title = stringResource(Res.string.detail_history_section), rows = 2)
        return
    }
    val entries = block.dataOrNull
    // 无参赛经历 / 不可达 ⇒ 整卡隐藏（不画「无参赛经历」空态）
    if (entries.isNullOrEmpty()) return
    val semantic = LocalSemanticColors.current
    PlayerSectionCard(
        title = stringResource(Res.string.detail_history_section),
        count = entries.size,
    ) {
        entries.forEachIndexed { index, entry -> EntryRow(index, entry, semantic) }
    }
}

@Composable
private fun EntryRow(index: Int, entry: EntryExperience, semantic: SemanticColors) {
    // 两行式（V25）：赛事名独占整行（可折 3 行），结果与积分退居次行
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // 小字号顶对齐会显得偏高，补 2dp 让首行视觉基线大致齐平
                modifier = Modifier.width(20.dp).padding(top = 2.dp),
            )
            Text(
                text = entry.competitionName ?: stringResource(Res.string.common_unknown),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.padding(start = 20.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.competitionResult ?: stringResource(Res.string.common_unknown),
                style = MaterialTheme.typography.labelLarge,
                color = resultColor(entry.competitionResult, semantic),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(Res.string.detail_points, entry.score ?: 0),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

// ---------------- 共用小件 ----------------

/** 分区内的子标题：小号粗体 + 计数（primary） */
@Composable
private fun SubHeader(title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        if (count > 0) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** 子块被玩家隐藏时的锁定条（B 源仍正常，只锁这一项） */
@Composable
fun PrivateRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(Res.string.player_private_section),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------- 赛事结果判定（纯函数，单测锁定） ----------------

/**
 * 赛事结果 → 胜/负判定。原实现只认中文字符 + equals("win"/"lose")，英文赛事结果
 * （Champion / Lost / 1st …）判不出色。子串匹配、大小写不敏感；判不出返回 null（不猜色）。
 */
internal enum class ContestOutcome { Win, Lose }

internal fun contestOutcome(result: String?): ContestOutcome? {
    if (result == null) return null
    val r = result.lowercase()
    return when {
        listOf("胜", "冠", "第一", "win", "champion", "1st").any { r.contains(it) } -> ContestOutcome.Win
        listOf("负", "败", "最后", "lose", "lost", "last").any { r.contains(it) } -> ContestOutcome.Lose
        else -> null
    }
}

/** 胜负语义着色：判定走 [contestOutcome]（红绿成败约定，不参与动态取色） */
private fun resultColor(result: String?, semantic: SemanticColors): Color = when (contestOutcome(result)) {
    ContestOutcome.Win -> semantic.win
    ContestOutcome.Lose -> semantic.lose
    null -> Color.Unspecified
}