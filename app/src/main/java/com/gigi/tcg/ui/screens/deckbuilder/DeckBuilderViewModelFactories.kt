// P1-3b：DeckBuilderViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `DeckBuilderViewModel.factory(app) / readOnlyFactory(app, seed)` 零改动）。

package com.gigi.tcg.ui.screens.deckbuilder

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun DeckBuilderViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DeckBuilderViewModel((app as GigiApp).container) as T
    }

/** V72：胜冠战绩只读态工厂；seed 不落盘、不读本地草稿 */
fun DeckBuilderViewModel.Companion.readOnlyFactory(
    app: Application,
    seed: ReadOnlyDeckSeed,
): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            DeckBuilderViewModel((app as GigiApp).container, seed) as T
    }
