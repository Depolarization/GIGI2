// 字体设置「名字即状态」（报告 §3.9 方案 A）：设置文本 = 下一次导出实际使用的字体。
//
// 三列恒等口径：
// - prefs `deck_export_font_id` ∈ `system` | `noto-sans-cjk-sc` | `local:<id>`，缺省/非法回落 `system`；
// - 下载完成且两文件 sha256 均通过才写 prefs；下载中/失败/离线/取消/杀进程/切账户，prefs 恒为 system；
// - 有效字体 = 已安装且 prefs 选了 noto 才是 noto；本地字体 = 映射存在且私有文件在才是该本地字体，否则系统。
//
// 不做任何缺字检测（报告 §3.4 / §3.9）：生僻字按平台渲染器自然回退，不提示、不弹窗、不改 prefs。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.data.github.FONT_ID_NOTO_SANS_CJK_SC
import com.gigi.tcg.di.UiPrefsPort

/** 字体偏好键（写入端与读取封装共用） */
const val FONT_PREF_KEY: String = "deck_export_font_id"

/** 选择的字体：系统字体（默认）/ 思源黑体 Noto Sans CJK SC / 本地私有字体（[Local] 带 id） */
sealed class FontChoice {
    data object System : FontChoice()
    data object NotoSansCjkSc : FontChoice()
    /** 本地字体：id 对应 `local_fonts` 映射里的记录与私有目录下的字体文件 */
    data class Local(val id: String) : FontChoice()

    companion object {
        /** 本地字体 prefs 值前缀：`local:<id>` */
        const val LOCAL_PREF_PREFIX: String = "local:"

        /** 清单 `fontId` / prefs 值 → 选择；未知值回落 System */
        fun fromPrefs(raw: String?): FontChoice {
            val r = raw?.trim().orEmpty()
            return when (r) {
                "system" -> System
                FONT_ID_NOTO_SANS_CJK_SC -> NotoSansCjkSc
                else -> if (r.startsWith(LOCAL_PREF_PREFIX)) {
                    val id = r.removePrefix(LOCAL_PREF_PREFIX)
                    if (id.isBlank()) System else Local(id)
                } else {
                    System
                }
            }
        }
    }
}

/** 枚举 → prefs 字面量（写 prefs 时用） */
fun FontChoice.prefValue(): String = when (this) {
    FontChoice.System -> "system"
    FontChoice.NotoSansCjkSc -> FONT_ID_NOTO_SANS_CJK_SC
    is FontChoice.Local -> "${FontChoice.LOCAL_PREF_PREFIX}${id}"
}

/** 唯一读取封装：动作发起时（导出会话 prepare()）读一次 */
fun UiPrefsPort.fontChoice(): FontChoice = FontChoice.fromPrefs(get(FONT_PREF_KEY))

/** 下载/可用性状态（8 态迁移对应报告 §3.9 表） */
sealed interface FontDownloadStatus {
    /** 初始：未下载 */
    data object Idle : FontDownloadStatus

    /** 下载中（百分比 0-100） */
    data class Downloading(val percent: Int) : FontDownloadStatus

    /** 已安装且校验通过 */
    data object Available : FontDownloadStatus

    /** 下载失败（网络/HTTP/IO 等） */
    data object Failed : FontDownloadStatus

    /** 校验失败（sha256 / 尺寸不符）；prefs 未写入，成品与 .part 已清理 */
    data object VerifyFailed : FontDownloadStatus

    /** 离线：不可下载、不崩 */
    data object Offline : FontDownloadStatus

    /** 下载中取消；.part 已删 */
    data object Cancelled : FontDownloadStatus
}

/**
 * 字体设置三元组输入：`prefChoice` = prefs 记的 id；`installed` = 两文件齐全且复核通过；
 * `status` = 下载/可用性状态；`errorMessage` = 最近一次失败原因（供下载确认对话框展示）；
 * `localFonts` = 已保存且私有文件在的本地字体记录（下拉展示名 + 有效判定用）。
 * UI 文案只能由本状态推导，禁止用「用户点过的 id」直接渲染。
 */
data class FontSettingState(
    val prefChoice: FontChoice,
    val installed: Boolean,
    val status: FontDownloadStatus,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val localFonts: List<LocalFontRecord> = emptyList(),
    /** 本地字体名称输入框校验失败原因（错误视图按此映射文案；null = 无错误） */
    val localNameError: LocalFontNameError? = null,
    /** 本地字体落盘失败原因（null = 无失败；细节只进日志，上屏文案由 UI 映射） */
    val localSaveError: String? = null,
) {
    /** 实际导出使用的字体：仅当已安装且 prefs 选了 noto 才是 noto；本地字体仅在映射记录存在时保留；否则系统 */
    val effectiveChoice: FontChoice
        get() = when (prefChoice) {
            FontChoice.NotoSansCjkSc ->
                if (installed) FontChoice.NotoSansCjkSc else FontChoice.System
            is FontChoice.Local ->
                if (localFonts.any { it.id == prefChoice.id }) prefChoice else FontChoice.System
            FontChoice.System -> FontChoice.System
        }
}

/**
 * 清单总体积 → 对话框体积文案。未知（清单未拉到 / 体积 ≤ 0）一律显示「—」，
 * 绝不能误报 0.0 MiB；已知体积按 MiB 保留一位小数。
 */
fun formatFontSizeMiB(totalBytes: Long): String =
    if (totalBytes <= 0L) "—" else String.format("%.1f", totalBytes / 1048576.0)

/** 三元组恒等结果：显示文本对应的 prefs 值与实际字体必须一致 */
data class FontEffectiveTriple(
    val prefsId: String,
    val actualFont: FontChoice,
)

/**
 * 推导三元组（闸门测试用）：
 * - prefsId = `prefChoice.prefValue()`；
 * - actualFont = `effectiveChoice`；
 * - 下载中 / 失败 / 离线 / 取消 / 未安装时，actualFont 恒为 System。
 */
fun effectiveTriple(state: FontSettingState): FontEffectiveTriple =
    FontEffectiveTriple(prefsId = state.prefChoice.prefValue(), actualFont = state.effectiveChoice)
