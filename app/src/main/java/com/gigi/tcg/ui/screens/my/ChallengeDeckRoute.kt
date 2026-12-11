// 胜冠卡组路由（V72）：只接收 scheduleId + deckIndex，从 challenge/record 定位内嵌 deck，
// 再交给标准组牌器只读态（DeckBuilderRoute + readOnlySeed）。路由不携带 30 张牌，避免深链过长与缓存不一致。

package com.gigi.tcg.ui.screens.my

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.GigiApp
import com.gigi.tcg.R
import com.gigi.tcg.data.model.GcgChallengeRecordData
import com.gigi.tcg.di.AppContainer
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.screens.deckbuilder.ReadOnlyDeckSeed
import com.gigi.tcg.ui.screens.deckbuilder.DeckBuilderRoute
import com.gigi.tcg.ui.screens.deckbuilder.buildReadOnlyDeckSeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 只读卡组加载状态。 */
internal sealed interface ChallengeDeckState {
    data object Loading : ChallengeDeckState
    data class Ready(val seed: ReadOnlyDeckSeed) : ChallengeDeckState
    data object NotFound : ChallengeDeckState
    data object Failed : ChallengeDeckState
}

/**
 * 只读卡组的数据入口：命中仓库的 challenge-record 缓存时零网络；冷启动深链才拉一次。
 * 与 MyViewModel 的单旬缓存相互独立，只读页退出不影响主面板选中的旬。
 */
internal class ChallengeDeckViewModel(
    app: Application,
    private val scheduleId: Int,
    private val deckIndex: Int,
) : AndroidViewModel(app) {
    private val container: AppContainer = (app as GigiApp).container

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
                container.repository.fetchGcgChallengeRecordCached(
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
        fun factory(app: Application, scheduleId: Int, deckIndex: Int): ViewModelProvider.Factory =
            object : ViewModelProvider.AndroidViewModelFactory(app) {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChallengeDeckViewModel(app, scheduleId, deckIndex) as T
            }
    }
}

@Composable
fun ChallengeDeckRoute(
    scheduleId: Int,
    deckIndex: Int,
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (String, List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
    /** 主面板选中旬的名称；record 内联 schedule 偶发与列表不一致（实测 10月下 → 8月上），以入口为准 */
    scheduleName: String? = null,
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: ChallengeDeckViewModel = viewModel(
        factory = ChallengeDeckViewModel.factory(app, scheduleId, deckIndex),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        ChallengeDeckState.Loading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.my_challenge_deck_loading),
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
        ChallengeDeckState.Failed, ChallengeDeckState.NotFound -> {
            val isNotFound = current == ChallengeDeckState.NotFound
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = stringResource(
                            if (isNotFound) R.string.my_challenge_deck_not_found else R.string.my_challenge_deck_failed,
                        ),
                        message = null,
                    )
                }
                if (!isNotFound) {
                    Button(onClick = viewModel::retry, modifier = Modifier.padding(bottom = 16.dp)) {
                        Text(stringResource(R.string.my_challenge_deck_retry))
                    }
                }
            }
        }
        is ChallengeDeckState.Ready -> {
            val seed = current.seed
            DeckBuilderRoute(
                onOpenCard = onOpenCard,
                onShowExportResult = onShowExportResult,
                modifier = modifier,
                readOnlySeed = if (scheduleName.isNullOrBlank()) {
                    seed
                } else {
                    seed.copy(scheduleName = scheduleName)
                },
            )
        }
    }
}
