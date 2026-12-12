// P1-4b：:shared 侧的 HomeViewModel 工厂（KClass 版）。:app 的 `factory(app: Application)` 仍在，
// 供未迁页面沿用；首页迁进 :shared 后改调本重载，调用点只换实参类型。
package com.gigi.tcg.ui.screens.home

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun HomeViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { HomeViewModel(container) }