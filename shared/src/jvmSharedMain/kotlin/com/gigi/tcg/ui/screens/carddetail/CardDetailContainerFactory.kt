// P1-4c：卡牌详情 VM 的「容器版」工厂。app 的 *ViewModelFactories.kt 保持原样。
package com.gigi.tcg.ui.screens.carddetail

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun CardDetailViewModel.Companion.factory(
    container: GigiContainer,
    contentId: Long,
): ViewModelProvider.Factory = vmFactory { CardDetailViewModel(container, contentId) }
