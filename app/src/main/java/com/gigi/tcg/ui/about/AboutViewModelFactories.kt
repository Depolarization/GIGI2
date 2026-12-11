// P1-3b：AboutViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `AboutViewModel.factory(app)` 零改动）。

package com.gigi.tcg.ui.about

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun AboutViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AboutViewModel((app as GigiApp).container) as T
    }
