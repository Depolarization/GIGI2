// 详情页基础信息卡（v69）：卡名 → 徽章 FlowRow → 属性 chips FlowRow。
// 不再放 88×151 缩略图：卡图统一由每页顶部的 CardFaceHeader 承担，避免同页两张卡图。
// 支持 info == null（5 张角色有自巧技能、但官方没有第二套基础信息）：
// 此时显示 fallbackName + extraChips（从标准继承的身份 chips）+ emptyHint。
//
// 字段全部来自 entry_page 基础信息 attr，缺字段整行隐藏。
// 2026-11-18 用户拍板：不再展示「获取方式」（获取途径是运营信息，图鉴页不承载）。
// 冒号修复（报告 §8.2）：attr 的 key / value 冒号位置官方不统一，所有上屏文本先过 normalizeAttrValue。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.cover_badge_atk
import com.gigi.tcg.shared.generated.cover_badge_cost
import com.gigi.tcg.shared.generated.cover_badge_energy
import com.gigi.tcg.shared.generated.cover_badge_life
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gigi.tcg.data.model.CardAttr
import com.gigi.tcg.data.model.CardBasicInfo
import com.gigi.tcg.domain.CardDetailParser

/** 静态标签统一 24dp 高（报告 §5.1：非交互标签不用 M3 Chip） */
private val PILL_HEIGHT = 24.dp

/** 徽章数据：生命 / 攻击力 / 充能 / 花费 / 类型 */
private sealed interface BadgeData {
    data class Life(val amount: Int) : BadgeData
    data class Attack(val amount: Int) : BadgeData
    data class Energy(val amount: Int) : BadgeData
    data class Cost(val text: String) : BadgeData
    data class Plain(val text: String) : BadgeData
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardBasicInfoHeader(
    info: CardBasicInfo?,
    isAction: Boolean,
    modifier: Modifier = Modifier,
    fallbackName: String? = null,
    extraChips: List<String> = emptyList(),
    emptyHint: String? = null,
) {
    val attrs = info?.attr.orEmpty()
    val name = info?.name?.takeIf { it.isNotBlank() }
        ?: fallbackName?.takeIf { it.isNotBlank() }
    val chips = (chipTexts(attrs) + extraChips).distinct()
    val badges = info?.let { badgeData(it, attrs, isAction) }.orEmpty()

    if (name == null && badges.isEmpty() && chips.isEmpty() && emptyHint == null) return

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (name != null) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badges.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    badges.forEach { InfoBadge(it) }
                }
            }
            if (chips.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    chips.forEach { AttrChip(it) }
                }
            }
            if (emptyHint != null) {
                Text(
                    text = emptyHint,
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 生命 → 攻击力 → 充能（角色）/ 类型、花费（行动牌）；攻击力只来自自巧第二套基础信息 */
private fun badgeData(
    info: CardBasicInfo,
    attrs: List<CardAttr>,
    isAction: Boolean,
): List<BadgeData> = if (isAction) {
    buildList {
        attrValues(attrs, "类型").firstOrNull()?.let { add(BadgeData.Plain(it)) }
        val cost = attrValues(attrs, "花费").firstOrNull()
            ?: info.life?.takeIf { it > 0 }?.toString()
        if (!cost.isNullOrBlank()) add(BadgeData.Cost(cost))
    }
} else {
    buildList {
        info.life?.takeIf { it > 0 }?.let { add(BadgeData.Life(it)) }
        attrValues(attrs, "攻击").firstOrNull()
            ?.toIntOrNull()
            ?.takeIf { it > 0 }
            ?.let { add(BadgeData.Attack(it)) }
        info.energy?.takeIf { it > 0 }?.let { add(BadgeData.Energy(it)) }
    }
}

@Composable
private fun InfoBadge(data: BadgeData) {
    val text = when (data) {
        is BadgeData.Life -> stringResource(Res.string.cover_badge_life, data.amount)
        is BadgeData.Attack -> stringResource(Res.string.cover_badge_atk, data.amount)
        is BadgeData.Energy -> stringResource(Res.string.cover_badge_energy, data.amount)
        is BadgeData.Cost -> stringResource(Res.string.cover_badge_cost, data.text)
        is BadgeData.Plain -> data.text
    }
    Surface(
        modifier = Modifier.heightIn(min = PILL_HEIGHT),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AttrChip(text: String) {
    Surface(
        modifier = Modifier.heightIn(min = PILL_HEIGHT),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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

/** 元素 / 武器 / 阵营（角色身份），用于自巧第二套基础信息继承；不含标签 / 花费 / 攻击 */
internal fun identityChips(attrs: List<CardAttr>): List<String> {
    val identityKeys = setOf("元素", "武器", "阵营")
    return attrs.flatMap { attr ->
        val key = CardDetailParser.normalizeKey(attr.key)
        if (key !in identityKeys) return@flatMap emptyList()
        attr.value.orEmpty().mapNotNull { value ->
            CardDetailParser.normalizeAttrValue(value).takeIf { it.isNotEmpty() }
        }
    }.distinct()
}

/** 元素 / 武器 / 阵营（角色）/ 标签（行动牌）；跳过已做成徽章的键 */
private fun chipTexts(attrs: List<CardAttr>): List<String> {
    // 获取途径一律不上屏（用户 2026-11-18 拍板）：官方文档里 key 有「获取方式 / 获取 / 获得方式」等多种写法
    val skip = setOf(
        "获取方式", "获取", "获得方式", "获得", "获取途径", "获得途径",
        "类型", "花费", "充能", "攻击",
    )
    return attrs.flatMap { attr ->
        val key = CardDetailParser.normalizeKey(attr.key)
        if (key in skip) return@flatMap emptyList()
        attr.value.orEmpty().flatMap { value ->
            val normalized = CardDetailParser.normalizeAttrValue(value)
            if (key == "标签") {
                normalized.split('，', ',', '、')
                    .map { CardDetailParser.normalizeAttrValue(it) }
            } else {
                listOf(normalized)
            }
        }
    }.filter { it.isNotEmpty() }.distinct()
}

private fun attrValues(attrs: List<CardAttr>, key: String): List<String> =
    attrs.firstOrNull { CardDetailParser.normalizeKey(it.key) == key }
        ?.value.orEmpty()
        .map { CardDetailParser.normalizeAttrValue(it) }
        .filter { it.isNotEmpty() }
