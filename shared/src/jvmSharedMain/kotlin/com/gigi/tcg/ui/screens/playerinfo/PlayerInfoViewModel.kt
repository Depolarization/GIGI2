// 玩家信息页 ViewModel（GIGI2 #2，2026-12-18）。
//
// 与旧弹窗 VM 的差别（都是页面化带来的，不是随手重构）：
// 1) **两个源并行**：A(others home) 与 B(gcg/basicInfo) 不同主机、都不打 TAG_DETAIL 节流，
//    各自落地自己的 SourceState，先到先渲染；单源失败只降级自己的分区（supervisorScope）。
// 2) **缓存/节流下沉仓库**：旧 VM 的 1s 节流 + 5min 进程缓存是为了「浮层反复开关」；
//    页面一次进入只请求一次，缓存键含 viewer+target+server 由 GigiRepository 负责。
// 3) **错误不吞**：B 的 10102/1008 要分流成 Private/NotFound，不能像统计页那样折成 null。
// 4) **刷新不清空旧内容**：force 只置 refreshing，旧 Ready 保留到新结果落地（避免整页闪骨架）。
package com.gigi.tcg.ui.screens.playerinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.API_ERROR_KIND_RETCODE
import com.gigi.tcg.data.api.ApiError
import com.gigi.tcg.data.model.GcgBasicInfoData
import com.gigi.tcg.data.model.OtherHomePageData
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.domain.CardCatalog
import com.gigi.tcg.domain.PlayerProfile
import com.gigi.tcg.domain.SourceState
import com.gigi.tcg.domain.buildCardCatalog
import com.gigi.tcg.domain.buildPlayerProfile
import com.gigi.tcg.domain.buildWikiCardNameIndex
import com.gigi.tcg.i18n.apiErrorTextLocalized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** B 源「玩家未公开七圣资料」的 retcode（实测文案 Data is not public for the user） */
private const val RETCODE_PRIVATE = 10102

/** B 源「角色不存在」 */
private const val RETCODE_NOT_FOUND = 1008



data class PlayerInfoUiState(
    val uid: String,
    val entryAvatar: String? = null,
    /** Cookie 归属（判「本人」用）；未登录为 null */
    val viewerUid: String? = null,
    val home: SourceState<OtherHomePageData> = SourceState.Loading,
    val gcg: SourceState<GcgBasicInfoData> = SourceState.Loading,
    val refreshing: Boolean = false,
) {
    /** 合并视图不存两份：每次从两源派生（纯函数，见 domain/PlayerProfile.kt） */
    val profile: PlayerProfile
        get() = buildPlayerProfile(uid = uid, viewerUid = viewerUid, home = home, gcg = gcg)
}

class PlayerInfoViewModel(
    private val container: GigiContainer,
    private val uid: String,
    entryAvatar: String?,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlayerInfoUiState(
            uid = uid,
            entryAvatar = entryAvatar,
            viewerUid = container.sessionUid.value,
        ),
    )
    val uiState: StateFlow<PlayerInfoUiState> = _uiState.asStateFlow()

    /**
     * 展示角色/荣誉角色 → 卡牌详情：接口只给角色名，contentId 回查图鉴索引（1h 缓存）。
     * 与旧弹窗同一口径：索引只建一次，失败静默（点不动的胶囊好过弹错误）。
     */
    private val _openCardId = MutableStateFlow<Long?>(null)
    val openCardId: StateFlow<Long?> = _openCardId.asStateFlow()
    private var cardNameIndex: Map<String, Long>? = null
    private var cardNameIndexJob: Job? = null

    /**
     * 展示角色格的卡面/手牌名解析目录（卡牌广场公开目录；失败静默 ⇒ 页面仍按已有信息展示）。
     * 合并规则见 domain/PlayerShowcase.kt。
     */
    private val _cardCatalog = MutableStateFlow(CardCatalog.EMPTY)
    val cardCatalog: StateFlow<CardCatalog> = _cardCatalog.asStateFlow()

    private var loadJob: Job? = null

    /**
     * 代数守卫：每次发起整轮加载自增；回包时代数不等 ⇒ 丢弃。
     * 快速下拉 + 重试叠加时，旧结果不会覆盖新结果。
     */
    private var generation = 0

    init {
        load()
        loadCardCatalog()
    }

    /**
     * 展示角色分区要把 covers 的 item_id 反查成手牌名、把角色名反查成卡面（与封面同一套官方卡面 CDN）：
     * 走卡牌广场公开目录（roles + actions，仓库自带 1h 内存 / 6h 磁盘缓存）。
     * ① 先取 roles（角色牌按名字就能拿到卡面），立刻发布一版目录让角色格先有图；
     * ② 等 A 源落地后按展示角色的 itemId 组合取行动牌池（含天赋/共鸣，覆盖面更全），再发布合并目录。
     * 任何一步失败都静默：页面回退到「只有名字+熟练度」或「只有封面」，不报错。
     */
    private fun loadCardCatalog() = viewModelScope.launch {
        try {
            val roles = container.cardsquare.roles().data.roles.orEmpty()
            _cardCatalog.value = buildCardCatalog(roles, emptyList())
            val settled = uiState.filter { it.home !is SourceState.Loading }.first()
            val roleNames = when (val home = settled.home) {
                is SourceState.Ready -> home.data.pageInfo?.takeIf { it.isShield != true }
                    ?.roles.orEmpty()
                    .mapNotNull { it.name?.trim()?.takeIf { name -> name.isNotEmpty() } }
                else -> emptyList()
            }
            val roleIds = roleNames.mapNotNull { name ->
                roles.firstOrNull { it.basic?.name?.trim() == name }?.basic?.itemId
            }.distinct()
            val actions = container.cardsquare.actionCards(roleIds).data.actions.orEmpty()
            _cardCatalog.value = buildCardCatalog(roles, actions)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 静默：目录只做卡面/牌名解析增强，不影响页面主数据
        }
    }

    /** 整页加载（首帧 / 下拉刷新）。[force] 只绕过缓存并点亮刷新，不清空旧内容。 */
    fun load(force: Boolean = false) = startLoad(force = force, resetBlocks = false)

    private fun startLoad(force: Boolean, resetBlocks: Boolean = false) {
        loadJob?.cancel()
        val gen = ++generation
        val viewer = container.sessionUid.value.orEmpty()
        val server = container.currentServer.value
        _uiState.update { state ->
            state.copy(
                viewerUid = viewer.ifEmpty { null },
                refreshing = force && !resetBlocks,
                home = if (resetBlocks) SourceState.Loading else state.home,
                gcg = if (resetBlocks) SourceState.Loading else state.gcg,
            )
        }
        loadJob = viewModelScope.launch {
            supervisorScope {
                launch { runHome(gen, viewer, server, force) }
                launch { runGcg(gen, viewer, server, force) }
            }
            if (gen == generation) _uiState.update { it.copy(refreshing = false) }
        }
    }

    private suspend fun runHome(gen: Int, viewer: String, server: ServerId, force: Boolean) {
        try {
            val data = container.repo.fetchPlayerHomePageCached(uid, viewer, server, force)
            if (gen == generation) _uiState.update { it.copy(home = SourceState.Ready(data)) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            if (gen != generation) return
            // 1008 是「角色不存在」而不是网络失败：交给 Overall 与 B 的 1008 合并成「未查询到玩家」，
            // 否则 A 失败 + B 1008 会被判成 Error（真机 999999999 实测踩过）
            val notFound = (e as? ApiError)?.retcode == RETCODE_NOT_FOUND
            _uiState.update {
                when {
                    notFound -> it.copy(home = SourceState.NotFound)
                    // 刷新失败：保留旧数据，静默（页面不展示任何网络错误）
                    it.home is SourceState.Ready -> it
                    else -> it.copy(home = failure(e))
                }
            }
        }
    }

    private suspend fun runGcg(gen: Int, viewer: String, server: ServerId, force: Boolean) {
        try {
            val data = container.repo.fetchPlayerGcgBasicInfo(uid, viewer, server, force)
            if (gen == generation) _uiState.update { it.copy(gcg = SourceState.Ready(data)) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            if (gen != generation) return
            val code = (e as? ApiError)?.retcode
            _uiState.update {
                // 已有 B 内容时，隐私/角色状态的变化（10102/1008）必须尊重服务端；
                // 其余（网络/限流/5003）保留旧内容，静默
                val keep = it.gcg is SourceState.Ready &&
                    code != RETCODE_PRIVATE && code != RETCODE_NOT_FOUND
                if (keep) {
                    it
                } else {
                    it.copy(
                        gcg = when (code) {
                            RETCODE_PRIVATE -> SourceState.Private
                            RETCODE_NOT_FOUND -> SourceState.NotFound
                            else -> failure(e)
                        },
                    )
                }
            }
        }
    }

    /** retcode 业务失败不可重试（10102/1008/1034/5003/10001 重试也不会变），网络/限流可重试 */
    private fun failure(e: Throwable) = SourceState.Failed(
        message = apiErrorTextLocalized(e),
        canRetry = e !is ApiError || e.kind != API_ERROR_KIND_RETCODE,
        retcode = (e as? ApiError)?.retcode,
    )

    fun requestOpenCard(name: String?) {
        val key = name?.trim()?.takeIf { it.isNotEmpty() } ?: return
        cardNameIndex?.let { index ->
            index[key]?.let { _openCardId.value = it }
            return
        }
        if (cardNameIndexJob?.isActive == true) return
        cardNameIndexJob = viewModelScope.launch {
            val index = try {
                buildWikiCardNameIndex(container.repo.fetchCardWikiListCached())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyMap()
            }
            cardNameIndex = index
            index[key]?.let { _openCardId.value = it }
        }
    }

    /** UI 完成导航后清空，保证再次点击同一角色也能触发 */
    fun consumeOpenCard() {
        _openCardId.value = null
    }

    /** 工厂在 PlayerInfoContainerFactory.kt 里挂到这个伴生对象上 */
    companion object
}