// P1-4c：组牌器 VM 的「容器版」工厂（普通草稿态 + 胜冠只读态）。
// app 的 ui/screens/deckbuilder/DeckBuilderViewModelFactories.kt 保持原样（Application 版）。
package com.gigi.tcg.ui.screens.deckbuilder

import androidx.lifecycle.ViewModelProvider
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.vmFactory

fun DeckBuilderViewModel.Companion.factory(container: GigiContainer): ViewModelProvider.Factory =
    vmFactory { DeckBuilderViewModel(container) }

/** V72：胜冠战绩只读态工厂；seed 不落盘、不读本地草稿 */
fun DeckBuilderViewModel.Companion.readOnlyFactory(
    container: GigiContainer,
    seed: ReadOnlyDeckSeed,
): ViewModelProvider.Factory = vmFactory { DeckBuilderViewModel(container, seed) }
