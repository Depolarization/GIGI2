// 卡牌广场的链接派生（V57）：卡图缩略图 URL、wiki_url → 大百科 content id。纯字符串处理，不含任何 Android 依赖。

package com.gigi.tcg.domain.deck

/** OSS 缩略参数：原图 PNG 420×720 约 600KB → 160×275 约 87KB（抽屉 / 导出用；卡池另有 320×550） */
internal const val CARD_THUMB_QUERY = "?x-oss-process=image/resize,m_fixed,h_275,w_160"

/** 卡池缩略参数（V60/P1）：5–6 列时 160 宽会被放大到 2×，池内单独取 320×550，抽屉 / 导出仍用 160 */
internal const val CARD_POOL_THUMB_QUERY = "?x-oss-process=image/resize,m_fixed,h_550,w_320"

/** wiki_url 路径里的 content id：…/content/5406/detail?… */
private val WIKI_CONTENT_ID = Regex("""/content/(\d+)/""")

/**
 * 卡图缩略图地址：空白 → null；已带查询串（含 "?"）→ 原样；否则追加 [CARD_THUMB_QUERY]。
 * 首尾空白先去掉再判断。
 */
internal fun cardThumbUrl(icon: String?): String? = thumbUrlWith(icon, CARD_THUMB_QUERY)

/** 卡池专用缩略图（320×550）；参数口径同 [cardThumbUrl] */
internal fun cardPoolThumbUrl(icon: String?): String? = thumbUrlWith(icon, CARD_POOL_THUMB_QUERY)

private fun thumbUrlWith(icon: String?, query: String): String? {
    val url = icon?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if ('?' in url) url else url + query
}

/**
 * 从行动牌 basic.wiki_url（形如 https://baike.mihoyo.com/ys/obc/content/5406/detail?…）取大百科 content id；
 * 它与米游社大百科的 entry_page_id 同源，可直接跳 cardwiki/detail/{id}。匹配不到 → null。
 * ⚠ 角色牌的 wiki_url 为空，本函数对角色牌恒为 null（调用方按名称查图鉴索引兜底）。
 * MatchResult.groupValues 本身就是「各组匹配到的字符串」列表（不是 MatchGroup 对象），取下标即得内容。
 */
internal fun wikiContentId(wikiUrl: String?): Long? =
    WIKI_CONTENT_ID.find(wikiUrl.orEmpty())?.groupValues?.getOrNull(1)?.toLongOrNull()
