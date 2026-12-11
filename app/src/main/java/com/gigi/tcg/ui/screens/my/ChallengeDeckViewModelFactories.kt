// P1-3b：ChallengeDeckViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `ChallengeDeckViewModel.factory(app, scheduleId, deckIndex)` 零改动）。

package com.gigi.tcg.ui.screens.my

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun ChallengeDeckViewModel.Companion.factory(
    app: Application,
    scheduleId: Int,
    deckIndex: Int,
): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ChallengeDeckViewModel((app as GigiApp).container, scheduleId, deckIndex) as T
    }
