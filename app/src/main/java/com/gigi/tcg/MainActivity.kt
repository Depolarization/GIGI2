package com.gigi.tcg

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.ui.login.AppGate
import com.gigi.tcg.ui.login.GateViewModel
import com.gigi.tcg.ui.platform.AndroidGigiPlatform
import com.gigi.tcg.ui.platform.LocalPlatform
import com.gigi.tcg.ui.theme.GigiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as GigiApp
        setContent {
            // P1-4a：平台能力入口（剪贴板/打开链接/分享）在应用根提供一次，
            // 迁移到 :shared 的页面（如排行榜）经 LocalPlatform 取用，不再直接碰 Android API。
            val platform = remember { AndroidGigiPlatform(applicationContext) }
            CompositionLocalProvider(LocalPlatform provides platform) {
                GigiTheme {
                    val gateViewModel: GateViewModel = viewModel(
                        factory = object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                                GateViewModel(app.container) as T
                        },
                    )
                    AppGate(gateViewModel)
                }
            }
        }
    }
}
