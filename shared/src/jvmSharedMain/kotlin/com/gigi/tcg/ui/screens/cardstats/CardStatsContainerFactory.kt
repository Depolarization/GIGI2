// P1-4b：:shared 侧的 CardStatsViewModel 工厂（KClass 版），口径同 HomeContainerFactory。
package com.gigi.tcg.ui.screens.cardstats

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun CardStatsViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { CardStatsViewModel(container) }