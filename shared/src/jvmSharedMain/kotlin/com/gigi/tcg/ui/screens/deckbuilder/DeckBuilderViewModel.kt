// 组牌器 ViewModel（V57）：草稿 + 已知卡牌资料 + 一次性提示。
// 模式照 MyViewModel：容器注入 + 页面级 VM，owner 是本路由的 NavBackStackEntry
// （跳去卡牌详情再返回是同一个返回栈条目 ⇒ 草稿与滚动位置不丢；进程被杀则从 DeckDraftStore 恢复）。
// 状态用单个 data class：本页字段互相联动（导入 → 草稿与卡牌资料同时变），整体替换最不容易漏。
// 一次性提示走 SharedFlow：Toast 是「最新一条顶掉上一条」语义（见 ToastController），不适合放进状态。

package com.gigi.tcg.ui.screens.deckbuilder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.DeckDraft
import com.gigi.tcg.domain.deck.DeckHistory
import com.gigi.tcg.domain.deck.DeckImportInvalid
import com.gigi.tcg.domain.deck.DeckImportResult
import com.gigi.tcg.domain.deck.ImportCard
import com.gigi.tcg.domain.deck.actionCount
import com.gigi.tcg.domain.deck.convert.canProduceDeck
import com.gigi.tcg.domain.deck.convert.isUnrecognizedCodeError
import com.gigi.tcg.domain.deck.convert.normalizeShareCode
import com.gigi.tcg.domain.deck.convert.toImportOutcome
import com.gigi.tcg.domain.deck.cycleAction
import com.gigi.tcg.domain.deck.importDeck
import com.gigi.tcg.domain.deck.image.DeckImageRecognitionResult
import com.gigi.tcg.domain.deck.reconcileActions
import com.gigi.tcg.domain.deck.removeAllOfAction
import com.gigi.tcg.domain.deck.removeOneAction
import com.gigi.tcg.domain.deck.sortActionIdsForShare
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
enum class PoolTab { Roles, Actions }

data class DeckBuilderUiState(
    val draft: DeckDraft = DeckDraft(),
    /** 已知卡牌资料：roles / actions / decode 响应的并集，键是卡牌 id */
    val cards: Map<Int, DeckCard> = emptyMap(),
    /** V72：胜冠战绩注入的只读态；所有编辑入口在 VM 层直接拒绝 */
    val readOnly: Boolean = false,
    /** 分享码解码 / 图片识别在途 */
    val busy: Boolean = false,
    /** 图片导入在途（组牌器顶部横向加载条据此显示） */
    val imageImporting: Boolean = false,
    /** 草稿恢复后补卡面资料在途 */
    val resolving: Boolean = false,
    /** 卡面资料没拿全（目录请求失败）：抽屉里给重试 */
    val resolveFailed: Boolean = false,
    // ---- V58 卡池 ----
    val poolTab: PoolTab = PoolTab.Roles,
    /** 角色池全量（服务端 roles 的 148 个角色） */
    val rolePool: List<DeckCard> = emptyList(),
    /** P2：角色牌名 → 图鉴 content id（角色接口没有 wiki_url，长按详情按名称兜底） */
    val roleWikiIndex: Map<String, Long> = emptyMap(),
    /** V61：图鉴列表原始下标（0 = 最新）与角色武器 / 阵营，默认排序与筛选都用它 */
    val roleWikiRank: Map<String, Int> = emptyMap(),
    val actionWikiRank: Map<String, Int> = emptyMap(),
    val roleWikiMeta: Map<String, RoleWikiMeta> = emptyMap(),
    /** 行动牌池：随草稿角色组合变化（天赋 / 共鸣只对该组合返回） */
    val actionPool: List<DeckCard> = emptyList(),
    val poolLoading: Boolean = false,
    val poolFailed: Boolean = false,
    /** 目录来自过期缓存（网络失败回落）：界面给一行「可能不是最新」 */
    val poolStale: Boolean = false,
    /** 角色目录的 stale 单独记：重取行动牌时只会更新行动牌那一路，不能把角色侧的提示抹掉 */
    val roleStale: Boolean = false,
    // 筛选（空集合 = 该维度不限）：同一维度 OR、跨维度 AND；两个 Tab 的「仅看已选」分开
    val elementFilters: Set<Int> = emptySet(),
    val weaponFilters: Set<String> = emptySet(),
    val campFilters: Set<String> = emptySet(),
    val typeFilters: Set<Int> = emptySet(),
    val tagFilters: Set<Int> = emptySet(),
    val costFilters: Set<Int> = emptySet(),
    val roleOnlySelected: Boolean = false,
    val actionOnlySelected: Boolean = false,
    // V61 卡池搜索 / 排序：搜索只匹配牌名；两个 Tab 都有默认 / 首字母两档排序
    val roleQuery: String = "",
    val actionQuery: String = "",
    val roleSort: DeckSort = DeckSort.Default,
    val actionSort: DeckSort = DeckSort.Default,
    // V61 草稿历史（内存）：只有玩家编辑才入栈，角色变更后的服务端剔除不单独成步
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** 角色组合变化后剔除的行动牌数量：抽屉里给一行说明，不弹 Snackbar */
    val autoRemovedCount: Int = 0,
) {
    val isBlank: Boolean get() = !hasCards(draft)

    /** V59：能否产出（生成分享码 / 导出卡组图）——3 角色 + 30 张 + 每种不超上限 */
    val canProduce: Boolean get() = canProduceDeck(draft, cards)

    /**
     * 导出**图片**的门槛（2026-12-15 用户口径）：只要草稿里至少有 1 张牌就行，
     * 不满 3 角色 / 30 行动也允许导出（缺的格子画虚线占位，见 `DeckImageLayout.emptySlots`）。
     * 与 [canProduce] 分开：分享码仍要求满编合法卡组（服务端不认半成品）。
     *
     * 🔴 目录在途（[resolving]）时禁止导出：冷启动目录异步解析，此时快照的 `cards` 映射尚未合并
     * 到行动牌资料，按空 URL 渲染会整副牌落到占位背图（真机冷启动复现：角色目录走磁盘先到、
     * 按角色组合的行动牌池后到，早导出的行动牌全空 URL）。解析失败（终端态，[resolving]=false）
     * 仍允许按「未知卡牌」占位导出，抽屉另有重试入口。
     */
    val canExportImage: Boolean get() = hasCards(draft) && !resolving

    /** 生成分享码的门槛：与 [canProduce] 同义，语义化别名让调用点读得懂「为什么禁用」 */
    val canProduceCode: Boolean get() = canProduce

    val hasRoleFilter: Boolean
        get() = elementFilters.isNotEmpty() || weaponFilters.isNotEmpty() || campFilters.isNotEmpty() || roleOnlySelected

    val hasActionFilter: Boolean
        get() = typeFilters.isNotEmpty() || tagFilters.isNotEmpty() || costFilters.isNotEmpty() || actionOnlySelected
}

/** 一次性提示：只带语义，文案由 UI 层按当前语言取 */
sealed interface DeckNotice {
    /** 导入成功；[filterType] 非 FT_DEFAULT 表示服务端剔除过卡牌，V61 起不再弹出任何文案 */
    data class Imported(
        val filterType: String?,
        val removedNames: List<String> = emptyList(),
        val removedCount: Int = 0,
    ) : DeckNotice

    /** 导入被拒：[reason] = null 表示无法识别；否则是本地牌组校验的具体原因 */
    data class ImportRejected(val reason: DeckImportInvalid? = null) : DeckNotice

    /** 图片导入成功（已写入组牌器草稿）；UI 只给简洁成功提示 */
    data object ImageImported : DeckNotice

    /** 图片导入失败（无法读取 / 未检出卡组 / 官方目录同步失败 / 牌组合法性校验不通过） */
    data object ImageImportFailed : DeckNotice

    data class Failed(val throwable: Throwable) : DeckNotice

    /** V59：分享码生成成功（UI 打开分享码面板，复制 / 分享都在面板里做） */
    data class CodeReady(val code: String) : DeckNotice
}

/** 多选筛选 chip 的 toggle：在集合里就移除，不在就加入 */
private fun <T> Set<T>.toggled(value: T): Set<T> = if (value in this) this - value else this + value

class DeckBuilderViewModel(
    private val container: GigiContainer,
    private val readOnlySeed: ReadOnlyDeckSeed? = null,
) : ViewModel() {

    private val readOnly: Boolean get() = readOnlySeed != null

    /** 草稿落盘的串行锁（见 [setDraft]） */
    private val persistMutex = Mutex()

    /**
     * 卡池请求代次：每次 [loadCatalog] / [reloadActionsForRoles] 都推进。
     * 请求返回时若代次已不是最新 ⇒ 角色组合在途中又变了，**整份结果丢弃**（否则旧组合的行动牌会覆盖新组合的池子）。
     */
    private var poolGeneration = 0L

    /** V61：草稿撤销 / 重做只存内存；自动剔除不单独入栈 */
    private val history = DeckHistory()

    /** 当前处于「2→1→0」下降段的行动牌 id；只用于卡池点击循环，不落盘 */
    private val cycleDescending = mutableSetOf<Int>()

    /** 分享码缓存：(roleIds, sortedActionIds) → code；同一份牌组重复点「分享码」不再打网络 */
    private var cachedShareCode: Pair<String, String>? = null

    /** 初始草稿恢复是否已完成（图码互转 handoff 必须在恢复完成后再应用，否则会被异步恢复覆盖） */
    private var initialRestoreDone = false

    /** 恢复完成前收到的 handoff（待恢复结束后应用） */
    private var pendingHandoff: DeckBuilderHandoff? = null

    private val _uiState = MutableStateFlow(DeckBuilderUiState())
    val uiState: StateFlow<DeckBuilderUiState> = _uiState.asStateFlow()

    private val _notices = MutableSharedFlow<DeckNotice>(extraBufferCapacity = NOTICE_BUFFER)
    val notices: SharedFlow<DeckNotice> = _notices.asSharedFlow()

    init {
        val seed = readOnlySeed
        if (seed != null) {
            // 只读：直接从战绩注入，不读 DeckDraftStore、不持久化。
            // 卡池仍要加载：标准组牌器的搜索 / 筛选 / 排序与卡面详情都依赖目录；
            // loadCatalog 只 merge 卡面，不会回写草稿。
            _uiState.update {
                it.copy(
                    draft = seed.draft,
                    cards = seed.cards,
                    readOnly = true,
                    canUndo = false,
                    canRedo = false,
                )
            }
            viewModelScope.launch { loadRoleWikiIndex() }
            viewModelScope.launch { loadCatalog() }
        } else {
            // 草稿只存 id：恢复后要再用目录资料把卡面补全；卡池（V58）无论有无草稿都要加载
            viewModelScope.launch {
                val draft = withContext(Dispatchers.IO) { container.deckDraftStore.load() }
                if (hasCards(draft)) _uiState.update { it.copy(draft = draft) }
                initialRestoreDone = true
                pendingHandoff?.let { pending ->
                    pendingHandoff = null
                    applyHandoffNow(pending)
                }
                loadCatalog()
            }
            // 图鉴索引与卡池并行：失败只意味着角色牌没有详情入口，不影响组牌
            viewModelScope.launch { loadRoleWikiIndex() }
        }
    }

    /** 公开图鉴频道树 → 名称索引 + 推出顺序 + 武器 / 阵营；失败只影响详情入口与默认排序的精度 */
    private suspend fun loadRoleWikiIndex() {
        try {
            val wiki = container.repo.fetchCardWikiListCached()
            val index = buildWikiIndex(wiki.list.orEmpty())
            if (index.nameToContentId.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        roleWikiIndex = index.nameToContentId,
                        roleWikiRank = index.roleRank,
                        actionWikiRank = index.actionRank,
                        roleWikiMeta = index.roleMeta,
                    )
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 公开数据，失败不提示
        }
    }

    /** 导入分享码：解码 → 本地合法性校验 → 覆盖草稿并落盘 */
    fun importCode(rawCode: String) {
        if (readOnly) return
        val code = normalizeShareCode(rawCode) ?: return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val outcome = toImportOutcome(container.cardsquare.decodeCode(code))
                when (val result = outcome.result) {
                    is DeckImportResult.Ok -> {
                        mergeCards(outcome.cards)
                        setDraft(result.draft)
                        // decode 响应自带整套卡面资料：此前恢复草稿时留下的「资料加载失败」重试行不再成立
                        _uiState.update { it.copy(resolveFailed = false) }
                        // 导入通常换掉了角色组合 ⇒ 行动牌池要按新组合重取（否则卡池里没有这套角色的天赋 / 共鸣）。
                        reloadActionsForRoles(result.draft.roleIds, showAutoRemoved = false)
                        // V61：导入成功零提示，UI 收到后只关对话框 / 展开抽屉；剔除名单也不再展示。
                        _notices.tryEmit(DeckNotice.Imported(filterType = outcome.filterType))
                    }
                    // 68 个相同字符这类「假码」：官方 retcode=0 但返回空牌组，对玩家就是无法识别
                    DeckImportResult.NotRecognized -> _notices.tryEmit(DeckNotice.ImportRejected())
                    is DeckImportResult.Invalid -> _notices.tryEmit(DeckNotice.ImportRejected(result.reason))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                // 截短 / 乱改的码官方回 -501111：按「无法识别」提示，不落到通用接口错误
                _notices.tryEmit(
                    if (isUnrecognizedCodeError(e)) DeckNotice.ImportRejected() else DeckNotice.Failed(e),
                )
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    /**
     * 通过图片导入牌组：本地解码识别（官方目录特征索引按需同步并缓存）→ 复用 [importDeck] 校验 →
     * 与 [importCode] 相同的落盘与后处理（mergeCards / setDraft / reloadActionsForRoles）。
     * 允许不满编草稿；结果只通过 [DeckNotice.ImageImported] / [DeckNotice.ImageImportFailed] 回报。
     */
    fun importImage(bytes: ByteArray) {
        if (readOnly) return
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, imageImporting = true) }
        viewModelScope.launch {
            try {
                if (bytes.isEmpty()) {
                    _notices.tryEmit(DeckNotice.ImageImportFailed)
                    return@launch
                }
                val outcome = container.deckImageImport.recognize(bytes) {}
                when (outcome) {
                    is DeckImageRecognitionResult.Failure -> {
                        _notices.tryEmit(DeckNotice.ImageImportFailed)
                    }
                    is DeckImageRecognitionResult.Success -> {
                        val cards = outcome.roles.mapNotNull { it.role?.toDeckCard() } +
                            outcome.actions.mapNotNull { it.action?.toDeckCard() }
                        val result = importDeck(
                            roleIds = outcome.roles.map { it.id },
                            actionCards = outcome.actions.map { ImportCard(id = it.id, maxCount = it.maxCount) },
                        )
                        when (result) {
                            is DeckImportResult.Ok -> {
                                mergeCards(cards)
                                setDraft(result.draft)
                                _uiState.update { it.copy(resolveFailed = false) }
                                reloadActionsForRoles(result.draft.roleIds, showAutoRemoved = false)
                                _notices.tryEmit(DeckNotice.ImageImported)
                            }
                            is DeckImportResult.Invalid, DeckImportResult.NotRecognized ->
                                _notices.tryEmit(DeckNotice.ImageImportFailed)
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _notices.tryEmit(DeckNotice.ImageImportFailed)
            } finally {
                _uiState.update { it.copy(busy = false, imageImporting = false) }
            }
        }
    }

    fun clear() {
        if (readOnly) return
        if (_uiState.value.busy || _uiState.value.isBlank) return
        setDraft(DeckDraft())
        // 角色清空 ⇒ 行动牌池回到「无角色过滤」的全量通用牌；清空成功不再弹提示
        reloadActionsForRoles(emptyList(), showAutoRemoved = false)
    }

    /**
     * 图码互转 → 组牌器：带着当前选择（草稿）+ 卡面资料进来。
     * 初始草稿恢复还没完成时先挂起，等恢复结束后再应用（否则会被异步恢复覆盖）。
     */
    fun applyHandoff(handoff: DeckBuilderHandoff) {
        if (readOnly) return
        if (!initialRestoreDone) {
            pendingHandoff = handoff
            return
        }
        applyHandoffNow(handoff)
    }

    private fun applyHandoffNow(handoff: DeckBuilderHandoff) {
        mergeCards(handoff.cards.values.toList())
        setDraft(handoff.draft)
        _uiState.update { it.copy(resolveFailed = false) }
        reloadActionsForRoles(handoff.draft.roleIds, showAutoRemoved = false)
    }

    fun retryResolveCards() {
        if (!_uiState.value.resolving) viewModelScope.launch { loadCatalog(force = true) }
    }

    // ---- V61 卡池：分段 / 多选筛选 / 搜索 / 排序 / 选牌 / 移除 / 历史 ----

    fun selectTab(tab: PoolTab) = _uiState.update { it.copy(poolTab = tab) }

    fun toggleElementFilter(elementId: Int) =
        _uiState.update { it.copy(elementFilters = it.elementFilters.toggled(elementId)) }

    fun clearElementFilters() = _uiState.update { it.copy(elementFilters = emptySet()) }

    fun toggleWeaponFilter(weapon: String) =
        _uiState.update { it.copy(weaponFilters = it.weaponFilters.toggled(weapon)) }

    fun clearWeaponFilters() = _uiState.update { it.copy(weaponFilters = emptySet()) }

    fun toggleCampFilter(camp: String) =
        _uiState.update { it.copy(campFilters = it.campFilters.toggled(camp)) }

    fun clearCampFilters() = _uiState.update { it.copy(campFilters = emptySet()) }

    fun toggleTypeFilter(typeId: Int) =
        _uiState.update { it.copy(typeFilters = it.typeFilters.toggled(typeId)) }

    fun clearTypeFilters() = _uiState.update { it.copy(typeFilters = emptySet()) }

    fun toggleTagFilter(tagId: Int) =
        _uiState.update { it.copy(tagFilters = it.tagFilters.toggled(tagId)) }

    fun clearTagFilters() = _uiState.update { it.copy(tagFilters = emptySet()) }

    fun toggleCostFilter(costId: Int) =
        _uiState.update { it.copy(costFilters = it.costFilters.toggled(costId)) }

    fun clearCostFilters() = _uiState.update { it.copy(costFilters = emptySet()) }

    fun setRoleOnlySelected(value: Boolean) = _uiState.update { it.copy(roleOnlySelected = value) }

    fun setActionOnlySelected(value: Boolean) = _uiState.update { it.copy(actionOnlySelected = value) }

    fun setRoleQuery(query: String) = _uiState.update { it.copy(roleQuery = query) }

    fun setActionQuery(query: String) = _uiState.update { it.copy(actionQuery = query) }

    fun setRoleSort(sort: DeckSort) = _uiState.update { it.copy(roleSort = sort) }

    fun setActionSort(sort: DeckSort) = _uiState.update { it.copy(actionSort = sort) }

    /** 筛选面板的「清除」：只清当前 Tab 的筛选 + 仅看已选，不动搜索与排序 */
    fun clearFilters(tab: PoolTab) = _uiState.update {
        if (tab == PoolTab.Roles) {
            it.copy(elementFilters = emptySet(), weaponFilters = emptySet(), campFilters = emptySet(), roleOnlySelected = false)
        } else {
            it.copy(typeFilters = emptySet(), tagFilters = emptySet(), costFilters = emptySet(), actionOnlySelected = false)
        }
    }

    /** 空结果页的「清除筛选」：两池筛选全清 + 两个搜索词一起清空（回到完整池子），排序保留 */
    fun resetPoolFilters() = _uiState.update {
        it.copy(
            elementFilters = emptySet(),
            weaponFilters = emptySet(),
            campFilters = emptySet(),
            typeFilters = emptySet(),
            tagFilters = emptySet(),
            costFilters = emptySet(),
            roleOnlySelected = false,
            actionOnlySelected = false,
            roleQuery = "",
            actionQuery = "",
        )
    }

    /**
     * 角色池点击：选中 / 取消。满员时点未选中的角色给卡池内联提示（不静默无反应）；选满第 3 个**不自动切 Tab**，
     * 用户自己决定何时去看行动牌（F5）。
     * 角色组合变化 ⇒ 行动牌池必须按新组合重取（天赋 / 共鸣只对该组合返回），并按新可选集合剔除草稿里不再可用的牌。
     */
    fun toggleRoleCard(roleId: Int) {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val before = state.draft
        val after = toggleRole(before, roleId)
        if (after == before) {
            // 满编后点未选角色：静默 no-op；卡面淡化/长按详情仍在
            return
        }
        setDraft(after)
        reloadActionsForRoles(after.roleIds)
    }

    /**
     * 行动牌池点击：0→1→2→1→0。满 30 张时未选中的牌只给内联提示；已选中的牌仍可先减。
     * 单牌上限由 [cycleAction] 内部处理，到达上限后自动转入下降段。
     */
    fun cycleActionCard(card: DeckCard) {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val before = state.draft
        val result = cycleAction(
            draft = before,
            actionId = card.id,
            maxCount = card.maxCount,
            descending = card.id in cycleDescending,
        )
        if (result.draft == before) {
            // 满 30 后点未选行动牌：静默 no-op；卡面淡化/长按详情仍在
            return
        }
        setDraft(result.draft)
        if (result.descending) cycleDescending.add(card.id) else cycleDescending.remove(card.id)
    }

    /** 抽屉里点卡面移除一张；历史由统一快照栈负责 */
    fun removeOneActionCard(actionId: Int) {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val after = removeOneAction(state.draft, actionId)
        if (after != state.draft) setDraft(after)
    }

    /** 抽屉里点张数角标清空整叠 */
    fun removeAllActionCards(actionId: Int) {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val count = actionCount(state.draft, actionId)
        if (count == 0) return
        setDraft(removeAllOfAction(state.draft, actionId))
    }

    /** 抽屉里点角色卡面移出角色（只减不增，避免 toggle 在已移除时反向加回） */
    fun removeRoleCard(roleId: Int) {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val before = state.draft
        if (roleId !in before.roleIds) return
        val after = before.copy(roleIds = before.roleIds.filter { it != roleId })
        setDraft(after)
        // 角色组合变了 ⇒ 重取行动牌池；自动剔除用抽屉内一行说明
        reloadActionsForRoles(after.roleIds)
    }

    fun undo() {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val previous = history.undo(state.draft) ?: return
        applyHistory(previous, rolesChanged = previous.roleIds != state.draft.roleIds)
    }

    fun redo() {
        if (readOnly) return
        val state = _uiState.value
        if (state.busy || state.resolving) return
        val next = history.redo(state.draft) ?: return
        applyHistory(next, rolesChanged = next.roleIds != state.draft.roleIds)
    }

    private fun applyHistory(snapshot: DeckDraft, rolesChanged: Boolean) {
        cycleDescending.clear()
        _uiState.update {
            it.copy(
                draft = snapshot,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                autoRemovedCount = 0,
            )
        }
        persistDraft(snapshot)
        if (rolesChanged) reloadActionsForRoles(snapshot.roleIds, showAutoRemoved = false)
    }

    /**
     * 导出快照取权威卡面资料：`cards` 并集 → 角色池 → 行动牌池，任一命中即返回。
     * 目录在途时池内可能已有牌而并集尚未合并，这条回退堵住合并窗口；查不到返回 null（不伪造 URL）。
     */
    fun catalogCard(id: Int): DeckCard? =
        _uiState.value.cards[id]
            ?: _uiState.value.rolePool.firstOrNull { it.id == id }
            ?: _uiState.value.actionPool.firstOrNull { it.id == id }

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
     * V60/P0：同一份 (roleIds, sortedActionIds) 成功过一次就缓存，重复点「分享码」不再打网络。
     */
    fun generateShareCode() {
        val state = _uiState.value
        if (!state.canProduce || state.busy) return
        val draft = state.draft
        val key = shareCacheKey(draft)
        cachedShareCode?.takeIf { it.first == key }?.let { cached ->
            _notices.tryEmit(DeckNotice.CodeReady(cached.second))
            return
        }
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val code = container.cardsquare.encodeCode(
                    roleIds = draft.roleIds,
                    actionIds = sortActionIdsForShare(draft.actionIds),
                )
                cachedShareCode = key to code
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

    /**
     * 目录加载（角色全量 + 当前组合的行动牌）：卡池与草稿卡面共用同一份结果。
     * 目录是公开数据：失败不升级成页面错误态 —— 卡池给「加载失败 + 重试」，草稿里缺资料的牌按「未知卡牌」占位。
     */
    private suspend fun loadCatalog(force: Boolean = false) {
        val generation = ++poolGeneration
        _uiState.update { it.copy(poolLoading = true, resolving = true, poolFailed = false, resolveFailed = false) }
        try {
            // 两步串行、各取各的先并入：第二步失败时角色牌至少已有卡面，不至于整副牌都是「未知卡牌」
            val roles = container.cardsquare.roles(force)
            // 🔴 角色目录与代次无关：即便角色在途中变了（本次 actions 会作废），角色全量目录也必须并入，
            // 否则先发起的 loadCatalog 被后发的 reload 顶掉时，角色池会永久为空（静态验收 Y4）。
            val roleCards = roles.data.roles.orEmpty().mapNotNull { it.toDeckCard() }
            mergeCards(roleCards)
            _uiState.update { it.copy(rolePool = roleCards, roleStale = roles.stale) }
            warmCardNames(roleCards)
            val requested = _uiState.value.draft.roleIds
            val actions = container.cardsquare.actionCards(requested, force)
            // 请求在途时用户改了角色 ⇒ 丢弃本次 actions（新的 reload 会写正确的池子并复位 resolving）
            if (generation != poolGeneration) return
            val actionCards = actions.data.actions.orEmpty().mapNotNull { it.toDeckCard() }
            mergeCards(actionCards)
            warmCardNames(actionCards)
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
     * [showAutoRemoved] 为 false 时只剔除不展示说明（导入 / 撤销路径自己已经表达了完整变化）。
     */
    private fun reloadActionsForRoles(requestedRoleIds: List<Int>, showAutoRemoved: Boolean = true) {
        val generation = ++poolGeneration
        viewModelScope.launch {
            _uiState.update { it.copy(poolLoading = true, poolFailed = false) }
            try {
                val catalog = container.cardsquare.actionCards(requestedRoleIds)
                if (generation != poolGeneration) return@launch
                val actionCards = catalog.data.actions.orEmpty().mapNotNull { it.toDeckCard() }
                mergeCards(actionCards)
                warmCardNames(actionCards)
                val selectable = actionCards.mapTo(mutableSetOf()) { it.id }
                val current = _uiState.value.draft
                val reconciled = reconcileActions(current, selectable)
                val removed = current.actionIds.size - reconciled.actionIds.size
                if (reconciled != current) {
                    setDraft(reconciled, recordHistory = false, clearAutoRemoved = false)
                }
                if (removed > 0 && showAutoRemoved) {
                    _uiState.update { it.copy(autoRemovedCount = removed) }
                }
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
     * 拼音键预热（V67）：卡池数据到齐就在后台把每个名字的拼音键算好。
     * 否则首次切「首字母」排序、或首次在搜索框输入拼音时，要在主线程上现算几百个名字（K30 上约 100ms+），
     * 表现就是「一切换就卡一下」。
     */
    private fun warmCardNames(cards: List<DeckCard>) {
        if (cards.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            cards.forEach { cardNameKeys(it.name) }
        }
    }

    /** 分享码缓存的 key：角色顺序 + 分享码内行动牌顺序（升序），与 encode 入参一致 */
    private fun shareCacheKey(draft: DeckDraft): String =
        draft.roleIds.joinToString(",") + "|" + sortActionIdsForShare(draft.actionIds).joinToString(",")

    /**
     * 草稿变更入口：默认记一步历史、清空行动牌循环的下降方向与内联提示；
     * 服务端剔除 / 撤销重做回放用 recordHistory = false，避免把同一次角色变更拆成两步。
     */
    private fun setDraft(
        draft: DeckDraft,
        recordHistory: Boolean = true,
        clearAutoRemoved: Boolean = true,
    ) {
        if (readOnly) return
        val current = _uiState.value.draft
        if (draft == current) return
        if (recordHistory) history.record(current)
        cycleDescending.clear()
        _uiState.update {
            it.copy(
                draft = draft,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                autoRemovedCount = if (clearAutoRemoved) 0 else it.autoRemovedCount,
            )
        }
        persistDraft(draft)
    }

    /** 草稿落盘（串行 + NonCancellable，见上方说明） */
    private fun persistDraft(draft: DeckDraft) {
        if (readOnly) return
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

        // P1-3b：Android 工厂已随 Application 依赖移回 :app（DeckBuilderViewModelFactories.kt）。
    }
}
