// 技能卡 / 行动牌效果卡：
// OutlinedCard（surface + 1dp outlineVariant，12dp 圆角，16dp 内边距）；
// 图标 56dp（点按弹下载图标对话框，右下 20dp 下载角标）；技能名 titleSmall；
// 类型芯片 / 费用徽章 24dp、labelMedium；描述 bodyMedium，元素词着色 + Medium；
// 说明采用官方游戏内的「词条链接」交互：描述中命中词条标题的文本加下划线可点按，
// 弹窗分层展示词条正文与子级说明；不再把每个技能的全部说明块铺在卡片里，避免跨技能大段重复。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.cd_download_skill_icon
import com.gigi.tcg.shared.generated.cover_related_terms
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gigi.tcg.domain.CardEffect
import com.gigi.tcg.domain.CardElement
import com.gigi.tcg.domain.CardSkill
import com.gigi.tcg.domain.RichNote
import com.gigi.tcg.ui.components.AppImage
import com.gigi.tcg.ui.theme.ElementColors

/** 正文里需要着色的元素词：物理伤害 / X元素(伤害) / 「火/水/雷/冰」这类单字列表 */
private val ELEMENT_TERM = Regex("物理伤害|[风水雷冰岩草]元素(?:伤害)?|[风水雷冰岩草](?=/)")

private val SKILL_ICON_SIZE = 56.dp
private val SKILL_ICON_BADGE = 20.dp

/** 角标相对图标外扩的距离；外层可点击 Box 需要把这部分也算进触摸区域 */
private val SKILL_ICON_BADGE_OVERHANG = 4.dp
private val PILL_HEIGHT = 24.dp

@Composable
internal fun CardSkillCard(
    skill: CardSkill,
    element: CardElement,
    onDownloadIcon: (CardSkill) -> Unit,
    onNoteClick: (RichNote) -> Unit,
    modifier: Modifier = Modifier,
) {
    SkillCardShell(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SkillIcon(
                url = skill.iconUrl,
                name = skill.name,
                onClick = { onDownloadIcon(skill) },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (skill.type.isNotBlank() || skill.costs.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (skill.type.isNotBlank()) SkillTypeChip(skill.type)
                        skill.costs.forEach { cost ->
                            CardCostBadge(cost = cost, element = element)
                        }
                    }
                }
            }
        }
        SkillDescriptionBlock(
            description = skill.description,
            notes = skill.notes,
            onNoteClick = onNoteClick,
            firstTopPadding = 12.dp,
        )
    }
}

@Composable
internal fun CardEffectCard(
    effect: CardEffect,
    element: CardElement,
    onNoteClick: (RichNote) -> Unit,
    modifier: Modifier = Modifier,
) {
    SkillCardShell(modifier) {
        // 效果卡没有技能名/图标头，描述就是卡片首行：不能再加 12dp 顶部间距，
        // 否则 16dp 内边距 + 12dp 会在正文前留出一条空行（用户 2026-11-18 反馈）。
        SkillDescriptionBlock(
            description = effect.description,
            notes = effect.notes,
            onNoteClick = onNoteClick,
            firstTopPadding = 0.dp,
        )
    }
}

/** 章节标题：「卡牌技能」/「卡牌效果」，右侧不再有数量文本（报告 §5.4） */
@Composable
internal fun CardSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun SkillCardShell(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

/**
 * 技能图标：56dp 近方形 + 12dp 圆角；有图时整块（含右下 4dp 角标外扩）都可点击，
 * 右下 20dp 圆形下载角标（surface 底 + 1dp outline + 12dp Download）。
 * 无图时不可点击、不显示角标（报告 §7.1：技能无图标不打开对话框）。
 * 🔴 水波纹收口：Modifier 链上 clip 必须先于 clickable，涟漪才被圆角裁住、四角不溢出；
 * 角标自身不挂点击、不加 indication，热区由父 Box 承担。
 */
@Composable
private fun SkillIcon(
    url: String?,
    name: String,
    onClick: () -> Unit,
) {
    val icon = url?.takeIf { it.isNotBlank() }
    val description = stringResource(Res.string.cd_download_skill_icon, name)
    val interactionSource = remember { MutableInteractionSource() }
    val canDownload = icon != null
    Box(
        modifier = Modifier
            .size(SKILL_ICON_SIZE + SKILL_ICON_BADGE_OVERHANG)
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (canDownload) {
                    Modifier
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(),
                            onClick = onClick,
                        )
                        .semantics { contentDescription = description }
                } else {
                    Modifier
                },
            ),
    ) {
        if (icon == null) {
            Box(
                modifier = Modifier
                    .size(SKILL_ICON_SIZE)
                    .align(Alignment.TopStart)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        } else {
            Surface(
                modifier = Modifier
                    .size(SKILL_ICON_SIZE)
                    .align(Alignment.TopStart),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                AppImage(
                    model = icon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(SKILL_ICON_BADGE),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SkillTypeChip(text: String) {
    Surface(
        modifier = Modifier.heightIn(min = PILL_HEIGHT),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SkillDescriptionBlock(
    description: String,
    notes: List<RichNote>,
    onNoteClick: (RichNote) -> Unit,
    firstTopPadding: Dp,
) {
    var hasContent = false
    if (description.isNotBlank()) {
        Text(
            text = descriptionText(description, notes, onNoteClick),
            modifier = Modifier.padding(top = firstTopPadding),
            style = MaterialTheme.typography.bodyMedium.copy(letterSpacing = 0.25.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
        hasContent = true
    }
    // 极少数官方注释标题与正文用词不完全一致：兜底列出可点词条，保证说明不丢失。
    val unmatched = notes.filter { it.title.isNotBlank() && !description.contains(it.title) }
    if (unmatched.isNotEmpty()) {
        FlowRow(
            modifier = Modifier.padding(top = if (hasContent) 8.dp else firstTopPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(Res.string.cover_related_terms),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            unmatched.forEach { note ->
                Text(
                    text = descriptionText(note.title, listOf(note), onNoteClick),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

internal data class GlossaryLink(
    val start: Int,
    val endExclusive: Int,
    val note: RichNote,
)

/** 在正文里找词条标题的命中区间：长标题优先、非重叠，供正文下划线链接使用 */
internal fun glossaryLinks(text: String, notes: List<RichNote>): List<GlossaryLink> {
    if (text.isBlank()) return emptyList()
    val candidates = notes
        .filter { it.title.isNotBlank() }
        .distinctBy { it.title }
        .sortedByDescending { it.title.length }
    if (candidates.isEmpty()) return emptyList()
    val occupied = BooleanArray(text.length)
    val links = mutableListOf<GlossaryLink>()
    for (note in candidates) {
        var from = 0
        while (from < text.length) {
            val start = text.indexOf(note.title, from)
            if (start < 0) break
            val end = start + note.title.length
            if ((start until end).none { occupied[it] }) {
                for (i in start until end) occupied[i] = true
                links += GlossaryLink(start, end, note)
            }
            from = start + 1
        }
    }
    return links.sortedBy { it.start }
}

/** 仅做元素词着色（用于弹窗里的词条正文，不重复挂链接） */
@Composable
internal fun elementHighlightedText(text: String): AnnotatedString {
    val dark = ElementColors.isDark()
    return remember(text, dark) {
        buildAnnotatedString {
            append(text)
            ELEMENT_TERM.findAll(text).forEach { match ->
                val term = match.value
                addStyle(
                    style = SpanStyle(
                        color = ElementColors.color(elementForTerm(term) ?: CardElement.Unknown, dark),
                        fontWeight = FontWeight.Medium,
                    ),
                    start = match.range.first,
                    end = match.range.last + 1,
                )
            }
        }
    }
}

/**
 * 正文：元素词着色 + 词条标题下划线链接。
 * 词条命中区间由 [glossaryLinks] 预先计算，链接与元素着色不重叠；
 * 非元素词条使用 primary + 下划线（颜色之外还有下划线形态，满足 WCAG 链接识别）。
 */
@Composable
private fun descriptionText(
    text: String,
    notes: List<RichNote>,
    onNoteClick: (RichNote) -> Unit,
): AnnotatedString {
    val dark = ElementColors.isDark()
    val primary = MaterialTheme.colorScheme.primary
    val currentOnNoteClick = rememberUpdatedState(onNoteClick)
    val links = remember(text, notes) { glossaryLinks(text, notes) }
    return remember(text, notes, dark, primary) {
        val linkRanges = links.map { it.start until it.endExclusive }
        val elementSpans = ELEMENT_TERM.findAll(text).mapNotNull { match ->
            val range = match.range
            if (linkRanges.any { range.first >= it.first && range.last <= it.last }) {
                null
            } else {
                Triple(range.first, range.last + 1, elementForTerm(match.value) ?: CardElement.Unknown)
            }
        }.toList()
        buildAnnotatedString {
            var index = 0
            var linkIndex = 0
            var elementIndex = 0
            while (index < text.length) {
                val link = links.getOrNull(linkIndex)?.takeIf { it.start == index }
                if (link != null) {
                    val term = text.substring(link.start, link.endExclusive)
                    val termElement = elementForTerm(term)
                    val linkStyle = SpanStyle(
                        color = termElement?.let { ElementColors.color(it, dark) } ?: primary,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    )
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "${link.note.title}@${link.start}",
                            styles = TextLinkStyles(style = linkStyle, pressedStyle = linkStyle),
                            linkInteractionListener = { currentOnNoteClick.value(link.note) },
                        ),
                    ) {
                        append(term)
                    }
                    index = link.endExclusive
                    linkIndex++
                    continue
                }
                val elementSpan = elementSpans.getOrNull(elementIndex)?.takeIf { it.first == index }
                if (elementSpan != null) {
                    withStyle(
                        SpanStyle(
                            color = ElementColors.color(elementSpan.third, dark),
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append(text.substring(index, elementSpan.second))
                    }
                    index = elementSpan.second
                    elementIndex++
                    continue
                }
                val nextLink = links.getOrNull(linkIndex)?.start ?: text.length
                val nextElement = elementSpans.getOrNull(elementIndex)?.first ?: text.length
                val next = minOf(nextLink, nextElement, text.length).let { if (it <= index) index + 1 else it }
                append(text.substring(index, next))
                index = next
            }
        }
    }
}

private fun elementForTerm(term: String): CardElement? {
    if (!ELEMENT_TERM.matches(term)) return null
    return if (term.startsWith("物理")) CardElement.Physical else CardElement.fromName(term)
}
