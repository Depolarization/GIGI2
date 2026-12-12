package com.gigi.tcg.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.gigi.tcg.platform.installDesktopPlatform
import java.awt.Dimension
import java.awt.GraphicsEnvironment

// P1-4c：桌面入口只负责窗口装配；壳根（AppGate + GigiNavHost + DesktopGigiContainer）
// 在 :shared 的 desktopMain（com.gigi.tcg.desktop.DesktopAppRoot）——与 Android 同一份页面。
//
// 🔴 P0-D：installDesktopPlatform() 必须在容器之前（DPAPI 文件路径来自 Platform.env.dataDir）。
// 🔴 CMP 1.8.2 的单位语义（Arco 反编译 Windows_desktopKt.setSizeImpl 实证）：WindowState 的 dp 值被
//    roundToInt() 后**直接当 AWT 单位**喂 setSize，「dp」与 AWT 单位 1:1、与密度无关。
//    ⇒ 裁剪 = state 尺寸 ≤ 工作区单位数；maximumWindowBounds 与 frame 同一坐标空间可直接比较。
//    系数 0.9 一次覆盖「窗框 insets + 任务栏」；必须在 rememberWindowState 之前算好（改后会被 show 打回）。
private const val DEFAULT_WIDTH_DP = 1280
private const val DEFAULT_HEIGHT_DP = 800

private fun clampedDefaultSize(): DpSize {
    return try {
        val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
        val bounds = ge.maximumWindowBounds
        DpSize(
            minOf(DEFAULT_WIDTH_DP.dp, (bounds.width * 0.9f).dp),
            minOf(DEFAULT_HEIGHT_DP.dp, (bounds.height * 0.9f).dp),
        )
    } catch (_: Throwable) {
        DpSize(DEFAULT_WIDTH_DP.dp, DEFAULT_HEIGHT_DP.dp) // headless/异常环境按原样开
    }
}

fun main(args: Array<String>) {
    installDesktopPlatform()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            state = rememberWindowState(size = clampedDefaultSize()),
            title = "GIGI",
        ) {
            // 桌面 WindowState 无 min/max ⇒ 最小尺寸落到 AWT 窗口（CMP 1.8.2 语义：裸 dp 整数值直接当 AWT 单位）。
            window.minimumSize = Dimension(960, 640)
            DesktopAppRoot(remember { DesktopAppContainer() })
        }
    }
}
