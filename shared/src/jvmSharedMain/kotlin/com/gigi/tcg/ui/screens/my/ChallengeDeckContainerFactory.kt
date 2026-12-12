// P1-4c：胜冠卡组只读态 VM 的「容器版」工厂。app 的 *ViewModelFactories.kt 保持原样。
package com.gigi.tcg.ui.screens.my

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun ChallengeDeckViewModel.Companion.factory(
    container: GigiContainer,
    scheduleId: Int,
    deckIndex: Int,
): ViewModelProvider.Factory = vmFactory { ChallengeDeckViewModel(container, scheduleId, deckIndex) }
