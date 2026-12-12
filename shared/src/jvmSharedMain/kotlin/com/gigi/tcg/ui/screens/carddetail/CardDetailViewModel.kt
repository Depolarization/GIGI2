// 卡牌详情页状态机（V3 全屏页）：由 CardCoverViewModel 迁移而来。
// 与旧版的差异（报告 §5/§7/§8.5）：
// ① 没有 format / selectFormat —— 格式选择收进下载对话框，页面不再有格式态；
// ② 解析结果缓存上移到容器 cardDetailCache（页面 VM 随回退栈销毁）；
// ③ 下载按「资源」而不是「当前格式」：卡面 / 技能图标共用一条保存链路。
// 默认页不在这里：页签由 CardDetailScreen 的 resolveInitialPage + CardDetailTabMemory 决定。
//
// P1-3b：本 VM 迁入 :shared，只认 GigiContainer 的端口/模型（落盘端口 imageSaver、repo 端口、
// cardDetailCache、json、activeAccountUid），不再持有 Application。工厂留在 :app。

package com.gigi.tcg.ui.screens.carddetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.di.announcesSuccess
import com.gigi.tcg.domain.CardDetail
import com.gigi.tcg.domain.CardDetailParser
import com.gigi.tcg.domain.Throttle
import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.apiErrorTextLocalized
import com.gigi.tcg.i18n.apiLangParam
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface CardDetailUiState {
    data object Loading : CardDetailUiState

    data class Content(val detail: CardDetail) : CardDetailUiState

    data class Error(val message: String) : CardDetailUiState
}

class CardDetailViewModel(
    private val container: GigiContainer,
    private val contentId: Long,
) : ViewModel() {

    private val downloadThrottle = Throttle(DOWNLOAD_THROTTLE_MS)

    private val _uiState = MutableStateFlow<CardDetailUiState>(CardDetailUiState.Loading)
    val uiState: StateFlow<CardDetailUiState> = _uiState.asStateFlow()

    /** 保存中：对话框 positive 置灰，避免重复点击（报告 §7.2） */
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private var generation = 0
    private var loadJob: Job? = null
    private var downloadJob: Job? = null

    init {
        load()
    }

    /** ErrorState 重试：缓存优先，未命中重新请求 */
    fun retry() {
        load()
    }

    /**
     * 保存当前选中的资源。对话框保持打开直到成功（失败让用户看到错误并重试）。
     * 名称规则与旧版一致：卡面用卡名；技能图标用技能名（图标 URL 反查技能）。
     * P2-4：桌面用户取消文件对话框（[com.gigi.tcg.di.ImageSaveResult.Cancelled]）同样保持对话框打开，
     * 且不 toast、不回调 [onSaved] —— 取消 = 没发生。
     */
    fun download(option: DownloadOption, show: (String) -> Unit, onSaved: () -> Unit = {}) {
        val detail = (_uiState.value as? CardDetailUiState.Content)?.detail ?: return
        if (_saving.value || !downloadThrottle()) return
        _saving.value = true
        downloadJob = viewModelScope.launch {
            try {
                val name = when (option.dir) {
                    DownloadDir.AlbumRoot -> detail.info.name
                    DownloadDir.SkillIcon -> (
                        detail.skills + detail.autoChess?.skills.orEmpty()
                    ).firstOrNull { it.iconUrl == option.url }?.name
                }?.takeIf { it.isNotBlank() } ?: TextKeys.text(TextKeys.COVER_TITLE_FALLBACK)
                val result = container.imageSaver.saveImage(
                    url = option.url,
                    name = name,
                    extension = option.extension,
                    mimeType = option.mimeType,
                    subDir = when (option.dir) {
                        DownloadDir.AlbumRoot -> null
                        DownloadDir.SkillIcon -> TextKeys.text(TextKeys.EXPORT_DIR_SKILL_ICON)
                    },
                    accountUid = when (option.dir) {
                        DownloadDir.AlbumRoot -> null
                        DownloadDir.SkillIcon -> container.activeAccountUid.value
                    },
                )
                // P2-4：桌面用户取消文件对话框 ⇒ 完全静默（不 toast、不 dismiss、saving 由 finally 复位）。
                // Android 无取消态，恒为 Saved ⇒ 文案与行为与 P2 前逐字相同（含 Saved(null) 的「已保存」）。
                if (result.announcesSuccess) {
                    show(TextKeys.text(TextKeys.TOAST_SAVED_TO_ALBUM))
                    onSaved()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                show(e.message ?: TextKeys.text(TextKeys.TOAST_SAVE_FAILED))
            } finally {
                _saving.value = false
            }
        }
    }

    /**
     * 取详情：LRU（容器级，key 含 lang）命中即出内容，不进 Loading；
     * 未命中走 repository（其内层仍有 1s 详情节流）。
     */
    private fun load() {
        val gen = ++generation
        val cacheKey = "${LocaleStrings.currentLanguage().apiLangParam()}:$contentId"
        container.cardDetailCache.get(cacheKey)?.let { cached ->
            _uiState.value = CardDetailUiState.Content(cached)
            return
        }
        _uiState.value = CardDetailUiState.Loading
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val detail = CardDetailParser.parse(
                    container.json,
                    container.repo.fetchCardDetail(contentId.toInt()),
                )
                if (gen != generation) return@launch
                if (detail == null) {
                    _uiState.value = CardDetailUiState.Error(
                        TextKeys.text(TextKeys.ERROR_COVER_PARSE_FAILED),
                    )
                } else {
                    container.cardDetailCache.put(cacheKey, detail)
                    _uiState.value = CardDetailUiState.Content(detail)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) {
                    // retcode/网络归因集中在数据层，本层经 apiErrorTextLocalized 转文案（设计红线 2）
                    _uiState.value = CardDetailUiState.Error(apiErrorTextLocalized(e))
                }
            }
        }
    }

    companion object {
        /** 对齐 web createThrottle(1000) */
        private const val DOWNLOAD_THROTTLE_MS: Long = 1000L
    }
}
