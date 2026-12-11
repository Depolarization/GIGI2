// P1-4a：从 jvmSharedMain 的 domain/CardDetailParser.kt 里单独摘出的卡牌元素枚举。
// 摘出来的唯一理由：ui/theme/ElementColors.kt 按本棒口径迁进了 commonMain，而元素色映射要用它；
// commonMain 看不到 jvmSharedMain 的声明。本枚举只做字符串判定，纯 Kotlin，放回 commonMain
// 不改任何调用点（同包同名，CardDetailParser.kt 已删去同名声明）。
package com.gigi.tcg.domain

/** 卡牌元素：取自基础信息 attr「元素：」，决定元素骰底色与正文关键词颜色 */
enum class CardElement {
    Wind,
    Water,
    Fire,
    Thunder,
    Ice,
    Rock,
    Grass,
    Physical,
    Unknown,
    ;

    companion object {
        fun fromName(value: String?): CardElement {
            val text = value.orEmpty()
            return when {
                text.contains("风") -> Wind
                text.contains("水") -> Water
                text.contains("火") -> Fire
                text.contains("雷") -> Thunder
                text.contains("冰") -> Ice
                text.contains("岩") -> Rock
                text.contains("草") -> Grass
                text.contains("物理") -> Physical
                else -> Unknown
            }
        }
    }
}
