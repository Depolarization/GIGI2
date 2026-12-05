// 组牌器 ViewModel（V57）：草稿 + 已知卡牌资料 + 一次性提示。
// 模式照 MyViewModel：AndroidViewModel + companion factory，owner 是本路由的 NavBackStackEntry
// （跳去卡牌详情再返回是同一个返回栈条目 ⇒ 草稿与滚动位置不丢；进程被杀则从 DeckDraftStore 恢复）。
// 状态用单个 data class：本页字段互相联动（导入 → 草稿与卡牌资料同时变），整体替换最不容易漏。
// 一次性提示走 SharedFlow：Toast 是「最新一条顶掉上一条」语义（见 ToastController），不适合放进状态。

package com.gigi.tcg.ui.screens.deckbuilder

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.GigiApp
import com.gigi.tcg.di.AppContainer
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class DeckBuilderUiState(
    val draft: DeckDraft = DeckDraft(),
    /** 已知卡牌资料：roles / actions / decode 响应的并集，键是卡牌 id */
    val cards: Map<Int, DeckCard> = emptyMap(),
    /** 分享码解码在途 */
    val busy: Boolean = false,
    /** 草稿恢复后补卡面资料在途 */
    val resolving: Boolean = false,
    /** 卡面资料没拿全（目录请求失败）：抽屉里给重试 */
    val resolveFailed: Boolean = false,
) {
    val isBlank: Boolean get() = !hasCards(draft)
}

/** 一次性提示：只带语义，文案由 UI 层按当前语言取 */
internal sealed interface DeckNotice {
    /** 导入成功；[filterType] 非 FT_DEFAULT 表示服务端剔除过卡牌 */
    data class Imported(val filterType: String?) : DeckNotice

    /** 导入被拒：[invalid] = true 表示码能解出内容但不是合法牌组，false 表示无法识别 */
    data class ImportRejected(val invalid: Boolean) : DeckNotice

    data class Failed(val throwable: Throwable) : DeckNotice

    data object Cleared : DeckNotice
}

internal class DeckBuilderViewModel(app: Application) : AndroidViewModel(app) {
    private val container: AppContainer = (app as GigiApp).container

    private val _uiState = MutableStateFlow(DeckBuilderUiState())
    val uiState: StateFlow<DeckBuilderUiState> = _uiState.asStateFlow()

    private val _notices = MutableSharedFlow<DeckNotice>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<DeckNotice> = _notices.asSharedFlow()

    init {
        // 草稿只存 id：恢复后要再用目录资料把卡面补全。串行发两个请求（公开接口也沿用工程的串行口径）
        viewModelScope.launch {
            val draft = withContext(Dispatchers.IO) { container.deckDraftStore.load() }
            if (hasCards(draft)) {
                _uiState.update { it.copy(draft = draft) }
                resolveDraftCards()
            }
        }
    }

    /** 导入分享码：解码 → 本地合法性校验 → 覆盖草稿并落盘 */
    fun importCode(rawCode: String) {
        val code = normalizeShareCode(rawCode) ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val outcome = toImportOutcome(container.cardsquareRepository.decodeCode(code))
                when (val result = outcome.result) {
                    is DeckImportResult.Ok -> {
                        mergeCards(outcome.cards)
                        setDraft(result.draft)
                        // decode 响应自带整套卡面资料：此前恢复草稿时留下的「资料加载失败」重试行不再成立
                        _uiState.update { it.copy(resolveFailed = false) }
                        _notices.tryEmit(DeckNotice.Imported(outcome.filterType))
                    }
                    // 68 个相同字符这类「假码」：官方 retcode=0 但返回空牌组，对玩家就是无法识别
                    DeckImportResult.NotRecognized -> _notices.tryEmit(DeckNotice.ImportRejected(invalid = false))
                    is DeckImportResult.Invalid -> _notices.tryEmit(DeckNotice.ImportRejected(invalid = true))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                // 截短 / 乱改的码官方回 -501111：按「无法识别」提示，不落到通用接口错误
                _notices.tryEmit(
                    if (isUnrecognizedCodeError(e)) DeckNotice.ImportRejected(invalid = false) else DeckNotice.Failed(e),
                )
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    fun clear() {
        if (_uiState.value.isBlank) return
        setDraft(DeckDraft())
        _notices.tryEmit(DeckNotice.Cleared)
    }

    fun retryResolveCards() {
        if (!_uiState.value.resolving) viewModelScope.launch { resolveDraftCards() }
    }

    /**
     * 用目录资料补全草稿里每张牌的卡面。目录是公开数据：失败不升级成页面错误态，
     * 缺资料的牌按「未知卡牌」占位，抽屉里留一条重试。
     */
    private suspend fun resolveDraftCards() {
        val draft = _uiState.value.draft
        if (!hasCards(draft)) return
        _uiState.update { it.copy(resolving = true, resolveFailed = false) }
        try {
            // 两步串行、各取各的先并入：第二步失败时角色牌至少已有卡面，不至于整副牌都是「未知卡牌」
            val roles = container.cardsquareRepository.roles().data.roles.orEmpty()
            mergeCards(roles.mapNotNull { it.toDeckCard() })
            // 草稿里可能有天赋 / 共鸣：只有带上这组角色去请求，服务端才会把它们返回
            val actions = container.cardsquareRepository.actionCards(draft.roleIds).data.actions.orEmpty()
            mergeCards(actions.mapNotNull { it.toDeckCard() })
            _uiState.update { it.copy(resolving = false) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            _uiState.update { it.copy(resolving = false, resolveFailed = true) }
        }
    }

    private fun mergeCards(incoming: List<DeckCard>) {
        _uiState.update { it.copy(cards = it.cards + incoming.associateBy { deckCard -> deckCard.id }) }
    }

    /** 草稿每次变化即落盘：中途被系统回收也不丢（小文件，IO 线程写） */
    private fun setDraft(draft: DeckDraft) {
        _uiState.update { it.copy(draft = draft) }
        viewModelScope.launch(Dispatchers.IO) { container.deckDraftStore.save(draft) }
    }

    companion object {
        /**
         * 提示缓冲：让 tryEmit 不会因为收集方一时处理不过来而失败（collect 里取文案、发 Snackbar 都在主线程，
         * 发射方不必挂起等待）。⚠️ 它**不是**重放缓冲：replay 为 0，没有收集方时到达的提示会直接丢
         * （例如 Activity 重建的间隙——旋转、切深色；那时状态照常更新，只是那一条 Snackbar 不出现）。
         * 不加重放：重进页面会把旧提示再放一遍。本页的提示都由 Route 内的交互触发、收集方随 Route 常驻。
         */
        const val NOTICE_BUFFER: Int = 8

        fun factory(app: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.AndroidViewModelFactory(app) {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DeckBuilderViewModel(app) as T
            }
    }
}
