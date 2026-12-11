// P1-3：PlayerDetailViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `PlayerDetailViewModel.factory(app)` 零改动）。

package com.gigi.tcg.ui.dialogs.playerdetail

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun PlayerDetailViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PlayerDetailViewModel((app as GigiApp).container) as T
    }
