// 组牌器卡池的本地筛选（V57）：与卡牌广场 common_conf 的筛选 id 一一对应，纯函数，不含任何 Android 依赖。
// 规则已用服务端 21 组筛选结果逐一验证（设计 §2.2；真值夹具 src/test/resources/cardsquare/filter_truth.json）。

package com.gigi.tcg.domain.deck

/** 能映射成筛选 id 的最大花费：花费 n 的筛选 id = n + 1（n = 0..6），再往上归「其他花费」 */
private const val MAX_MAPPED_COST = 6

/** 卡牌广场 common_conf 的筛选 id —— 筛选下拉的选项值，也是本地筛选的判定目标 */
internal object CardsquareFilterIds {
    /** 标签 1 武器：card_tag[0] == "3" */
    const val TAG_WEAPON = 1

    /** 标签 2 圣遗物：card_tag[0] == "4" */
    const val TAG_ARTIFACT = 2

    /** 标签 3 天赋：card_tag[0] == "6"（仅在选了对应角色时由服务端返回） */
    const val TAG_TALENT = 3

    /** 标签 4 料理：card_tag[0] == "101" */
    const val TAG_FOOD = 4

    /** 标签 5 道具：card_tag[0] == "102" */
    const val TAG_ITEM = 5

    /** 标签 6 伙伴：card_tag[0] == "103" */
    const val TAG_PARTNER = 6

    /** 标签 7 场地：card_tag[0] == "104" */
    const val TAG_PLACE = 7

    /** 标签 8 元素共鸣：card_tag[0] == "105"（同天赋，依赖角色组合） */
    const val TAG_RESONANCE = 8

    /** 标签 9 其他标签：card_tag[0] 为其余任何值 */
    const val TAG_OTHER = 9

    /** 标签 10 秘传：card_tag[0] == "7" */
    const val TAG_LEGEND = 10

    /** 类型 2 装备牌：card_type == 2 */
    const val TYPE_MODIFY = 2

    /** 类型 5 事件牌：card_type == 5 */
    const val TYPE_EVENT = 5

    /** 类型 6 支援牌：card_type == 6 */
    const val TYPE_ASSIST = 6

    /** 花费 0 的筛选 id */
    const val COST_ZERO = 1

    /** 筛选 id 8「其他花费」：0..6 之外（含未知） */
    const val COST_OTHER = 8
}

/**
 * 角色牌筛选用的最小字段：[element] 即 common_conf role_element 的 id；
 * [weapon] / [camp] 是图鉴 `filter.text` 里的「武器/…」「阵营/…」原值（数据源没有稳定字段时保持 null）。
 */
internal data class RoleRef(
    val id: Int,
    val element: Int?,
    val weapon: String? = null,
    val camp: String? = null,
)

/**
 * 行动牌筛选用的最小字段。
 * [primaryTag] 是 card_tag[0]（天赋 "6"、元素共鸣 "105"）；[cost] 是 skill_value 原值（花费筛选 id = cost + 1）。
 */
internal data class ActionCardRef(val id: Int, val cardType: Int?, val primaryTag: String?, val cost: Int?)

/**
 * card_tag[0] → 标签筛选 id。
 * ⚠ 其余任何值（含 null / 空串 / 将来新增的编码）一律归「其他标签」，不要因为不认识就丢掉：
 * 服务端对实测到的 "11"、"708"、"409"、"2"、"" 都是这么归的。
 */
internal fun actionTagId(primaryTag: String?): Int = when (primaryTag) {
    "3" -> CardsquareFilterIds.TAG_WEAPON
    "4" -> CardsquareFilterIds.TAG_ARTIFACT
    "6" -> CardsquareFilterIds.TAG_TALENT
    "101" -> CardsquareFilterIds.TAG_FOOD
    "102" -> CardsquareFilterIds.TAG_ITEM
    "103" -> CardsquareFilterIds.TAG_PARTNER
    "104" -> CardsquareFilterIds.TAG_PLACE
    "105" -> CardsquareFilterIds.TAG_RESONANCE
    "7" -> CardsquareFilterIds.TAG_LEGEND
    else -> CardsquareFilterIds.TAG_OTHER
}

/** 花费 → 花费筛选 id：cost in 0..6 → cost + 1；其余（含 null）→ [CardsquareFilterIds.COST_OTHER] */
internal fun costFilterId(cost: Int?): Int =
    if (cost != null && cost in 0..MAX_MAPPED_COST) cost + 1 else CardsquareFilterIds.COST_OTHER

/** 按元素筛角色牌：[elementId] 为 null 表示不限；保持入参顺序 */
internal fun filterRoles(roles: List<RoleRef>, elementId: Int?): List<RoleRef> =
    roles.filter { elementId == null || it.element == elementId }

/**
 * 筛行动牌：类型 / 标签 / 花费三个条件 AND，参数为 null 表示该维度「不限」；保持入参顺序。
 */
internal fun filterActionCards(cards: List<ActionCardRef>, typeId: Int?, tagId: Int?, costId: Int?): List<ActionCardRef> =
    cards.filter { card ->
        (typeId == null || card.cardType == typeId) &&
            (tagId == null || actionTagId(card.primaryTag) == tagId) &&
            (costId == null || costFilterId(card.cost) == costId)
    }

/**
 * 多选版：同一维度内 OR、跨维度 AND；空集合表示该维度「不限」。
 * 角色筛选把元素 / 武器 / 阵营都走这一条，和行动牌的类型 / 标签 / 花费保持同一套语义。
 */
internal fun filterRolesMulti(
    roles: List<RoleRef>,
    elementIds: Set<Int>,
    weapons: Set<String>,
    camps: Set<String>,
): List<RoleRef> = roles.filter { role ->
    (elementIds.isEmpty() || role.element in elementIds) &&
        (weapons.isEmpty() || role.weapon in weapons) &&
        (camps.isEmpty() || role.camp in camps)
}

/** 多选版行动牌筛选；空集合表示该维度「不限」 */
internal fun filterActionCardsMulti(
    cards: List<ActionCardRef>,
    typeIds: Set<Int>,
    tagIds: Set<Int>,
    costIds: Set<Int>,
): List<ActionCardRef> = cards.filter { card ->
    (typeIds.isEmpty() || card.cardType in typeIds) &&
        (tagIds.isEmpty() || actionTagId(card.primaryTag) in tagIds) &&
        (costIds.isEmpty() || costFilterId(card.cost) in costIds)
}
