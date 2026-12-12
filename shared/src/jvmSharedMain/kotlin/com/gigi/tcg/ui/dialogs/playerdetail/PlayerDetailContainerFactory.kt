// P1-4c：玩家详情弹窗 VM 的「容器版」工厂。app 的 *ViewModelFactories.kt 保持原样。
package com.gigi.tcg.ui.dialogs.playerdetail

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun PlayerDetailViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { PlayerDetailViewModel(container) }
