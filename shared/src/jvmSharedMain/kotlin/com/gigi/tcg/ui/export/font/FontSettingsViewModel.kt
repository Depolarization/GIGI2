// 字体设置 VM（报告 §3.9）：持有「名字即状态」三元组，负责清单拉取、下载、校验、落 prefs。
//
// 状态规则（与 §3.9 表逐项对齐）：
// - prefs 只在「两文件 sha256 均通过」之后才写 noto；下载中/失败/离线/取消/杀进程/切账户，
//   prefs 恒为 system，有效字体恒为系统；
// - 下载中允许正常导出（本 VM 不阻塞渲染层，渲染层独立按文件可用性回落系统字体）；
// - 本地字体：选文件 → 输入显示名（≤6 码点、拒绝同名）→ IO 拷贝到私有目录 → 写映射与选中；
//   拷贝失败不留半成品、不写配置；取消选择不残留任何文件。

package com.gigi.tcg.ui.export.font

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gigi.tcg.data.github.FONT_ID_NOTO_SANS_CJK_SC
import com.gigi.tcg.data.github.FONT_MANIFEST_PATH
import com.gigi.tcg.data.github.FontManifest
import com.gigi.tcg.data.github.FontManifestEntry
import com.gigi.tcg.data.github.GitHubApi
import com.gigi.tcg.data.github.entryById
import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.platform.GigiLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val TAG = "GIGI.FontSettings"

class FontSettingsViewModel(private val container: GigiContainer) : ViewModel() {

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    private val api by lazy { GitHubApi(http, container.json) }

    private val _state = MutableStateFlow(
        FontSettingState(
            prefChoice = container.uiPrefs.fontChoice(),
            installed = false,
            status = FontDownloadStatus.Idle,
            localFonts = runCatching { container.uiPrefs.localFontRecords() }.getOrDefault(emptyList()),
        ),
    )
    val state: StateFlow<FontSettingState> = _state.asStateFlow()

    private var job: Job? = null
    private var cachedEntry: FontManifestEntry? = null

    /** 待命名的本地字体字节与扩展名（选文件后、确认前留在内存；不落盘、不写配置） */
    private var pendingLocalBytes: ByteArray? = null
    private var pendingLocalExt: String? = null

    init {
        cleanupPartials()
        refresh()
    }

    /** 拉清单并复核本地已装字体；失败置 Offline，不打断页面。
     *  清单拉取与 sha256 复核都在 [kotlinx.coroutines.Dispatchers.IO]（不占主线程）。 */
    fun refresh() {
        viewModelScope.launch {
            val localRecords = withContext(Dispatchers.IO) {
                runCatching {
                    container.uiPrefs.localFontRecords().filter { localFontFileExists(it) }
                }.getOrDefault(emptyList())
            }
            val outcome: Result<Pair<FontManifestEntry?, Boolean>> = withContext(Dispatchers.IO) {
                runCatching {
                    val entry = api.fetchJsonCandidates(FONT_MANIFEST_PATH, serializer = FontManifest.serializer())
                        .firstOrNull()?.value
                        ?.entryById(FONT_ID_NOTO_SANS_CJK_SC)
                    entry to (entry != null && isInstalled(entry))
                }
            }
            outcome.onSuccess { (entry, installed) ->
                cachedEntry = entry

                if (entry == null) {
                    setState(installed = false, status = FontDownloadStatus.Offline, errorMessage = null, localFonts = localRecords)
                } else {
                    val total = entry.files.sumOf { it.size }
                    setState(
                        installed = installed,
                        status = if (installed) FontDownloadStatus.Available else FontDownloadStatus.Idle,
                        totalBytes = total,
                        errorMessage = null,
                        localFonts = localRecords,
                    )
                }
            }.onFailure { error ->
                GigiLog.w(TAG, "字体清单拉取失败：${describeError(error)}", error)
                // 错误细节只进日志；对话框按 status 显示本地化文案
                setState(
                    installed = false,
                    status = FontDownloadStatus.Offline,
                    errorMessage = null,
                    localFonts = localRecords,
                )
            }
        }
    }

    /**
     * 下载确认框打开时调用：清单尚未就绪（刚进页面 refresh 还在路上，或上次失败）则补拉一次，
     * 保证框内显示真实体积而不是「约 — MiB」。下载进行中不打扰。
     */
    fun ensureManifest() {
        if (job?.isActive == true) return
        if (state.value.totalBytes > 0L) return
        refresh()
    }

    /** 已安装时点选思源黑体：直接写 prefs；未安装交给下载确认对话框（不写 prefs） */
    fun selectNotoSans() {
        val entry = cachedEntry
        if (entry == null) return
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { isInstalled(entry) }
            if (installed) {
                container.uiPrefs.put(FONT_PREF_KEY, FontChoice.NotoSansCjkSc.prefValue())
                setState(installed = true, status = FontDownloadStatus.Available, errorMessage = null)
            }
        }
    }

    /** 下载（或重试）思源黑体；已在下载则忽略重复点击。
     *  清单拉取与二进制下载都在 IO 线程（阻塞 OkHttp 不能跑主线程：真机曾抛 NetworkOnMainThreadException）。 */
    fun requestNotoSans() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            setState(installed = false, status = FontDownloadStatus.Downloading(0), errorMessage = null)
            val entry = cachedEntry ?: withContext(Dispatchers.IO) {
                runCatching {
                    api.fetchJsonCandidates(FONT_MANIFEST_PATH, serializer = FontManifest.serializer())
                        .firstOrNull()?.value
                        ?.entryById(FONT_ID_NOTO_SANS_CJK_SC)
                }.getOrNull()
            }
            if (entry == null) {
                setState(
                    installed = false,
                    status = FontDownloadStatus.Offline,
                    errorMessage = null,
                )
                return@launch
            }
            cachedEntry = entry
            try {
                // downloadEntry 内部 withContext(Dispatchers.IO)；回调在 IO 线程，MutableStateFlow 线程安全
                downloadEntry(entry, http) { done, total ->
                    val percent = if (total <= 0L) 0 else ((done * 100L) / total).toInt().coerceIn(0, 100)
                    setState(
                        installed = false,
                        status = FontDownloadStatus.Downloading(percent),
                        totalBytes = total,
                        errorMessage = null,
                    )
                }
                // 两文件均通过校验才写 prefs
                container.uiPrefs.put(FONT_PREF_KEY, FontChoice.NotoSansCjkSc.prefValue())
                setState(installed = true, status = FontDownloadStatus.Available, errorMessage = null)
            } catch (cancel: CancellationException) {
                setState(installed = false, status = FontDownloadStatus.Cancelled, errorMessage = null)
                throw cancel
            } catch (error: Throwable) {
                GigiLog.w(TAG, "字体下载失败：${describeError(error)}", error)
                // 结构化判定（FontVerifyException 在 cause 链里）而非匹配中文文案；细节只进日志
                setState(
                    installed = false,
                    status = if (error.hasVerifyCause()) FontDownloadStatus.VerifyFailed else FontDownloadStatus.Failed,
                    errorMessage = null,
                )
            }
        }
    }

    /** 切回系统字体：直接写 prefs（系统字体无需校验），有效字体回落系统 */
    fun selectSystem() {
        container.uiPrefs.put(FONT_PREF_KEY, FontChoice.System.prefValue())
        setState(installed = false, status = FontDownloadStatus.Idle, errorMessage = null)
    }

    /** 选中一条已保存的本地字体：写 prefs；记录存在性由 refresh / 有效判定复核 */
    fun selectLocal(id: String) {
        val records = _state.value.localFonts
        if (records.none { it.id == id }) return
        container.uiPrefs.put(FONT_PREF_KEY, FontChoice.Local(id).prefValue())
        setState(localFonts = records)
    }

    /**
     * 选完字体文件后调用：暂存字节与文件头判定出的扩展名，等待输入显示名。
     * 空字节忽略；确认前不落盘、不写配置，取消也不留残文件。
     */
    fun addLocalFont(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        pendingLocalBytes = bytes
        pendingLocalExt = fontExtensionFromHeader(bytes)
        setState(localNameError = null, localSaveError = null)
    }

    /**
     * 确认本地字体显示名：先做纯函数校验（空 / 超 6 码点 / 同名），错误留在输入框错误视图；
     * 通过后切 IO 拷贝私有副本 → 校验大小 > 0 → 写映射与选中 prefs。
     * 拷贝失败：半成品已清理、配置未写入，错误原因进状态供 UI 提示。
     */
    fun confirmLocalFont(name: String) {
        val bytes = pendingLocalBytes ?: return
        val ext = pendingLocalExt ?: return
        val existing = _state.value.localFonts
        val error = validateLocalFontName(name, existing.map { it.name })
        if (error != null) {
            setState(localNameError = error, localSaveError = null)
            return
        }
        val trimmed = name.trim()
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val id = newLocalFontId()
                    val target = saveLocalFontFile(id, ext, bytes)
                    val record = LocalFontRecord(id = id, name = trimmed, file = target.fileName.toString())
                    val records = existing + record
                    container.uiPrefs.put(LOCAL_FONTS_PREF_KEY, encodeLocalFonts(records))
                    container.uiPrefs.put(FONT_PREF_KEY, FontChoice.Local(id).prefValue())
                    records
                }
            }
            outcome.onSuccess { records ->
                pendingLocalBytes = null
                pendingLocalExt = null
                setState(localFonts = records, localNameError = null, localSaveError = null)
            }.onFailure { error ->
                GigiLog.w(TAG, "本地字体保存失败：${describeError(error)}", error)
                // 失败不留半成品：saveLocalFontFile 内部已清理 .part；映射与选中 prefs 均未写入
                setState(localSaveError = describeError(error), localNameError = null)
            }
        }
    }

    /** 取消本地字体添加：清空暂存字节，不落盘、不写配置 */
    fun cancelLocalFont() {
        pendingLocalBytes = null
        pendingLocalExt = null
        setState(localNameError = null, localSaveError = null)
    }

    /** 取消在途下载；.part 由 FontStore 清理 */
    fun cancel() {
        job?.cancel()
        setState(installed = false, status = FontDownloadStatus.Cancelled, errorMessage = null)
    }

    private fun setState(
        installed: Boolean = _state.value.installed,
        status: FontDownloadStatus = _state.value.status,
        totalBytes: Long = 0L,
        errorMessage: String? = null,
        localFonts: List<LocalFontRecord> = _state.value.localFonts,
        localNameError: LocalFontNameError? = null,
        localSaveError: String? = null,
    ) {
        _state.value = FontSettingState(
            prefChoice = container.uiPrefs.fontChoice(),
            installed = installed,
            status = status,
            totalBytes = totalBytes,
            errorMessage = errorMessage,
            localFonts = localFonts,
            localNameError = localNameError,
            localSaveError = localSaveError,
        )
    }

    override fun onCleared() {
        job?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(container: com.gigi.tcg.di.GigiContainer): ViewModelProvider.Factory =
            com.gigi.tcg.ui.vmFactory { FontSettingsViewModel(container) }
    }
}
