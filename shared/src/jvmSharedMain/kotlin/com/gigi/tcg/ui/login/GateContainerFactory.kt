// P1-4c：登录门（AppGate / LoginScreen）两个 VM 的「容器版」工厂。
// app 的 GateViewModelFactories.kt / LoginViewModelFactories.kt 保持原样（Application 版）。
package com.gigi.tcg.ui.login

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun GateViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { GateViewModel(container) }

fun LoginViewModel.Companion.factory(
    container: GigiContainer,
    addAccount: Boolean = false,
): ViewModelProvider.Factory = vmFactory { LoginViewModel(container, addAccount) }
