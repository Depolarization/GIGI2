package com.gigi.tcg

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.di.LocalContainer
import com.gigi.tcg.ui.export.DeckExportFeedback
import com.gigi.tcg.ui.export.DeckExportRequest
import com.gigi.tcg.ui.export.LocalDeckExporter
import com.gigi.tcg.ui.login.AppGate
import com.gigi.tcg.ui.login.GateViewModel
import com.gigi.tcg.ui.login.factory
import com.gigi.tcg.ui.platform.AndroidGigiPlatform
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.screens.cardstats.LocalStatsExporter
import com.gigi.tcg.ui.screens.cardstats.StatsExportFeedback
import com.gigi.tcg.ui.screens.cardstats.StatsExportInput
import com.gigi.tcg.ui.screens.cardstats.rememberAndroidStatsExporter
import com.gigi.tcg.ui.screens.deckbuilder.rememberAndroidDeckExporter
import com.gigi.tcg.ui.theme.GigiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as GigiApp).container
        setContent {
            // P1-4a：平台能力入口（剪贴板/打开链接/分享）在应用根提供一次，
            // 迁移到 :shared 的页面（如排行榜）经 LocalPlatform 取用，不再直接碰 Android API。
            val platform = remember { AndroidGigiPlatform(applicationContext) }
            CompositionLocalProvider(
                LocalPlatform provides platform,
                // P1-4c：容器 + 两个导出插槽（Bitmap 渲染 + MediaStore 落盘仍在本模块）
                LocalContainer provides container,
                LocalDeckExporter provides { request: DeckExportRequest, onResult: DeckExportFeedback ->
                    rememberAndroidDeckExporter(request, onResult)
                },
                LocalStatsExporter provides { input: StatsExportInput, onResult: StatsExportFeedback ->
                    rememberAndroidStatsExporter(input, onResult)
                },
            ) {
                GigiTheme {
                    val gateViewModel: GateViewModel = viewModel(factory = GateViewModel.factory(container))
                    AppGate(container = container, viewModel = gateViewModel)
                }
            }
        }
    }
}
