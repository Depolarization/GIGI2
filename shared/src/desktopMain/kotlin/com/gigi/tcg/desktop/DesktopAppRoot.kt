// P1-4c：桌面壳根（与 Android 同源）—— AppGate + GigiNavHost + DesktopGigiContainer。
// 放在 :shared 的 desktopMain 而非 :desktop 模块：Coil3 / lifecycle-viewmodel-compose 的依赖都在这里，
// :desktop 只保留窗口装配（Main.kt），避免为了一个 composable 再给 :desktop 加一套运行时依赖。
//
// 原 P0 桌面壳（登录 / 主页 / 图鉴三屏与账户 tab）已整体删除：桌面不再有第二套页面。
package com.gigi.tcg.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.gigi.tcg.di.LocalContainer
import com.gigi.tcg.ui.export.DeckExportFeedback
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.DesktopStatsExporter
import com.gigi.tcg.ui.export.LocalDeckExporter
import com.gigi.tcg.ui.export.rememberDesktopDeckExporter
import com.gigi.tcg.ui.login.AppGate
import com.gigi.tcg.ui.login.GateViewModel
import com.gigi.tcg.ui.login.factory
import com.gigi.tcg.ui.platform.DesktopGigiPlatform
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.screens.cardstats.LocalStatsExporter

/**
 * 桌面根：容器 → CompositionLocal（LocalContainer / LocalPlatform / 导出插槽）→ 与 Android 同一份 AppGate。
 * 未实现的平台能力（更新下载 / 反馈 / 二维码相册 / 图片保存 / 图片导出）不在这里假装成功：
 * 更新在 `updateDownloader == null` 时回落浏览器，导出按钮回「P2 待接」提示，其余端口桌面实现返回 notWired。
 */
@Composable
fun DesktopAppRoot(appContainer: DesktopAppContainer) {
    // Coil 3 单例：网络抓取复用容器的 OkHttp（同一连接池/同一超时口径）
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { appContainer.http })) }
            .build()
    }

    val container = remember { DesktopGigiContainer(appContainer) }
    val platform = remember { DesktopGigiPlatform() }

    MaterialTheme(colorScheme = darkColorScheme()) {
        CompositionLocalProvider(
            LocalContainer provides container,
            LocalPlatform provides platform,
            LocalDeckExporter provides { request: DeckExportRequest, onResult: DeckExportFeedback ->
                rememberDesktopDeckExporter(request, onResult)
            },
            LocalStatsExporter provides DesktopStatsExporter,
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                val gateViewModel: GateViewModel = viewModel(factory = GateViewModel.factory(container))
                AppGate(container = container, viewModel = gateViewModel)
            }
        }
    }
}
