// P1-4b：把「取一个 VM」收敛成一行 —— 已迁到 :shared 的页面（首页/卡牌统计/图鉴/我的/排行榜）
// 都用 `viewModel(factory = X.factory(container))`，容器从 GigiContainer 来，不再需要 Application。
//
// 为什么是 KClass 签名：lifecycle 2.9 的 KMP 契约是
// `create(modelClass: KClass<T>, extras: CreationExtras)`；`create(Class<T>)` 只在 Android 侧有。
// :app 里既有的 `X.factory(app: Application)` 仍保留（Class 版，供未迁页面/VM 用），两者签名不冲突。
package com.gigi.tcg.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlin.reflect.KClass

fun vmFactory(make: () -> ViewModel): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
            make() as T
    }
