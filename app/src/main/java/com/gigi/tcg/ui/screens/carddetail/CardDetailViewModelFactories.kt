// P1-3b：CardDetailViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `CardDetailViewModel.factory(app, contentId)` 零改动）。

package com.gigi.tcg.ui.screens.carddetail

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun CardDetailViewModel.Companion.factory(app: Application, contentId: Long): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CardDetailViewModel((app as GigiApp).container, contentId) as T
    }
