// P1-3b：decode 响应的 filter_type 常量。
//
// 原为 :app CardsquareRepository 的伴生常量。组牌器的纯映射（DeckBuilderModel，已迁 :shared）
// 要判断「服务端是否剔除过牌」，而 :shared 不能反向依赖 :app ⇒ 常量下沉到这里，
// app 侧 `CardsquareRepository.FILTER_TYPE_*` 改为引用本对象，调用点与取值一字不变。

package com.gigi.tcg.data.repo

object CardsquareFilterTypes {

    /** 服务端未剔除任何牌 */
    const val DEFAULT: String = "FT_DEFAULT"

    /** 已剔除失效的卡牌（未知 id 为静默剔除，不置此标记） */
    const val INVALID_ITEM: String = "FT_INVALID_ITEM"

    /** 已剔除与角色不匹配的天赋 / 共鸣 */
    const val INVALID_GROUP: String = "FT_INVALID_GROUP"
}
