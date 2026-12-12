// P1-4b：:shared 侧的 CardWikiViewModel 工厂（KClass 版），口径同 HomeContainerFactory。
package com.gigi.tcg.ui.screens.cardwiki

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun CardWikiViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { CardWikiViewModel(container) }