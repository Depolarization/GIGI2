// 展示角色分区的合并模型（2026-12-18 用户整改）。
//
// 背景：原版把「展示角色」（A 源 other_home_page.pageInfo.roles：只有 名字 + 熟练度，没有图）
// 与「展示牌面」（B 源 basicInfo.covers：只有 卡牌 id + 卡面图，没有名字/熟练度）拆成两个子块。
// 用户口径：「展示牌面即展示角色的牌面，两个合并为一项，卡片仅包含一个标题为展示角色，
// 需要考虑卡面、手牌名、熟练度三个信息如何恰当体现」。
//
// 2026-12-18 晚用户口径修正：B 源 covers 只用作「同名角色」的卡面来源，
// **不再把未匹配的 covers（行动牌 / 额外牌）追加进展示角色列表**——它们没有熟练度，不属于展示角色。
// 合并规则（纯函数，JVM 单测锁死）：
// - 以 A 的 roles 为主线（顺序照服务端：熟练度降序）：每项 = 手牌名 + 熟练度 + 卡面；
// - 卡面优先取 B 源同名 cover 的图（image_v2 → image），否则取卡牌广场角色牌目录的 icon；
// - 两源都可能缺（A 屏蔽 / B 10102 / 子块隐藏 / 失败）：目录为空（拉取失败）时仍按已有信息展示，
//   只是卡面可能退化为占位。

package com.gigi.tcg.domain

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.GcgCover
import com.gigi.tcg.data.model.RoleInfo

/** 卡牌广场目录条目（只用于把 cover id / 角色名解析成卡面与手牌名） */
data class CardCatalogEntry(
    val itemId: Int?,
    val name: String,
    val iconUrl: String?,
    /** true = 角色牌（有熟练度概念）；false = 行动牌 */
    val isRole: Boolean,
)

/** 卡牌广场目录索引：item_id → 条目（角色牌 + 行动牌）、角色牌名 → 条目 */
data class CardCatalog(
    val byId: Map<Int, CardCatalogEntry> = emptyMap(),
    val rolesByName: Map<String, CardCatalogEntry> = emptyMap(),
) {
    companion object {
        val EMPTY = CardCatalog()
    }
}

/** 展示角色格（合并后的单项）：卡面 [faceUrl] + 手牌名 [name] + 熟练度 [proficiency] */
data class ShowcaseCard(
    val name: String?,
    /** 熟练度；null = 该牌没有熟练度数据（行动牌封面 / 不在 A 展示列表里的封面），不渲染该行 */
    val proficiency: Int?,
    val faceUrl: String?,
)

/** 卡牌广场 roles + actions → 目录索引（id 优先角色牌：角色牌与行动牌 id 段不重叠） */
fun buildCardCatalog(
    roles: List<CardsquareRole>,
    actions: List<CardsquareActionCard>,
): CardCatalog {
    val byId = LinkedHashMap<Int, CardCatalogEntry>()
    val rolesByName = LinkedHashMap<String, CardCatalogEntry>()
    roles.forEach { role ->
        val basic = role.basic ?: return@forEach
        val name = basic.name?.trim().orEmpty()
        val entry = CardCatalogEntry(
            itemId = basic.itemId,
            name = name,
            iconUrl = basic.icon?.takeIf { it.isNotBlank() },
            isRole = true,
        )
        basic.itemId?.let { byId[it] = entry }
        if (name.isNotEmpty() && rolesByName[name] == null) rolesByName[name] = entry
    }
    actions.forEach { action ->
        val basic = action.basic ?: return@forEach
        val entry = CardCatalogEntry(
            itemId = basic.itemId,
            name = basic.name?.trim().orEmpty(),
            iconUrl = basic.icon?.takeIf { it.isNotBlank() },
            isRole = false,
        )
        basic.itemId?.let { if (it !in byId) byId[it] = entry }
    }
    return CardCatalog(byId = byId, rolesByName = rolesByName)
}

/**
 * roles(A) + covers(B) + 卡牌广场目录 → 展示角色格列表（只含 A 的展示角色，按名字去重）。
 * 纯函数：同一输入必得同一输出，顺序稳定（照 A 的顺序）。
 */
fun mergeShowcaseCards(
    roles: List<RoleInfo>,
    covers: List<GcgCover>,
    catalog: CardCatalog,
): List<ShowcaseCard> {
    val consumedCoverIds = mutableSetOf<Int>()
    return roles.map { role ->
        val name = role.name?.trim().orEmpty()
        val matchedCover = if (name.isEmpty()) {
            null
        } else {
            covers.firstOrNull { cover ->
                cover.id != null && cover.id !in consumedCoverIds &&
                    catalog.byId[cover.id]?.name?.trim() == name
            }
        }
        matchedCover?.id?.let { consumedCoverIds += it }
        ShowcaseCard(
            name = role.name?.takeIf { it.isNotBlank() },
            // 与旧 RoleChip 同口径：proficiency 缺失按 0 显示
            proficiency = role.proficiency ?: 0,
            faceUrl = coverFaceUrl(matchedCover)
                ?: catalog.rolesByName[name]?.iconUrl?.takeIf { it.isNotBlank() },
        )
    }.distinctBy { it.name ?: it.faceUrl }
}

private fun coverFaceUrl(cover: GcgCover?): String? =
    cover?.imageV2?.takeIf { it.isNotBlank() } ?: cover?.image?.takeIf { it.isNotBlank() }