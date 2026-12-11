// 图鉴「特殊模式 / 自行巧局」判定（纯 JVM，供 Route 与单测共用）。
// 官方中文筛选值是「自行巧局」；英文界面可能返回 Automatic Artistry，两种都认。
package com.gigi.tcg.ui.screens.cardwiki

internal const val AUTO_ARTISTRY_ZH = "自行巧局"
internal const val AUTO_ARTISTRY_EN = "Automatic Artistry"

internal fun isAutoModeSelection(selections: Map<String, String>): Boolean =
    selections.values.any { value ->
        val text = value.trim()
        text == AUTO_ARTISTRY_ZH || text.equals(AUTO_ARTISTRY_EN, ignoreCase = true)
    }
