// 图码互转（卡组分享图 ↔ 分享码）的领域模型与纯逻辑。
//
// 分享码相关的通用辅助（normalizeShareCode / toImportOutcome / draftToGcgDeck / deckTitleFor /
// canProduceDeck）原先住在组牌器 DeckBuilderModel.kt，这里统一收口后组牌器改为 import 本包；
// 语义与逐字实现保持不变（见 DeckBuilderModelTest 的既有断言）。
//
// 本文件不碰 Compose 与 android.*，纯函数在 JVM 单测里直接调。

package com.gigi.tcg.domain.deck.convert

import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.data.repo.CardsquareFilterTypes
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportResult
import com.gigi.tcg.domain.deck.actionStacks
import com.gigi.tcg.domain.deck.importDeck
import com.gigi.tcg.domain.deck.isDeckComplete
import com.gigi.tcg.domain.deck.maxCopiesOf
import com.gigi.tcg.domain.deck.image.ReviewCandidate
import com.gigi.tcg.domain.deck.image.ReviewItem
import com.gigi.tcg.ui.screens.deckbuilder.DeckCard
import com.gigi.tcg.ui.screens.deckbuilder.toDeckCard

/** 官方分享码定长 68 字符（33 个 12bit id + 盐字节 = 51 字节的 Base64）；首尾空白不计 */
const val SHARE_CODE_LENGTH = 68

/**
 * 官方 decode 对「无法识别的码」返回的业务码。
 * 🔴 实测（2026-12-05）：合法码截短一位 → `retcode=-501111`「无法识别，请重新输入」且 data 为 null；
 * 但 68 个相同字符的「假码」会返回 retcode=0 + 空牌组 ⇒ 无法识别有两种形态，见 [isUnrecognizedCodeError]
 * 与 domain 的 `importDeck`（空角色即 NotRecognized）。
 */
const val UNRECOGNIZED_CODE_RETCODE = -501111

/** 一帧 decode 响应的归一结果：草稿判定 + **有效的** filter_type（见 [toImportOutcome]）+ 这次响应里出现的全部卡牌资料 */
data class ImportOutcome(
    val result: DeckImportResult,
    val filterType: String?,
    val cards: List<DeckCard>,
)

/** 码 → 图 方向的失败原因（UI 按它取三语文案） */
enum class ConvertCodeError {
    /** 不足 / 超过 68 字符 */
    Length,

    /** 官方无法识别该分享码（含 68 个相同字符的假码） */
    Unrecognized,

    /** 能解出内容但不是合法牌组（超员 / 超上限） */
    Invalid,

    /** 网络 / 接口异常 */
    Network,
}

/**
 * 转换页里的一份已识别卡组：
 * [roleSlots] / [actionSlots] 是**按槽位顺序**的当前选择（高置信 = 命中卡；低置信 = top-1；
 * 未识别 / 空槽 = null）；用户改选后只替换对应槽位。
 */
data class ConvertImageDeck(
    val roleSlots: List<Int?>,
    val actionSlots: List<Int?>,
    val cards: Map<Int, DeckCard>,
    val reviewItems: List<ReviewItem>,
    val blockedSlots: Int,
    val lowConfidenceNames: List<String> = emptyList(),
) {
    val roleCount: Int get() = roleSlots.count { it != null }
    val actionCount: Int get() = actionSlots.count { it != null }

    /** 某个待核对项当前选中的卡 id（槽位当前值） */
    fun currentChoice(item: ReviewItem): Int? =
        if (item.isRole) roleSlots.getOrNull(item.slotIndex) else actionSlots.getOrNull(item.slotIndex)

    /** 还有未选中的待核对项（未识别项必须用户点一个） */
    val hasUnchosenReview: Boolean
        get() = reviewItems.any { currentChoice(it) == null }

    /**
     * 距离满编（3 角色 + 30 行动牌）还差的格数：
     * 版式缺格 + 槽位为空（空槽 / 无候选 / 未识别未选）。
     */
    val missingSlots: Int
        get() {
            val layoutDeficit = (DECK_ROLE_LIMIT - roleSlots.size).coerceAtLeast(0) +
                (DECK_ACTION_LIMIT - actionSlots.size).coerceAtLeast(0)
            return layoutDeficit + roleSlots.count { it == null } + actionSlots.count { it == null }
        }
}

/** 由当前槽位选择拼出草稿的结果：不满编 / 不合法时 [draft] 为 null，[missing] 给出缺的格数 */
data class ConvertDraftResult(
    val draft: DeckDraft?,
    val missing: Int,
)

/** 待核对候选 → 组牌器卡面资料（优先走官方目录对象的映射，缺失时按字段兜底） */
fun ReviewCandidate.toDeckCard(): DeckCard {
    role?.toDeckCard()?.let { return it }
    action?.toDeckCard()?.let { return it }
    return DeckCard(
        id = id,
        name = name,
        thumbUrl = thumbUrl,
        poolThumbUrl = thumbUrl,
        wikiContentId = null,
        maxCount = maxCount,
        isRole = isRole,
    )
}

/** 待核对项当前选中的候选（可能为 null：未识别项尚未选择） */
fun ConvertImageDeck.selectedCandidate(item: ReviewItem): ReviewCandidate? {
    val id = currentChoice(item) ?: return null
    return item.candidates.firstOrNull { it.id == id }
}

/** 默认兜底卡（RecognizedCard 的目录对象缺失时按字段造一张） */
private fun fallbackDeckCard(
    id: Int,
    name: String?,
    maxCount: Int,
    isRole: Boolean,
): DeckCard = DeckCard(
    id = id,
    name = name,
    thumbUrl = null,
    poolThumbUrl = null,
    wikiContentId = null,
    maxCount = maxCopiesOf(maxCount),
    isRole = isRole,
)

/**
 * 识别结果 → 转换页可编辑卡组。
 * 待核对项的候选卡一并并入 [ConvertImageDeck.cards]，供改选后立即重建草稿与生成卡组图。
 */
fun buildConvertImageDeck(success: com.gigi.tcg.domain.deck.image.DeckImageRecognitionResult.Success): ConvertImageDeck {
    val cards = LinkedHashMap<Int, DeckCard>()
    fun put(card: DeckCard?) {
        if (card != null) cards.putIfAbsent(card.id, card)
    }
    success.roles.forEach { card ->
        put(card.role?.toDeckCard() ?: card.action?.toDeckCard()
            ?: fallbackDeckCard(card.id, card.name, card.maxCount, isRole = true))
    }
    success.actions.forEach { card ->
        put(card.action?.toDeckCard() ?: card.role?.toDeckCard()
            ?: fallbackDeckCard(card.id, card.name, card.maxCount, isRole = false))
    }
    success.reviewItems.forEach { item -> item.candidates.forEach { put(it.toDeckCard()) } }

    val roleSlots = success.roleSlotDefaults.ifEmpty { success.roles.map { it.id } }
    val actionSlots = success.actionSlotDefaults.ifEmpty { success.actions.map { it.id } }
    return ConvertImageDeck(
        roleSlots = roleSlots,
        actionSlots = actionSlots,
        cards = cards,
        reviewItems = success.reviewItems,
        blockedSlots = success.blockedSlots,
        lowConfidenceNames = success.lowConfidenceNames,
    )
}

/** 点选某个待核对项的候选：只改对应槽位，其余槽位保持不动（一槽一卡，不合并） */
fun applyReviewChoice(deck: ConvertImageDeck, slotKey: String, cardId: Int): ConvertImageDeck {
    val item = deck.reviewItems.firstOrNull { it.slotKey == slotKey } ?: return deck
    val candidate = item.candidates.firstOrNull { it.id == cardId } ?: return deck
    if (deck.currentChoice(item) == cardId) return deck
    val cards = deck.cards + (candidate.id to candidate.toDeckCard())
    return if (item.isRole) {
        val slots = deck.roleSlots.toMutableList()
        if (item.slotIndex in slots.indices) slots[item.slotIndex] = cardId
        deck.copy(roleSlots = slots, cards = cards)
    } else {
        val slots = deck.actionSlots.toMutableList()
        if (item.slotIndex in slots.indices) slots[item.slotIndex] = cardId
        deck.copy(actionSlots = slots, cards = cards)
    }
}

/**
 * 按当前槽位选择重建草稿并做本地合法性校验（与组牌器导入同一口径 [importDeck]）。
 * 只要还有空槽 / 未选 / 不满编，就返回 draft = null 与缺失格数。
 */
fun buildConvertDraft(deck: ConvertImageDeck): ConvertDraftResult {
    val missing = deck.missingSlots
    if (missing > 0) {
        return ConvertDraftResult(draft = null, missing = missing)
    }
    val roleIds = deck.roleSlots.filterNotNull()
    val actionIds = deck.actionSlots.filterNotNull()
    val cards = deck.cards
    val result = importDeck(
        roleIds = roleIds,
        actionCards = actionIds.map { id -> com.gigi.tcg.domain.deck.ImportCard(id = id, maxCount = cards[id]?.maxCount) },
    )
    return when (result) {
        is DeckImportResult.Ok -> {
            if (canProduceDeck(result.draft, cards)) {
                ConvertDraftResult(draft = result.draft, missing = 0)
            } else {
                ConvertDraftResult(draft = null, missing = missingOf(result.draft).coerceAtLeast(1))
            }
        }
        is DeckImportResult.Invalid ->
            ConvertDraftResult(draft = null, missing = missingOfRoles(roleIds, actionIds).coerceAtLeast(1))
        DeckImportResult.NotRecognized ->
            ConvertDraftResult(draft = null, missing = (roleIds.size + actionIds.size).coerceAtLeast(1))
    }
}

private fun missingOf(draft: DeckDraft): Int =
    (3 - draft.roleIds.size).coerceAtLeast(0) + (30 - draft.actionIds.size).coerceAtLeast(0)

private fun missingOfRoles(roleIds: List<Int>, actionIds: List<Int>): Int =
    (3 - roleIds.distinct().size).coerceAtLeast(0) + (30 - actionIds.size).coerceAtLeast(0)

/** 去掉空白后恰好 68 字符才算可提交的分享码；否则返回 null */
fun normalizeShareCode(raw: String): String? =
    raw.filterNot(Char::isWhitespace).takeIf { it.length == SHARE_CODE_LENGTH }

fun isUnrecognizedCodeError(t: Throwable): Boolean =
    t is ApiError && t.retcode == UNRECOGNIZED_CODE_RETCODE

/**
 * decode 响应 → 草稿。🔴 官方 decode **不做合法性校验**（乱码也能解出一堆牌、同名牌 30 张原样返回），
 * 所以判定必须在这里做，顺序见 domain `importDeck`。
 * `filter_type` 只在「服务端确实剔除过牌」时带出——口径照官方牌组工具：先看 has_filter，再看取值是否为默认：
 * `has_filter != true` 或取值为 FT_DEFAULT / 缺失 一律归一成 null（实测正常码是 `has_filter=false + FT_DEFAULT`；
 * 万一服务端在未剔除时也回了个非默认取值，同样不能误报「已剔除」）。
 */
fun toImportOutcome(decoded: CardsquareDecodeData): ImportOutcome {
    val roles = decoded.roleCards.orEmpty()
    val actions = decoded.actionCards.orEmpty()
    val result = importDeck(
        roleIds = roles.mapNotNull { it.basic?.itemId },
        actionCards = actions.mapNotNull { card ->
            val id = card.basic?.itemId ?: return@mapNotNull null
            com.gigi.tcg.domain.deck.ImportCard(id = id, maxCount = card.basic?.maxCnt)
        },
    )
    val removedFilterType = decoded.filterType
        ?.takeIf { decoded.hasFilter == true && it != CardsquareFilterTypes.DEFAULT }
    return ImportOutcome(
        result = result,
        filterType = removedFilterType,
        cards = roles.mapNotNull { it.toDeckCard() } + actions.mapNotNull { it.toDeckCard() },
    )
}

// ---- 产出：能否产出、草稿 → 导出图数据 ----

/**
 * 是否可以产出（生成分享码 / 导出卡组图）：3 名不同角色 + 恰好 30 张 + 每种不超过上限。
 * 上限一律走 [maxCopiesOf]（未知卡牌按默认 2），与点击加牌 / 导入校验同一口径。
 */
fun canProduceDeck(draft: DeckDraft, cards: Map<Int, DeckCard>): Boolean =
    isDeckComplete(draft) { id -> maxCopiesOf(cards[id]?.maxCount) }

/**
 * 导出图标题：**三个角色名都可用**才用「A / B / C」，否则回落 [fallback]。
 * ⚠ 不能只用 `joinToString().ifBlank{}` 兜底：部分名字缺失会得到残缺标题，空名还会拼出 `" / "` 这类非空串。
 */
fun deckTitleFor(roleIds: List<Int>, cards: Map<Int, DeckCard>, fallback: String): String {
    val names = roleIds.map { cards[it]?.name?.takeIf(String::isNotBlank) }
    return if (names.isNotEmpty() && names.all { it != null }) names.joinToString(" / ") else fallback
}

/**
 * 草稿 → [GcgDeck]（导出图用）：角色保持阵容顺序；行动牌按种类聚合、`num` = 张数
 * （导出图按 `num` 铺格，与「我的卡组」的导出完全同源，不另写一套版式）。
 * 名称 / 图取已知资料；查不到资料的牌名称为 null（导出前已通过 [canProduceDeck]，正常流程资料齐全）。
 *
 * [resolver] 按 id 取权威卡面资料，默认查 [cards] 并集；调用方可追加角色 / 行动池回退，
 * 堵住目录在途时「池内已有、并集未合并」的窗口。查不到返回 null（不伪造 URL）。
 */
fun draftToGcgDeck(
    draft: DeckDraft,
    cards: Map<Int, DeckCard>,
    resolver: (Int) -> DeckCard? = { cards[it] },
): GcgDeck {
    fun entry(id: Int, num: Int? = null): GcgDeckCard {
        val card = resolver(id)
        return GcgDeckCard(id = id, name = card?.name, image = card?.thumbUrl, num = num)
    }
    return GcgDeck(
        avatarCards = draft.roleIds.map { entry(it) },
        actionCards = actionStacks(draft).map { entry(it.id, it.count) },
    )
}
