// P1-4c：容器的 CompositionLocal。
//
// 为什么还需要它：多数页面由 GigiNavHost 显式传 `container`（依赖可见、好测），
// 但少数「宿主不传就自建」的入口（关于页正文/弹窗）需要一个默认来源，
// 桌面与 Android 各自的根组合（Main.kt / MainActivity）在这里 provide 一次即可。
package com.gigi.tcg.di

import androidx.compose.runtime.staticCompositionLocalOf

val LocalContainer = staticCompositionLocalOf<GigiContainer> {
    error("LocalContainer 未提供：Android 见 MainActivity，桌面见 Main.kt")
}
