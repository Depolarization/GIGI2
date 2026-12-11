// 组牌器卡池「首次打开」的图片加载动画开关（进程级，仅本次启动有效）。
// 用户口径：启动后第一次进组牌器时卡面还没进内存，要有和图鉴页一样的加载动画；
// 之后（切 Tab、换排序、再进组牌器）都不再跑 shimmer —— 一屏几十张各跑一条无限动画并不划算。
// warm 用 Compose 状态：翻转时卡池要重组一次，把占位从 shimmer 换成静态底色。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 首次打开后等这么久再收掉 shimmer：给首屏卡面留出下载/解码的时间 */
internal const val POOL_IMAGE_SHIMMER_MS = 1500L

internal object DeckPoolImageWarmup {
    var warm by mutableStateOf(false)
        private set

    fun markWarm() {
        warm = true
    }
}
