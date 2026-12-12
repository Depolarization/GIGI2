// P1-4b：:shared 侧的 MyViewModel 工厂（KClass 版），口径同 HomeContainerFactory。
package com.gigi.tcg.ui.screens.my

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun MyViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { MyViewModel(container) }