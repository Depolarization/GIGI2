// 详情页的纯函数：页数 / 初始页解析。放在独立文件，JVM 单测不碰 Compose。
package com.gigi.tcg.ui.screens.carddetail

internal const val CARD_DETAIL_PAGE_STANDARD = 0
internal const val CARD_DETAIL_PAGE_AUTO = 1

/** 有自巧数据才是 2 页；没有自巧数据时 UI 连 Pager 都不创建，这里只服务双页分支 */
internal fun cardDetailPageCount(hasAuto: Boolean): Int =
    if (hasAuto) 2 else 1

/**
 * 首屏页优先级：
 * 1. 图鉴自巧筛选显式 1（且该卡有自巧）→ 自巧页；
 * 2. 图鉴非自巧显式 0 → 标准页（覆盖上次记忆）；
 * 3. 其他入口 -1 → 本次启动最后停留页（无记忆/无自巧则标准）；
 * 4. 无自巧的卡永远标准。
 */
internal fun resolveInitialPage(
    requested: Int,
    hasAuto: Boolean,
    remembered: Int?,
): Int = when {
    requested == CARD_DETAIL_PAGE_AUTO && hasAuto -> CARD_DETAIL_PAGE_AUTO
    requested == CARD_DETAIL_PAGE_STANDARD -> CARD_DETAIL_PAGE_STANDARD
    remembered == CARD_DETAIL_PAGE_AUTO && hasAuto -> CARD_DETAIL_PAGE_AUTO
    else -> CARD_DETAIL_PAGE_STANDARD
}
