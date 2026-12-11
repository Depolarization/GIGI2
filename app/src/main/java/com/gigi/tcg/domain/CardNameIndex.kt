// 「牌名 → 图鉴 contentId」索引（纯函数，JVM 单测可钉死）。
// 卡牌统计列表与玩家详情弹窗的角色只带牌名、不带 contentId，打开卡牌详情只能靠这张表反查。
// 图鉴角色牌的标题带「【角色牌】」后缀，业务接口里的牌名没有 ⇒ 先过 stripTitleSuffix 再入表。
// 同名重复时先到先得（图鉴角色/行动/魔物三频道里重名极少，即使重名也不影响打开任意一张同名详情）。

package com.gigi.tcg.domain

import com.gigi.tcg.data.repo.WikiListData

fun buildWikiCardNameIndex(data: WikiListData?): Map<String, Long> {
    val entries = data?.list?.firstOrNull()?.children.orEmpty().flatMap { it.list.orEmpty() }
    val index = mutableMapOf<String, Long>()
    entries.forEach { entry ->
        val id = entry.contentId?.toLong() ?: return@forEach
        // 先 trim 再剥后缀：接口偶见「凯亚【角色牌】 」尾随空格，直接剥会漏掉后缀
        val title = entry.title?.trim()?.let(::stripTitleSuffix)?.trim().orEmpty()
        if (title.isNotEmpty() && index[title] == null) index[title] = id
    }
    return index
}
