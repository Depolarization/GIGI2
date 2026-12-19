// P2-2：卡组导出图的**内容组装（纯函数 + 文案）**，从 app 的 buildDeckImageSpec 下沉而来。
//
// 两端共用：Android 用 [DeckExportTexts.Chinese] 之外的版本（LocaleStrings 取 R.string），
// 桌面直接用 [DeckExportTexts.Chinese]（导出图不进三语，口径与 Android 默认值逐字一致）。
package com.gigi.tcg.ui.export

import com.gigi.tcg.data.model.GcgDeck

/**
 * 导出会话在 prepare() 读一次两项导出样式，分别盖到行动牌槽位与角色牌槽位（互不串用）。
 */
fun DeckImageSpec.withFrameStyles(
    actionStyle: DeckFrameStyle,
    characterStyle: DeckFrameStyle,
): DeckImageSpec = copy(
    actionCards = actionCards.map { it.copy(frameStyle = actionStyle) },
    roleCards = roleCards.map { it.copy(frameStyle = characterStyle) },
)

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
 */
fun buildDeckImageSpec(
    deck: GcgDeck,
    deckTitle: String,
    nickname: String?,
    uid: String?,
    dateText: String,
    footerTitleLines: List<String> = emptyList(),
    texts: DeckExportTexts = DeckExportTexts.Chinese,
): DeckImageSpec {
    // 严格按报告 3.4：
    // - 角色牌前 3 个位置原样保留，ID 无效（非真值或位数 < 4）的留在原位作为占位；
    // - 行动牌只收有效项（ID 位数 >= 6），按卡牌数值 ID 升序排在前；无效项统一变成占位排在末尾；
    // - 总槽位固定 3 + 30，不足 30 的行动牌用占位补齐。
    val placeholder = DeckCardFace(name = null, imageUrl = null, cardId = null)
    val rawRoles = deck.avatarCards.orEmpty().take(DECK_ROLE_CARD_COUNT)
    val roleCards = List(DECK_ROLE_CARD_COUNT) { index ->
        val face = rawRoles.getOrNull(index)
            ?.let { DeckCardFace(it.name, it.image, it.id?.toLong()) }
        if (face != null && isValidRoleCardId(face.cardId)) face else placeholder
    }
    val expandedActions = expandActionCardsByCount(deck.actionCards.orEmpty())
    val validActions = expandedActions
        .filter { isValidActionCardId(it.cardId) }
        .sortedBy { it.cardId ?: Long.MAX_VALUE }
        .take(DECK_ACTION_FULL_DECK_COUNT)
    val actionCards = validActions + List(DECK_ACTION_FULL_DECK_COUNT - validActions.size) { placeholder }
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
    )
}
