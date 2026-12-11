// P1-3：GateViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `GateViewModel.factory(app)` 零改动）。

package com.gigi.tcg.ui.login

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun GateViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            GateViewModel((app as GigiApp).container) as T
    }
