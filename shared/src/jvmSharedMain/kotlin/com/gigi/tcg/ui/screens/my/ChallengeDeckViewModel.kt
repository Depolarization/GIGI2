// 胜冠卡组的只读状态机（V72）：从 :app 的 ChallengeDeckRoute.kt 抽出并迁入 :shared。
//
// 只接收 scheduleId + deckIndex，从 challenge/record 定位内嵌 deck，再交给标准组牌器只读态
// （DeckBuilderRoute + readOnlySeed）。路由不携带 30 张牌，避免深链过长与缓存不一致。
// P1-3b：不再持有 Application，只认 GigiContainer 的 repo/会话端口；工厂留在 :app。

package com.gigi.tcg.ui.screens.my

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.screens.deckbuilder.ReadOnlyDeckSeed
import com.gigi.tcg.ui.screens.deckbuilder.buildReadOnlyDeckSeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 只读卡组加载状态。 */
sealed interface ChallengeDeckState {
    data object Loading : ChallengeDeckState
    data class Ready(val seed: ReadOnlyDeckSeed) : ChallengeDeckState
    data object NotFound : ChallengeDeckState
    data object Failed : ChallengeDeckState
}

/**
 * 只读卡组的数据入口：命中仓库的 challenge-record 缓存时零网络；冷启动深链才拉一次。
 * 与 MyViewModel 的单旬缓存相互独立，只读页退出不影响主面板选中的旬。
 */
class ChallengeDeckViewModel(
    private val container: GigiContainer,
    private val scheduleId: Int,
    private val deckIndex: Int,
) : ViewModel() {

    private val _state = MutableStateFlow<ChallengeDeckState>(ChallengeDeckState.Loading)
    val state: StateFlow<ChallengeDeckState> = _state.asStateFlow()

    init {
        load()
    }

    fun retry() = load(force = true)

    private fun load(force: Boolean = false) {
        val uid = container.activeAccountUid.value
        if (uid == null) {
            _state.value = ChallengeDeckState.Failed
            return
        }
        _state.value = ChallengeDeckState.Loading
        viewModelScope.launch {
            val record = try {
                container.repo.fetchGcgChallengeRecordCached(
                    uid = uid,
                    server = container.currentServer.value,
                    scheduleId = scheduleId,
                    force = force,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            val seed = record?.let { seedOf(it) }
            _state.value = when {
                seed != null -> ChallengeDeckState.Ready(seed)
                record == null -> ChallengeDeckState.Failed
                else -> ChallengeDeckState.NotFound
            }
        }
    }

    private fun seedOf(record: GcgChallengeRecordData): ReadOnlyDeckSeed? {
        val entry = record.deckList.orEmpty().getOrNull(deckIndex) ?: return null
        return buildReadOnlyDeckSeed(
            deck = entry.deck,
            scheduleName = record.basic?.schedule?.name.orEmpty(),
            winCount = entry.winCnt,
        )
    }

    companion object {
        // P1-3b：Android 工厂在 :app（ChallengeDeckViewModelFactories.kt）。
    }
}
