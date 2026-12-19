// 玩家查询页（2026-12-15）：从「我的 → 更多功能」进入的独立页。
//
// 结构（用户拍板）：
//   Column
//   ├─ 查询头（固定，不参与滚动）：输入框 + 校验文案 + 「最近查询」小标题
//   └─ LazyColumn（weight 1f）：最近查询列表，最多 10 条，混排
//
// 为什么不能照搬图鉴的搜索框：图鉴是「边输入边过滤本地列表」，本页是
// **显式提交的远端查询** —— 所以尾部必须是一个真正可点/可禁用的查询按钮（不是清空装饰），
// 且要有 loading/disabled 语义；样式沿用图鉴的 48dp 胶囊 + surfaceContainerHigh 底。
//
// 提交路径：Enter（桌面硬件键经 desktopKeyHandling）或点右下查询按钮 → push 玩家信息页
// （2026-12-18 起不再弹对话框）。记录不在这里写：只有页面解析出身份（昵称非空）才回调宿主落库，
// 避免查无此人/网络失败留下空壳条目。
//
// 2026-12-16 三轮：列表卡改成**首页「对手材料」卡的同版式**（头像 + 昵称/UID/时间 + 天梯/巅峰），
// 只去掉胜负列（查询没有胜负）；第三行语义从「对局时间」换成「查询时间」。
// 同时**取消一切删除操作**（长按删除、桌面 hover 删除按钮都没有）。

package com.gigi.tcg.ui.screens.playerquery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.domain.TierStars
import com.gigi.tcg.domain.formatRecordTime
import com.gigi.tcg.domain.formatTier
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.common_unknown
import com.gigi.tcg.shared.generated.deckbuilder_search_clear
import com.gigi.tcg.shared.generated.error_uid_invalid
import com.gigi.tcg.shared.generated.home_ladder_prefix
import com.gigi.tcg.shared.generated.home_peak_placeholder
import com.gigi.tcg.shared.generated.home_peak_prefix
import com.gigi.tcg.shared.generated.query_action_search
import com.gigi.tcg.shared.generated.query_recent_empty
import com.gigi.tcg.shared.generated.query_recent_title
import com.gigi.tcg.shared.generated.query_uid_hint
import com.gigi.tcg.ui.components.Avatar
import com.gigi.tcg.ui.components.DesktopContentFrame
import com.gigi.tcg.ui.components.desktopKeyHandling
import com.gigi.tcg.ui.theme.tierColor
import org.jetbrains.compose.resources.stringResource

/** 桌面侧内容框宽：与「我的」页同一档设置型宽度，双列表行不会拉成一条线 */
private val QUERY_CONTENT_MAX_WIDTH = 680.dp

// 以下两个值照抄 HomeRoute 的 RECORD_CARD_PADDING_DP / RECORD_AVATAR_SIZE_DP（那边是 private），
// 目的是让「最近查询卡」与「对手材料卡」在两端看起来是同一个组件。改一处必须同步改另一处。
private const val RECENT_CARD_PADDING_DP = 12
private const val RECENT_AVATAR_SIZE_DP = 44

/** 卡片间距：首页记录列表用 8dp 间隔，这里保持一致（原来是 2dp 的紧凑行距，换成卡片后太挤） */
private const val RECENT_CARD_GAP_DP = 8

@Composable
fun PlayerQueryRoute(
    container: GigiContainer,
    history: PlayerQueryHistory,
    onQueryPlayer: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val records by history.items.collectAsStateWithLifecycle()
    // 🔴 页面化（2026-12-18）：push 玩家信息页会把本页移出组合，remember 会丢输入框与错误提示。
    // 只有 rememberSaveable 能保证「查询 → 返回」后原样还原（Dialog 时代本页一直在组合中，无此问题）。
    var uid by rememberSaveable { mutableStateOf("") }
    // 只在「点过提交但格式不对」时提示，不在输入过程中一直骂人
    var showFormatError by rememberSaveable { mutableStateOf(false) }
    val valid = uid.length == PlayerQueryHistory.UID_LENGTH

    val submit: () -> Unit = {
        if (valid) {
            showFormatError = false
            onQueryPlayer(uid)
        } else {
            showFormatError = true
        }
    }

    DesktopContentFrame(modifier = modifier, maxWidth = QUERY_CONTENT_MAX_WIDTH) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
                UidQueryField(
                    value = uid,
                    onValueChange = { raw ->
                        // 只收数字并夹到 9 位：UID 是纯数字，粘贴带空格/前缀也不用用户手动清理
                        uid = raw.filter { it.isDigit() }.take(PlayerQueryHistory.UID_LENGTH)
                        if (showFormatError && uid.length == PlayerQueryHistory.UID_LENGTH) {
                            showFormatError = false
                        }
                    },
                    enabled = true,
                    onSubmit = submit,
                )
                if (showFormatError) {
                    Text(
                        text = stringResource(Res.string.error_uid_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 14.dp, top = 6.dp),
                    )
                }
                Text(
                    text = stringResource(Res.string.query_recent_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    // 2026-12-16 七轮：小标题、最近查询卡片与输入框左缘统一到 16dp（原 20dp / 8dp 三档不齐）
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (records.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(Res.string.query_recent_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(RECENT_CARD_GAP_DP.dp),
                ) {
                    items(records, key = { it.uid }) { record ->
                        RecentPlayerCard(
                            record = record,
                            // 点历史 = 回填输入框 + 重新查询；已有记录原位保留，不置顶重排（2026-12-19 整改）
                            onOpen = {
                                uid = record.uid
                                onQueryPlayer(record.uid)
                            },
                            // 稳定 key + animateItem：仅新 UID 插入有位移动画
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * UID 输入框：48dp 胶囊、surfaceContainerHigh 底，与图鉴/组牌器的 CompactSearchField 同视觉，
 * 但尾部是**真按钮**：合法才亮（primary），不合法灰掉 —— 这是「显式提交」与「即时过滤」的分界。
 */
@Composable
private fun UidQueryField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    onSubmit: () -> Unit,
) {
    val valid = value.length == PlayerQueryHistory.UID_LENGTH
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.PersonSearch,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            // 桌面硬件 Enter 提交 / Esc 清空；手机上原样返回，交给 keyboardActions
            modifier = Modifier
                .weight(1f)
                .desktopKeyHandling(onSubmit = onSubmit, onClear = { onValueChange("") }),
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Search,
            ),
            // 两种 action 都绑：不同输入法上报的 action 不一致（数字键盘常见 Done）
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }, onDone = { onSubmit() }),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.query_uid_hint),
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
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.width(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(Res.string.deckbuilder_search_clear),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onSubmit, enabled = valid) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(Res.string.query_action_search),
                tint = if (valid) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
            )
        }
    }
}

/**
 * 一条最近查询卡：**逐项复刻首页「对手材料」卡（HomeRoute.RecordItem）**，只做两处语义替换：
 *   1. 去掉胜负列（查询没有胜负可言）；
 *   2. 第三行是「查询时间」，不是「对局时间」。
 *
 * 版式与尺寸直接照抄首页常量：头像 44dp、卡片内边距 12dp、左右列垂直居中、右侧天梯/巅峰
 * 两行用 `width(IntrinsicSize.Max)` 共用列宽后居中（首页 V37-3 的口径，短行不会单边飘）。
 * 首页那份常量是 `private`，这里按值复刻并写明出处 —— 真要改版式应两端一起改。
 *
 * 与首页唯一的取值差异：查询结果没有"分数变化"，所以天梯/巅峰只显示绝对值，不拼 (±N)。
 * 段位是查询当时的快照（入库时刻已固定），非空时显示在**右列「天梯」上方**（2026-12-16 图3 拍板：
 * 与天梯/巅峰同为 bodySmall 一档、颜色仍走 tierColor，三行按 `IntrinsicSize.Max` 共用列宽居中）。
 *
 * 本卡**没有长按/右键/删除**：记录是只增不减的账本（用户 2026-12-16 拍板）。
 */
@Composable
private fun RecentPlayerCard(
    record: RecentPlayer,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ladderPrefix = stringResource(Res.string.home_ladder_prefix)
    val peakPrefix = stringResource(Res.string.home_peak_prefix)
    val peakPlaceholder = stringResource(Res.string.home_peak_placeholder)
    val tierText = formatTier(TierStars(record.tier, record.tierStars)).takeIf { record.tier.isNotBlank() }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RECENT_CARD_PADDING_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(
                url = record.avatarUrl,
                size = RECENT_AVATAR_SIZE_DP.dp,
                contentDescription = record.nickname,
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = RECENT_CARD_PADDING_DP.dp),
            ) {
                Text(
                    text = record.nickname.ifBlank { stringResource(Res.string.common_unknown) },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // UID 单独一行：段位不再挤在这里（2026-12-16 图3 要求段位改到右列天梯上方）
                Text(
                    text = record.uid,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    // queriedAt 是毫秒，formatRecordTime 吃秒
                    text = formatRecordTime(record.queriedAt / 1000),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(
                // 三行共用列宽并居中（与首页同一写法）：短行在列宽内居中，各行左右缘一致
                modifier = Modifier.width(IntrinsicSize.Max),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 段位在「天梯」上方（2026-12-16 图3）：字号与天梯/巅峰同档 bodySmall，颜色仍走 tierColor
                if (tierText != null) {
                    Text(
                        text = tierText,
                        style = MaterialTheme.typography.bodySmall,
                        color = tierColor(tierText),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                // 天梯分与巅峰分同一门控：快照缺分（默认 0）视为无有效快照，不显示天梯行；
                // 避免受限玩家凭空透出一个「天梯 0」（巅峰行沿用既有 0 ⇒ 占位符惯例）。
                if (record.ladderScore != 0) {
                    Text(
                        text = "$ladderPrefix ${record.ladderScore}",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                Text(
                    text = if (record.peakScore == 0) {
                        peakPlaceholder
                    } else {
                        "$peakPrefix ${record.peakScore}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}