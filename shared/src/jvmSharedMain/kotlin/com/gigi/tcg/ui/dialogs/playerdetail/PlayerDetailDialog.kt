// 玩家信息弹窗：移植 web/src/components/PlayerDetailDialog.tsx 的内容与布局，适配 M3 居中 Dialog。
// 四入口共用，参数 (uid, onClose)；弹窗开关由调用页持有，本组件不持全局 controller。
// 版式：头部（头像/昵称 + 段位 + UID 三行同左缘）+ 天梯/巅峰积分 + 展示角色 + 参赛经历；
// V41 起头部**纵向分列**：昵称独占 maxLines=3 行，段位另起一行（titleSmall + 档位色），
// UID 第三行；三行同属一个 Column 的同一 start ⇒ 左缘天然对齐，且长昵称再也吃不掉段位。
// UID 不带 "UID:" 前缀（位置即语义）；段位色按档位取 ui/theme/TierColors.kt（不再一律染金），
// 无段位不占位；is_shield / 无 pageInfo 走独立分支；胜负语义色来自 LocalSemanticColors。
// 头像兜底（V26）：列表接口（排行榜 rank_infos / 对局 game_records）必定带回头像，
// 而 other_home_page 在 is_shield 时 page_info.avatar_url 为空 ⇒ 弹窗只剩灰底占位图标。
// 故入口把列表头像随 [PlayerDetailTarget] 带进来，在 UI 层回落，不写进 VM 缓存。
// 底部按钮：关闭（dismiss，左）/ 复制UID（confirm，右）；复制写完剪贴板即收起弹窗。

package com.gigi.tcg.ui.dialogs.playerdetail

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.platform.LocalPlatform

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.action_close
import com.gigi.tcg.shared.generated.action_copy_uid
import com.gigi.tcg.shared.generated.common_unknown
import com.gigi.tcg.shared.generated.detail_history_empty
import com.gigi.tcg.shared.generated.detail_history_section
import com.gigi.tcg.shared.generated.detail_info_title
import com.gigi.tcg.shared.generated.detail_not_found_message
import com.gigi.tcg.shared.generated.detail_not_found_title
import com.gigi.tcg.shared.generated.detail_points
import com.gigi.tcg.shared.generated.detail_proficiency
import com.gigi.tcg.shared.generated.detail_roles_empty
import com.gigi.tcg.shared.generated.detail_roles_section
import com.gigi.tcg.shared.generated.detail_shielded
import com.gigi.tcg.shared.generated.score_ladder
import com.gigi.tcg.shared.generated.score_peak
import com.gigi.tcg.shared.generated.state_detail_loading
import com.gigi.tcg.shared.generated.toast_copied_opponent_uid
import com.gigi.tcg.shared.generated.toast_copied_uid
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.domain.TierStars
import com.gigi.tcg.domain.getTierStars
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.components.ErrorState
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.LoadingView
import com.gigi.tcg.ui.components.tierLabel
import com.gigi.tcg.ui.theme.LocalSemanticColors
import com.gigi.tcg.ui.theme.SemanticColors
import com.gigi.tcg.ui.theme.tierColor

/**
 * 打开玩家详情的请求：目标 uid + 可选的「入口头像」。
 * avatarUrl 由入口列表提供（排行榜 rank_infos / 对局 game_records 都返回头像），
 * 只在 other_home_page 的 pageInfo.avatarUrl 缺失（典型：is_shield 无权访问）时兜底显示。
 * 兜底仅发生在 UI 层：不写进 ViewModel 的进程级缓存，避免污染同一 uid 的后续查询。
 */
data class PlayerDetailTarget(
    val uid: String,
    val avatarUrl: String? = null,
    /**
     * 是否来自「玩家查询」页的手动查询。
     * 2026-12-15：只有手动查询命中才写「最近查询」——从排行榜/对局点进来的详情不该污染历史。
     */
    val fromQuery: Boolean = false,
)

@Composable
fun PlayerDetailDialog(
    container: GigiContainer,
    target: PlayerDetailTarget?,
    onClose: () -> Unit,
    /** 点「展示角色」→ 打开卡牌详情（先收弹窗再导航） */
    onOpenCard: (Long) -> Unit = {},
    /** 详情真的拿到数据时回调一次（查询页据此写「最近查询」，失败/查无此人不写） */
    onContentLoaded: (DetailUiState.Content) -> Unit = {},
) {
    if (target == null) return
    val uid = target.uid

    val viewModel: PlayerDetailViewModel = viewModel(factory = PlayerDetailViewModel.factory(container))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sessionUid by viewModel.sessionUid.collectAsStateWithLifecycle()
    val toast = LocalToast.current
    val platform = LocalPlatform.current
    val semantic = LocalSemanticColors.current

    LaunchedEffect(uid) { viewModel.openPlayerDetail(uid) }

    // 成功回调：按 uid 去重，重试成功也只报一次
    val loaded = (state as? DetailUiState.Content)?.takeIf { it.uid == uid }
    LaunchedEffect(loaded?.uid) {
        loaded?.let(onContentLoaded)
    }

    // 角色名解析出 contentId 后：先收弹窗（它盖在导航之上），再进详情
    val openCardId by viewModel.openCardId.collectAsStateWithLifecycle()
    LaunchedEffect(openCardId) {
        openCardId?.let {
            viewModel.consumeOpenCard()
            onClose()
            onOpenCard(it)
        }
    }

    val content = (state as? DetailUiState.Content)?.takeIf { it.uid == uid }
    val isSelf = sessionUid != null && sessionUid == uid

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.detail_info_title)) },
        text = {
            // 🔴 必须 fillMaxWidth：只挂 verticalScroll 时宽度不受约束，内容列会塌缩到
            // 「最宽子项的内在宽度」（实测真机 ≈ 180dp），于是弹窗右侧空出约 140dp、
            // FlowRow 却按这个窄宽度换行（用户真机反馈"右方第三列还有空间但卡片仍换行"）。
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    content != null -> PlayerDetailBody(
                        content = content,
                        semantic = semantic,
                        fallbackAvatarUrl = target.avatarUrl,
                        onRoleClick = { name -> viewModel.requestOpenCard(name) },
                    )
                    state is DetailUiState.Error -> {
                        val e = state as DetailUiState.Error
                        ErrorState(message = e.message, onRetry = if (e.canRetry) viewModel::retry else null)
                    }
                    else -> LoadingView(label = stringResource(Res.string.state_detail_loading))
                }
            }
        },
        confirmButton = {
            if (content != null) {
                val copiedSelfToast = stringResource(Res.string.toast_copied_uid, content.uid)
                val copiedOpponentToast = stringResource(Res.string.toast_copied_opponent_uid, content.uid)
                TextButton(onClick = {
                    platform.copyToClipboard(content.uid)
                    toast(if (isSelf) copiedSelfToast else copiedOpponentToast)
                    // 🔴 复制后必须收起弹窗：此前只写剪贴板不调 onClose，用户点完「复制UID」
                    // 弹窗仍挡在页面上（真机反馈："点击复制UID后对话框不消失"）。
                    // toast 由全局 LocalToast 承载，弹窗收起后依旧可见，不影响反馈。
                    onClose()
                }) { Text(stringResource(Res.string.action_copy_uid)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) }
        },
    )
}

@Composable
private fun PlayerDetailBody(
    content: DetailUiState.Content,
    semantic: SemanticColors,
    fallbackAvatarUrl: String?,
    onRoleClick: (String?) -> Unit,
) {
    val pageInfo = content.data.pageInfo
    when {
        // T10：接口无该玩家数据 → 说明式版式（区别于加载失败）
        pageInfo == null -> EmptyState(
            icon = Icons.Outlined.Search,
            title = stringResource(Res.string.detail_not_found_title),
            message = stringResource(Res.string.detail_not_found_message, content.uid),
        )
        // 屏蔽分支：仅保留昵称与 UID。此分支 pageInfo.avatarUrl 通常为空
        // （无权访问 ⇒ 拿不到头像），故必须带上入口列表头像兜底，否则只剩灰底占位。
        pageInfo.isShield == true -> Column {
            HeaderRow(
                uid = content.uid,
                nickname = pageInfo.nickname,
                avatarUrl = pageInfo.avatarUrl,
                fallbackAvatarUrl = fallbackAvatarUrl,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.detail_shielded),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> Column {
            HeaderRow(
                uid = content.uid,
                nickname = pageInfo.nickname,
                avatarUrl = pageInfo.avatarUrl,
                // 传 TierStars 而非 tierLabel 的结果：无段位时 tierLabel 会返回本地化的
                //「无段位」文案，按字符串判空判不掉，只能在上游用结构化数据表达「没有段位」
                tier = getTierStars(pageInfo.ladderScore ?: 0).takeIf { it.tier.isNotEmpty() },
                fallbackAvatarUrl = fallbackAvatarUrl,
            )
            Spacer(Modifier.height(8.dp))
            ScoresRow(
                ladder = pageInfo.ladderScore ?: 0,
                peak = pageInfo.peakScore ?: 0,
                semantic = semantic,
            )
            RolesSection(pageInfo.roles.orEmpty(), onRoleClick)
            EntriesSection(pageInfo.entryExperience.orEmpty(), semantic)
        }
    }
}

/**
 * 详情头像取值：pageInfo 的 avatarUrl 优先，空白/缺失时回落到入口列表头像。
 * 两者都为空才返回 null（交给 Avatar 画灰底 Person 占位）——即"确实没有任何头像可用"。
 * 非 private：兜底优先级是本弹窗的对外契约，由 PlayerDetailAvatarTest 锁定。
 */
fun resolveAvatarUrl(avatarUrl: String?, fallback: String?): String? =
    avatarUrl?.takeIf { it.isNotBlank() } ?: fallback?.takeIf { it.isNotBlank() }

@Composable
private fun HeaderRow(
    uid: String,
    nickname: String?,
    avatarUrl: String?,
    tier: TierStars? = null,
    fallbackAvatarUrl: String? = null,
) {
    // V41（用户 2026-10-02 反馈「玩家名字太长时显示不全段位」）：昵称与段位改为**纵向分列**，
    // 昵称独占 maxLines = 3 行。
    // 起因：V37-3 把两者合并成单个 Text（段位走行内 SpanStyle 染色），maxLines = 1 ⇒ 整行共用
    // 一个省略号，昵称一长段位就被截进「…」里。当时源码注释写的"实测未触发"是错的，
    // 玩家侧一上报就复现。分列后段位独占一行，**结构上**不可能再被昵称挤掉。
    // 附带收益：
    //   ① 段位回到 titleSmall（V37-3 把它抬到 16sp 与昵称同字号，本就是"看着不齐"的一个来源）；
    //   ② 不再需要 buildAnnotatedString + SpanStyle —— 它的 lambda 不是组合上下文，
    //      强制把 tierLabel/tierColor 提前取成成品值再进 lambda，是本文件最容易写错的一处；
    //   ③ V37-3 要修的"段位与 UID 左缘不齐"依然结构性成立：三段 Text 同属一个 Column 的同一 start。
    val nicknameText = nickname ?: stringResource(Res.string.common_unknown)
    val tierText = tier?.let { tierLabel(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(
            url = resolveAvatarUrl(avatarUrl, fallbackAvatarUrl),
            size = 64.dp,
            contentDescription = nickname,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = nicknameText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                // 3 行是按实测宽度定的：弹窗文本列 ≈ 230dp，16sp 下中文约 14 字/行
                // ⇒ 2 行 28 字已覆盖绝大多数昵称，3 行 42 字给双宽标点/表情留足余量，再多没有收益。
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            // tier == null（天梯分不足 1 分）时整段不渲染：不留占位、不留空行。
            // 判空只能用结构化的 tier == null，不能用「tierLabel 结果为空串」——无段位会被本地化成
            // 「无段位」字样，按字符串判不掉。
            if (tierText != null) {
                Text(
                    text = tierText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    // 段位名未命中色表时 tierColor 回落到 onSurfaceVariant：文字照旧显示，只是不着色
                    // （与 V37-3 之前的老结构同一口径）。语义色只作前景，不作背景块。
                    color = tierColor(tierText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(4.dp))
            // 不加 "UID:" 前缀：与主页 ProfileCard 同一套设计语言——昵称在上、数字在下，
            // 位置本身即语义，前缀只会与昵称争宽度。左缘与上面两行同轴（同一个 Column 的同一个 start）。
            Text(
                text = uid,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScoresRow(ladder: Int, peak: Int, semantic: SemanticColors) {
    Row(Modifier.fillMaxWidth()) {
        ScoreItem(label = stringResource(Res.string.score_ladder), value = ladder, color = semantic.win, modifier = Modifier.weight(1f))
        ScoreItem(label = stringResource(Res.string.score_peak), value = peak, color = semantic.gold, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ScoreItem(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    // V36 任务 H：补齐表头↔数值 4dp 间距，与 HomeRoute.ScoreItem（SCORE_LABEL_VALUE_GAP_DP）同口径
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RolesSection(
    roles: List<com.gigi.tcg.data.model.RoleInfo>,
    onRoleClick: (String?) -> Unit,
) {
    SectionTitle(stringResource(Res.string.detail_roles_section), roles.size)
    if (roles.isEmpty()) {
        Text(stringResource(Res.string.detail_roles_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        roles.forEach { role ->
            // Surface 的 onClick 重载自带水波纹与点击语义（角色名可能为空 ⇒ 空名不挂点击）
            Surface(
                onClick = { onRoleClick(role.name) },
                enabled = !role.name.isNullOrBlank(),
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 1.dp,
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(
                        text = role.name ?: stringResource(Res.string.common_unknown),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(Res.string.detail_proficiency, role.proficiency ?: 0),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntriesSection(entries: List<com.gigi.tcg.data.model.EntryExperience>, semantic: SemanticColors) {
    SectionTitle(stringResource(Res.string.detail_history_section), entries.size)
    if (entries.isEmpty()) {
        Text(stringResource(Res.string.detail_history_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    // V25（用户 2026-09-27 反馈）：原先三列挤一行，名称列只够四五个字，maxLines=1
    // 一省略就被砍到「只剩五六个字」，而赛事名普遍十几二十个字符。
    // 现拆成两行：名称独占整行宽度（可折到 3 行），结果与积分退居次行，
    // 名称终于能读全，同时主次信息层次更清楚。
    entries.forEachIndexed { index, entry ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // 小字号顶对齐会比 bodyMedium 显得偏高，补 2dp 让首行视觉基线大致齐平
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
}

@Composable
private fun SectionTitle(title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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

/**
 * 赛事结果 → 胜/负判定（V36 任务 I：从 resultColor 抽出的纯函数，可 JVM 单测）。
 * 原实现只认中文字符 + equals("win"/"lose")，英文赛事结果（Champion / Lost / 1st …）
 * 判不出色。子串匹配、大小写不敏感；判不出返回 null（不染色，不是猜色）。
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
