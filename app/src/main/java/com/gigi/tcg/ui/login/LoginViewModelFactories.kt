// P1-3b：LoginViewModel 已迁 :shared，Android 侧工厂留在这里（调用点 `LoginViewModel.factory(app, addAccount)` 零改动）。

package com.gigi.tcg.ui.login

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun LoginViewModel.Companion.factory(
    app: Application,
    addAccount: Boolean = false,
): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LoginViewModel((app as GigiApp).container, addAccount) as T
    }
