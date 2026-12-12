// 胜冠卡组路由（V72）：只接收 scheduleId + deckIndex，从 challenge/record 定位内嵌 deck，
// 再交给标准组牌器只读态（DeckBuilderRoute + readOnlySeed）。路由不携带 30 张牌，避免深链过长与缓存不一致。

package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.di.GigiContainer

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.my_challenge_deck_failed
import com.gigi.tcg.shared.generated.my_challenge_deck_loading
import com.gigi.tcg.shared.generated.my_challenge_deck_not_found
import com.gigi.tcg.shared.generated.my_challenge_deck_retry
import org.jetbrains.compose.resources.stringResource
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gigi.tcg.ui.components.EmptyState
import com.gigi.tcg.ui.screens.deckbuilder.ReadOnlyDeckSeed
import com.gigi.tcg.ui.screens.deckbuilder.DeckBuilderRoute
@Composable
fun ChallengeDeckRoute(
    container: GigiContainer,
    scheduleId: Int,
    deckIndex: Int,
    onOpenCard: (Long) -> Unit,
    onShowExportResult: (String, List<String>) -> Unit,
    modifier: Modifier = Modifier,
    /** 主面板选中旬的名称；record 内联 schedule 偶发与列表不一致（实测 10月下 → 8月上），以入口为准 */
    scheduleName: String? = null,
) {
    val viewModel: ChallengeDeckViewModel = viewModel(
        factory = ChallengeDeckViewModel.factory(container, scheduleId, deckIndex),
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
                        text = stringResource(Res.string.my_challenge_deck_loading),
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
                            if (isNotFound) Res.string.my_challenge_deck_not_found else Res.string.my_challenge_deck_failed,
                        ),
                        message = null,
                    )
                }
                if (!isNotFound) {
                    Button(onClick = viewModel::retry, modifier = Modifier.padding(bottom = 16.dp)) {
                        Text(stringResource(Res.string.my_challenge_deck_retry))
                    }
                }
            }
        }
        is ChallengeDeckState.Ready -> {
            val seed = current.seed
            DeckBuilderRoute(
                container = container,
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