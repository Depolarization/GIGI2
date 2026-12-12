// P2-2：卡组导出图的**内容组装（纯函数 + 文案）**，从 app 的 buildDeckImageSpec 下沉而来。
//
// 两端共用：Android 用 [DeckExportTexts.Chinese] 之外的版本（LocaleStrings 取 R.string），
// 桌面直接用 [DeckExportTexts.Chinese]（导出图不进三语，口径与 Android 默认值逐字一致）。
package com.gigi.tcg.ui.export

import com.gigi.tcg.data.model.GcgDeck

/** 卡组图上的 5 条文案（默认值取自 values/strings.xml，逐字一致） */
data class DeckExportTexts(
    val authorPrefix: String,
    val sectionRole: String,
    val sectionAction: String,
    val brand: String,
    val cardSummary: String,
) {
    companion object {
        val Chinese = DeckExportTexts(
            authorPrefix = "分享人：%1\$s",
            sectionRole = "出战阵容",
            sectionAction = "出战牌组",
            brand = "七圣召唤",
            cardSummary = "角色牌 %1\$d · 行动牌 %2\$d",
        )
    }
}

/**
 * 由 [GcgDeck] 组装导出内容。
 *
 * @param deckTitle 调用方在组合期算好的牌组名（`deckDisplayName(deck)`，永不空白）
 * @param footerBrandLine 页脚品牌行（桌面用；Android 传空 = 不画，保持旧版式高度）
 */
fun buildDeckImageSpec(
    deck: GcgDeck,
    deckTitle: String,
    nickname: String?,
    uid: String?,
    dateText: String,
    footerTitleLines: List<String> = emptyList(),
    texts: DeckExportTexts = DeckExportTexts.Chinese,
    footerBrandLine: String = "",
): DeckImageSpec {
    val roleCards = deck.avatarCards.orEmpty().map { DeckCardFace(it.name, it.image) }
    val actionCards = expandActionCardsByCount(deck.actionCards.orEmpty())
    val author = nickname?.takeIf { it.isNotBlank() } ?: uid?.takeIf { it.isNotBlank() }
    val desc = listOf(
        texts.cardSummary.format(roleCards.size, actionCards.size),
        dateText,
    ).filter { it.isNotBlank() }.joinToString(" · ")
    return DeckImageSpec(
        title = deckTitle,
        authorText = author?.let { texts.authorPrefix.format(it) }.orEmpty(),
        pills = roleCards.mapNotNull { it.name?.takeIf(String::isNotBlank) },
        descText = desc,
        roleLabel = texts.sectionRole,
        actionLabel = texts.sectionAction,
        brandText = texts.brand,
        footerTitleLines = footerTitleLines.map { it.trim() }.filter { it.isNotEmpty() }.take(2),
        roleCards = roleCards,
        actionCards = actionCards,
        uid = uid,
        footerBrandLine = footerBrandLine,
    )
}
