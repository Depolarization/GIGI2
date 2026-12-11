// P1-3：MyViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `MyViewModel.factory(app)` 零改动）。

package com.gigi.tcg.ui.screens.my

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun MyViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MyViewModel((app as GigiApp).container) as T
    }
