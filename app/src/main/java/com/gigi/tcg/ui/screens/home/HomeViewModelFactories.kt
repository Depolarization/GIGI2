// P1-3：HomeViewModel 已迁 :shared，Android 侧工厂留在这里。
// 调用点（HomeRoute/HomeScreen）仍写 `HomeViewModel.factory(app)` —— 这个扩展函数声明在
// 同一包下，编译器按「伴生对象扩展」解析，故调用点一个字都不用改。

package com.gigi.tcg.ui.screens.home

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.GigiApp

fun HomeViewModel.Companion.factory(app: Application): ViewModelProvider.Factory =
    object : ViewModelProvider.AndroidViewModelFactory(app) {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel((app as GigiApp).container) as T
    }
