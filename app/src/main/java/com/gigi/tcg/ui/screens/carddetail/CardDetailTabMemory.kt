// 卡牌详情页「最后停留的页」记忆（仅本次启动内有效，不落盘）。
// 用户口径（v69）：0=标准，1=自行巧局；图鉴自巧筛选强制自巧、非自巧强制标准，
// 其他入口（统计 / 玩家弹窗 / 卡组详情 / 组牌器）冷启动首次标准，之后按本次启动最后停留页。
// 进程级单例：Activity 重建不丢（在 Application 进程内），进程被杀即清空 —— 正是「仅本次启动」。

package com.gigi.tcg.ui.screens.carddetail

object CardDetailTabMemory {
    /** null = 本次启动还没在详情页停留过；0 = 标准页；1 = 自行巧局页 */
    var lastPage: Int? = null
        private set

    fun remember(page: Int) {
        lastPage = page.coerceIn(CARD_DETAIL_PAGE_STANDARD, CARD_DETAIL_PAGE_AUTO)
    }

    /** 仅供单测回到「冷启动」起点；产品代码不得调用 */
    internal fun resetForTest() {
        lastPage = null
    }
}
