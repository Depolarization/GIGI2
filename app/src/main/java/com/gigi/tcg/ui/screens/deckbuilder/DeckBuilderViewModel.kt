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
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckImportResult
import com.gigi.tcg.domain.deck.actionCount
import com.gigi.tcg.domain.deck.maxCopiesOf
import com.gigi.tcg.domain.deck.reconcileActions
import com.gigi.tcg.domain.deck.removeAllOfAction
import com.gigi.tcg.domain.deck.removeOneAction
import com.gigi.tcg.domain.deck.sortActionIdsForShare
import com.gigi.tcg.domain.deck.toggleAction
import com.gigi.tcg.domain.deck.toggleRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 卡池分段（V58）：角色池 / 行动牌池 */
internal enum class PoolTab { Roles, Actions }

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
    // ---- V58 卡池 ----
    val poolTab: PoolTab = PoolTab.Roles,
    /** 角色池全量（服务端 roles 的 148 个角色） */
    val rolePool: List<DeckCard> = emptyList(),
    /** 行动牌池：随草稿角色组合变化（天赋 / 共鸣只对该组合返回） */
    val actionPool: List<DeckCard> = emptyList(),
    val poolLoading: Boolean = false,
    val poolFailed: Boolean = false,
    /** 目录来自过期缓存（网络失败回落）：界面给一行「可能不是最新」 */
    val poolStale: Boolean = false,
    /** 角色目录的 stale 单独记：重取行动牌时只会更新行动牌那一路，不能把角色侧的提示抹掉 */
    val roleStale: Boolean = false,
    // 筛选（null = 不限）：角色池只有元素；行动牌池有类型 / 标签 / 花费，三条件 AND
    val elementFilter: Int? = null,
    val typeFilter: Int? = null,
    val tagFilter: Int? = null,
    val costFilter: Int? = null,
) {
    val isBlank: Boolean get() = !hasCards(draft)

    /** V59：能否产出（生成分享码 / 导出卡组图）——3 角色 + 30 张 + 每种不超上限 */
    val canProduce: Boolean get() = canProduceDeck(draft, cards)
}

/** 一次性提示：只带语义，文案由 UI 层按当前语言取 */
internal sealed interface DeckNotice {
    /** 导入成功；[filterType] 非 FT_DEFAULT 表示服务端剔除过卡牌 */
    data class Imported(val filterType: String?) : DeckNotice

    /** 导入被拒：[invalid] = true 表示码能解出内容但不是合法牌组，false 表示无法识别 */
    data class ImportRejected(val invalid: Boolean) : DeckNotice

    data class Failed(val throwable: Throwable) : DeckNotice

    data object Cleared : DeckNotice

    /** 角色已满 3 个时点了未选中的角色 */
    data object RoleLimitReached : DeckNotice

    /** 行动牌已满 30 张时点了未选中的牌 */
    data object ActionLimitReached : DeckNotice

    /** 角色组合变化后按服务端可选项剔除了 [count] 张（天赋 / 共鸣不再适用） */
    data class RemovedAfterRoleChange(val count: Int) : DeckNotice

    /** V59：分享码生成成功（UI 复制到剪贴板并给「分享」action） */
    data class CodeReady(val code: String) : DeckNotice
}

internal class DeckBuilderViewModel(app: Application) : AndroidViewModel(app) {
    private val container: AppContainer = (app as GigiApp).container

    /** 草稿落盘的串行锁（见 [setDraft]） */
    private val persistMutex = Mutex()

    /**
     * 卡池请求代次：每次 [loadCatalog] / [reloadActionsForRoles] 都推进。
     * 请求返回时若代次已不是最新 ⇒ 角色组合在途中又变了，**整份结果丢弃**（否则旧组合的行动牌会覆盖新组合的池子）。
     */
    private var poolGeneration = 0L

    private val _uiState = MutableStateFlow(DeckBuilderUiState())
    val uiState: StateFlow<DeckBuilderUiState> = _uiState.asStateFlow()

    private val _notices = MutableSharedFlow<DeckNotice>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<DeckNotice> = _notices.asSharedFlow()

    init {
        // 草稿只存 id：恢复后要再用目录资料把卡面补全；卡池（V58）无论有无草稿都要加载
        viewModelScope.launch {
            val draft = withContext(Dispatchers.IO) { container.deckDraftStore.load() }
            if (hasCards(draft)) _uiState.update { it.copy(draft = draft) }
            loadCatalog()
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
                        // 导入通常换掉了角色组合 ⇒ 行动牌池要按新组合重取（否则卡池里没有这套角色的天赋 / 共鸣）。
                        // 剔除照做，但不再额外提示：一条导入 Snackbar 就够了（notifyRemoval = false）。
                        reloadActionsForRoles(result.draft.roleIds, notifyRemoval = false)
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
        // 角色清空 ⇒ 行动牌池回到「无角色过滤」的全量通用牌
        reloadActionsForRoles(emptyList())
        _notices.tryEmit(DeckNotice.Cleared)
    }

    fun retryResolveCards() {
        if (!_uiState.value.resolving) viewModelScope.launch { loadCatalog(force = true) }
    }

    // ---- V58 卡池：分段 / 筛选 / 选牌 / 移除 ----

    fun selectTab(tab: PoolTab) = _uiState.update { it.copy(poolTab = tab) }

    /** 筛选一律先回落分段：元素只作用于角色池，类型 / 标签 / 花费只作用于行动牌池 */
    fun setElementFilter(elementId: Int?) = _uiState.update { it.copy(elementFilter = elementId) }

    fun setTypeFilter(typeId: Int?) = _uiState.update { it.copy(typeFilter = typeId) }

    fun setTagFilter(tagId: Int?) = _uiState.update { it.copy(tagFilter = tagId) }

    fun setCostFilter(costId: Int?) = _uiState.update { it.copy(costFilter = costId) }

    /**
     * 角色池点击：选中 / 取消。满员时点未选中的角色给提示（不静默无反应）；选满第 3 个自动切到行动牌屏。
     * 角色组合变化 ⇒ 行动牌池必须按新组合重取（天赋 / 共鸣只对该组合返回），并按新可选集合剔除草稿里不再可用的牌。
     */
    fun toggleRoleCard(roleId: Int) {
        val before = _uiState.value.draft
        val after = toggleRole(before, roleId)
        if (after == before) {
            if (before.roleIds.size >= DECK_ROLE_LIMIT) _notices.tryEmit(DeckNotice.RoleLimitReached)
            return
        }
        setDraft(after)
        if (after.roleIds.size == DECK_ROLE_LIMIT) _uiState.update { it.copy(poolTab = PoolTab.Actions) }
        reloadActionsForRoles(after.roleIds)
    }

    /** 行动牌池点击：+1；达上限再点清空；满 30 张时点未选中的牌给提示 */
    fun toggleActionCard(card: DeckCard) {
        val draft = _uiState.value.draft
        val maxed = actionCount(draft, card.id) >= maxCopiesOf(card.maxCount)
        if (!maxed && draft.actionIds.size >= DECK_ACTION_LIMIT) {
            _notices.tryEmit(DeckNotice.ActionLimitReached)
            return
        }
        val after = toggleAction(draft, card.id, card.maxCount)
        if (after != draft) setDraft(after)
    }

    /** 抽屉里长按移除一张（G7） */
    fun removeOneActionCard(actionId: Int) {
        val after = removeOneAction(_uiState.value.draft, actionId)
        if (after != _uiState.value.draft) setDraft(after)
    }

    /** 导出图页脚用的当前会话 UID（读容器镜像；未登录时为 null，导出仍可用但页脚不画 UID） */
    fun sessionUid(): String? = container.sessionUid.value

    /**
     * 导出图页脚的昵称（V59）：取本地账户索引里当前 uid 的 nickname。
     * 模板的兜底链是 昵称→UID；没有昵称时页脚会出现「UID:xxx」下一行又是 xxx（重复）。
     * 纯本地读取（SharedPreferences 内存镜像），不发请求、不碰凭据值。
     */
    fun sessionNickname(): String? {
        val uid = container.sessionUid.value ?: return null
        return container.credentialStore.accounts()
            .firstOrNull { it.uid == uid }
            ?.nickname
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * V59：生成分享码。🔴 服务端 encode 不校验，先本地 isDeckComplete 把关（按钮禁用只是第一道，
     * 这里再判一次防止状态竞态）。行动牌按 id 升序后编码 —— 官方分享码内就是升序（设计 §2.4）。
     */
    fun generateShareCode() {
        val state = _uiState.value
        if (!state.canProduce || state.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val code = container.cardsquareRepository.encodeCode(
                    roleIds = state.draft.roleIds,
                    actionIds = sortActionIdsForShare(state.draft.actionIds),
                )
                _notices.tryEmit(DeckNotice.CodeReady(code))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                _notices.tryEmit(DeckNotice.Failed(e))
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    /** 抽屉里张数角标点掉整叠（G7） */
    fun removeAllActionCards(actionId: Int) {
        val after = removeAllOfAction(_uiState.value.draft, actionId)
        if (after != _uiState.value.draft) setDraft(after)
    }

    /**
     * 目录加载（角色全量 + 当前组合的行动牌）：卡池与草稿卡面共用同一份结果。
     * 目录是公开数据：失败不升级成页面错误态 —— 卡池给「加载失败 + 重试」，草稿里缺资料的牌按「未知卡牌」占位。
     */
    private suspend fun loadCatalog(force: Boolean = false) {
        val generation = ++poolGeneration
        _uiState.update { it.copy(poolLoading = true, resolving = true, poolFailed = false, resolveFailed = false) }
        try {
            // 两步串行、各取各的先并入：第二步失败时角色牌至少已有卡面，不至于整副牌都是「未知卡牌」
            val roles = container.cardsquareRepository.roles(force)
            // 🔴 角色目录与代次无关：即便角色在途中变了（本次 actions 会作废），角色全量目录也必须并入，
            // 否则先发起的 loadCatalog 被后发的 reload 顶掉时，角色池会永久为空（静态验收 Y4）。
            val roleCards = roles.data.roles.orEmpty().mapNotNull { it.toDeckCard() }
            mergeCards(roleCards)
            _uiState.update { it.copy(rolePool = roleCards, roleStale = roles.stale) }
            val requested = _uiState.value.draft.roleIds
            val actions = container.cardsquareRepository.actionCards(requested, force)
            // 请求在途时用户改了角色 ⇒ 丢弃本次 actions（新的 reload 会写正确的池子并复位 resolving）
            if (generation != poolGeneration) return
            val actionCards = actions.data.actions.orEmpty().mapNotNull { it.toDeckCard() }
            mergeCards(actionCards)
            _uiState.update {
                it.copy(
                    actionPool = actionCards,
                    poolStale = it.roleStale || actions.stale,
                    poolLoading = false,
                    resolving = false,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            if (generation != poolGeneration) return
            _uiState.update { it.copy(poolLoading = false, resolving = false, poolFailed = true, resolveFailed = true) }
        }
    }

    /**
     * 角色组合变化后重取行动牌池，并按新可选集合剔除草稿里不再可用的牌（设计 §6.3，照官方 initSelectedActionCards）。
     * 🔴 用 [poolGeneration] 防旧结果覆盖：请求期间角色又变了 ⇒ 整份结果丢弃。
     * [notifyRemoval] 为 false 时只剔除不提示（导入路径自己已有 Snackbar，避免一次操作两条提示）。
     */
    private fun reloadActionsForRoles(requestedRoleIds: List<Int>, notifyRemoval: Boolean = true) {
        val generation = ++poolGeneration
        viewModelScope.launch {
            _uiState.update { it.copy(poolLoading = true, poolFailed = false) }
            try {
                val catalog = container.cardsquareRepository.actionCards(requestedRoleIds)
                if (generation != poolGeneration) return@launch
                val actionCards = catalog.data.actions.orEmpty().mapNotNull { it.toDeckCard() }
                mergeCards(actionCards)
                val selectable = actionCards.mapTo(mutableSetOf()) { it.id }
                val current = _uiState.value.draft
                val reconciled = reconcileActions(current, selectable)
                val removed = current.actionIds.size - reconciled.actionIds.size
                if (reconciled != current) setDraft(reconciled)
                if (removed > 0 && notifyRemoval) _notices.tryEmit(DeckNotice.RemovedAfterRoleChange(removed))
                _uiState.update {
                    it.copy(
                        actionPool = actionCards,
                        poolStale = it.roleStale || catalog.stale,
                        poolLoading = false,
                        // 🔴 必须一起复位：先发起的 loadCatalog 会因代次作废而提前 return，谁也不再负责关掉它，
                        // 否则抽屉进度条永久转、retryResolveCards（判 !resolving）永久失效（静态验收 R2）
                        resolving = false,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                if (generation != poolGeneration) return@launch
                // 旧组合的池子仍留在界面上（有牌可点），但必须让玩家知道这次刷新失败了并能重试
                _uiState.update { it.copy(poolLoading = false, resolving = false, poolFailed = true) }
            }
        }
    }

    private fun mergeCards(incoming: List<DeckCard>) {
        _uiState.update { it.copy(cards = it.cards + incoming.associateBy { deckCard -> deckCard.id }) }
    }

    /**
     * 草稿每次变化即落盘：中途被系统回收也不丢（小文件，IO 线程写）。
     * 🔴 V58 起选牌会高频触发 ⇒ 用一把 [persistMutex] 串行化：并发写同一份 SharedPreferences 既可能乱序
     * （后发先至把旧草稿盖上去），也让「最终状态」变得不确定。锁内再套 [NonCancellable]：
     * 视图销毁导致协程被取消时，已开始的这一次写仍会完成（否则最后一次点击会白丢）。
     * ⚠ 协程若在启动前就被取消，这次写会跳过 —— 此时磁盘上是更早的一次草稿，属可接受的最小损失。
     */
    private fun setDraft(draft: DeckDraft) {
        _uiState.update { it.copy(draft = draft) }
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                withContext(NonCancellable) { container.deckDraftStore.save(draft) }
            }
        }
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
