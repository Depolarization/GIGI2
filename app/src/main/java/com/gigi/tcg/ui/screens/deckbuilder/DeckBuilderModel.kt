// 组牌器的卡牌资料与纯映射（V57）：把卡牌广场三处响应（roles / actions / decode）里的卡牌对象
// 归一成界面用的 DeckCard，并给出「decode 响应 → 草稿 + 卡牌资料」的归一入口。
// 本文件不碰 Compose 与 android.*，纯函数在 JVM 单测里直接调（工程无 Robolectric）。

package com.gigi.tcg.ui.screens.deckbuilder

import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.data.model.GcgDeckCard
import com.gigi.tcg.data.repo.CardsquareRepository
import com.gigi.tcg.domain.deck.ActionCardRef
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportResult
import com.gigi.tcg.domain.deck.ImportCard
import com.gigi.tcg.domain.deck.RoleRef
import com.gigi.tcg.domain.deck.actionStacks
import com.gigi.tcg.domain.deck.cardThumbUrl
import com.gigi.tcg.domain.deck.filterActionCards
import com.gigi.tcg.domain.deck.filterRoles
import com.gigi.tcg.domain.deck.importDeck
import com.gigi.tcg.domain.deck.isDeckComplete
import com.gigi.tcg.domain.deck.maxCopiesOf
import com.gigi.tcg.domain.deck.wikiContentId

/** 官方分享码定长 68 字符（33 个 12bit id + 盐字节 = 51 字节的 Base64）；首尾空白不计 */
internal const val SHARE_CODE_LENGTH = 68

/**
 * 官方 decode 对「无法识别的码」返回的业务码。
 * 🔴 实测（2026-12-05）：合法码截短一位 → `retcode=-501111`「无法识别，请重新输入」且 data 为 null；
 * 但 68 个相同字符的「假码」会返回 retcode=0 + 空牌组 ⇒ 无法识别有两种形态，见 [isUnrecognizedCodeError]
 * 与 domain 的 `importDeck`（空角色即 NotRecognized）。
 */
internal const val UNRECOGNIZED_CODE_RETCODE = -501111

/**
 * 组牌器用到的卡牌资料：名称 / 缩略图 / 详情入口 / 张数上限。
 * 来源是 roles、actions 与 decode 响应的并集；草稿里查不到资料的 id 由 [unknownDeckCard] 占位。
 */
internal data class DeckCard(
    val id: Int,
    val name: String?,
    val thumbUrl: String?,
    val wikiContentId: Long?,
    val maxCount: Int,
    val isRole: Boolean,
    val element: Int? = null,
    val cardType: Int? = null,
    val primaryTag: String? = null,
    val cost: Int? = null,
)

/** 张数上限直接走 domain 的唯一口径（缺失 / 非正按默认 2，见 `maxCopiesOf`） */
internal fun normalizedMaxCount(maxCnt: Int?): Int = maxCopiesOf(maxCnt)

internal fun CardsquareRole.toDeckCard(): DeckCard? {
    val basic = basic ?: return null
    val id = basic.itemId ?: return null
    return DeckCard(
        id = id,
        name = basic.name,
        thumbUrl = cardThumbUrl(basic.icon),
        wikiContentId = wikiContentId(basic.wikiUrl),
        maxCount = normalizedMaxCount(basic.maxCnt),
        isRole = true,
        element = element,
    )
}

internal fun CardsquareActionCard.toDeckCard(): DeckCard? {
    val basic = basic ?: return null
    val id = basic.itemId ?: return null
    return DeckCard(
        id = id,
        name = basic.name,
        thumbUrl = cardThumbUrl(basic.icon),
        wikiContentId = wikiContentId(basic.wikiUrl),
        maxCount = normalizedMaxCount(basic.maxCnt),
        isRole = false,
        cardType = cardType,
        primaryTag = cardTag?.firstOrNull(),
        cost = skillValue,
    )
}

/** 资料缺失的卡（目录还没拿到、或该 id 已下线）：只有 id，界面画「未知卡牌」占位 */
internal fun unknownDeckCard(id: Int): DeckCard =
    DeckCard(id = id, name = null, thumbUrl = null, wikiContentId = null, maxCount = maxCopiesOf(null), isRole = false)

internal fun hasCards(draft: DeckDraft): Boolean = draft.roleIds.isNotEmpty() || draft.actionIds.isNotEmpty()

// ---- V58 卡池筛选：把 DeckCard 映到 domain 的最小字段，再复用同一套筛选规则（单一真值） ----

internal fun DeckCard.toRoleRef(): RoleRef = RoleRef(id = id, element = element)

internal fun DeckCard.toActionCardRef(): ActionCardRef =
    ActionCardRef(id = id, cardType = cardType, primaryTag = primaryTag, cost = cost)

/** 角色池按元素筛选（null = 不限），保持入参顺序 */
internal fun filterRolePool(pool: List<DeckCard>, elementId: Int?): List<DeckCard> {
    val ids = filterRoles(pool.map { it.toRoleRef() }, elementId).mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

/** 行动牌池按类型 / 标签 / 花费筛选（null = 该维度不限，三条件 AND），保持入参顺序 */
internal fun filterActionPool(pool: List<DeckCard>, typeId: Int?, tagId: Int?, costId: Int?): List<DeckCard> {
    val ids = filterActionCards(pool.map { it.toActionCardRef() }, typeId, tagId, costId).mapTo(HashSet()) { it.id }
    return pool.filter { it.id in ids }
}

/** 去掉空白后恰好 68 字符才算可提交的分享码；否则返回 null */
internal fun normalizeShareCode(raw: String): String? =
    raw.filterNot(Char::isWhitespace).takeIf { it.length == SHARE_CODE_LENGTH }

internal fun isUnrecognizedCodeError(t: Throwable): Boolean =
    t is ApiError && t.retcode == UNRECOGNIZED_CODE_RETCODE

/** 一帧 decode 响应的归一结果：草稿判定 + **有效的** filter_type（见 [toImportOutcome]）+ 这次响应里出现的全部卡牌资料 */
internal data class ImportOutcome(
    val result: DeckImportResult,
    val filterType: String?,
    val cards: List<DeckCard>,
)

/**
 * decode 响应 → 草稿。🔴 官方 decode **不做合法性校验**（乱码也能解出一堆牌、同名牌 30 张原样返回），
 * 所以判定必须在这里做，顺序见 domain `importDeck`。
 * `filter_type` 只在「服务端确实剔除过牌」时带出——口径照官方牌组工具：先看 has_filter，再看取值是否为默认：
 * `has_filter != true` 或取值为 FT_DEFAULT / 缺失 一律归一成 null（实测正常码是 `has_filter=false + FT_DEFAULT`；
 * 万一服务端在未剔除时也回了个非默认取值，同样不能误报「已剔除」）。
 */
internal fun toImportOutcome(decoded: CardsquareDecodeData): ImportOutcome {
    val roles = decoded.roleCards.orEmpty()
    val actions = decoded.actionCards.orEmpty()
    val result = importDeck(
        roleIds = roles.mapNotNull { it.basic?.itemId },
        actionCards = actions.mapNotNull { card ->
            val id = card.basic?.itemId ?: return@mapNotNull null
            ImportCard(id = id, maxCount = card.basic?.maxCnt)
        },
    )
    val removedFilterType = decoded.filterType
        ?.takeIf { decoded.hasFilter == true && it != CardsquareRepository.FILTER_TYPE_DEFAULT }
    return ImportOutcome(
        result = result,
        filterType = removedFilterType,
        cards = roles.mapNotNull { it.toDeckCard() } + actions.mapNotNull { it.toDeckCard() },
    )
}

// ---- 导入提示的三种形态（UI 按它取三语文案） ----

internal const val IMPORT_MESSAGE_PLAIN = 0
internal const val IMPORT_MESSAGE_REMOVED_INVALID = 1
internal const val IMPORT_MESSAGE_REMOVED_MISMATCH = 2

/** 服务端剔除过卡牌时 `filter_type` 非 FT_DEFAULT：失效牌 / 不符合角色要求的牌各一条文案（照官方牌组工具） */
internal fun importMessageKind(filterType: String?): Int = when (filterType) {
    CardsquareRepository.FILTER_TYPE_INVALID_ITEM -> IMPORT_MESSAGE_REMOVED_INVALID
    CardsquareRepository.FILTER_TYPE_INVALID_GROUP -> IMPORT_MESSAGE_REMOVED_MISMATCH
    else -> IMPORT_MESSAGE_PLAIN
}

// ---- V59 产出：能否产出、草稿 → 导出图数据 ----

/**
 * 是否可以产出（生成分享码 / 导出卡组图）：3 名不同角色 + 恰好 30 张 + 每种不超过上限。
 * 上限一律走 [maxCopiesOf]（未知卡牌按默认 2），与点击加牌 / 导入校验同一口径。
 */
internal fun canProduceDeck(draft: DeckDraft, cards: Map<Int, DeckCard>): Boolean =
    isDeckComplete(draft) { id -> maxCopiesOf(cards[id]?.maxCount) }

/**
 * 导出图标题：**三个角色名都可用**才用「A / B / C」，否则回落 [fallback]。
 * ⚠ 不能只用 `joinToString().ifBlank{}` 兜底：部分名字缺失会得到残缺标题，空名还会拼出 `" / "` 这类非空串。
 */
internal fun deckTitleFor(roleIds: List<Int>, cards: Map<Int, DeckCard>, fallback: String): String {
    val names = roleIds.map { cards[it]?.name?.takeIf(String::isNotBlank) }
    return if (names.isNotEmpty() && names.all { it != null }) names.joinToString(" / ") else fallback
}

/**
 * 草稿 → [GcgDeck]（V59 导出图用）：角色保持阵容顺序；行动牌按种类聚合、`num` = 张数
 * （导出图按 `num` 铺格，与「我的卡组」的导出完全同源，不另写一套版式）。
 * 名称 / 图取已知资料；查不到资料的牌名称为 null（导出前已通过 [canProduceDeck]，正常流程资料齐全）。
 */
internal fun draftToGcgDeck(draft: DeckDraft, cards: Map<Int, DeckCard>): GcgDeck {
    fun entry(id: Int, num: Int? = null): GcgDeckCard {
        val card = cards[id]
        return GcgDeckCard(id = id, name = card?.name, image = card?.thumbUrl, num = num)
    }
    return GcgDeck(
        avatarCards = draft.roleIds.map { entry(it) },
        actionCards = actionStacks(draft).map { entry(it.id, it.count) },
    )
}
