// P1-4c：关于页 VM 的「容器版」工厂（页面下沉 :shared 后不再能拿 Application）。
// app 的 ui/about/AboutViewModelFactories.kt 保持原样（AndroidViewModelFactory + `app as GigiApp`）。
package com.gigi.tcg.ui.about

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun AboutViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { AboutViewModel(container) }
