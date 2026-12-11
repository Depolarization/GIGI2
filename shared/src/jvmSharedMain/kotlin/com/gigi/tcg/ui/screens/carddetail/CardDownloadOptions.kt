// 下载资源组合（报告 §7）：一个对话框只做一件事 —— 确认要保存的资源。
// 这里只做纯 Kotlin 的组合判定（无 Composable / 无 Context），单测直接锁死 §7.1 特例矩阵：
// 普通+动态 → 两个选项；只有一种 → 一个选项（不渲染格式选择器）；两者皆无 → 不打开对话框。
// 技能图标永远只有一个选项、没有动态版本。
//
// P1-3b：本文件迁入 :shared（CardDetailViewModel 依赖它）。文案字段由 `@StringRes Int` 改为
// **字符串资源键**（如 "download_option_common"）——:shared 不能引用 R.string。
// app 侧 UI 经 CardDownloadLabelRes.kt 的查表函数换回资源 id，文案一字未改。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.data.model.CardBasicInfo
import com.gigi.tcg.domain.CardSkill
import com.gigi.tcg.ui.dialogs.cardcover.imageExtensionFromUrl
import com.gigi.tcg.ui.dialogs.cardcover.imageMimeType

/** 落盘目标：卡面沿用旧行为落相册根；技能图标落 Pictures/GIGI/技能图标/<UID>/ */
enum class DownloadDir { AlbumRoot, SkillIcon }

/** 对话框预览形态：卡面 117×200（7:12），图标 96×96 */
enum class DownloadPreview { Cover, Icon }

/** 下载对话框 / 选项用到的字符串键（app 侧 CardDownloadLabelRes.kt 按它查 R.string） */
object DownloadLabelKeys {
    const val OPTION_COMMON: String = "download_option_common"
    const val OPTION_DYNAMIC: String = "download_option_dynamic"
    const val OPTION_ICON: String = "download_option_icon"
    const val TITLE_COVER: String = "download_dialog_title_cover"
    const val TITLE_ICON: String = "download_dialog_title_icon"
}

/**
 * 一个可保存的资源。options.size == 1 时对话框完全不渲染格式选择器（报告 §7 决策④）。
 * [dir] 默认相册根，保持报告里 4 字段的卡面形态；技能图标显式传 [DownloadDir.SkillIcon]。
 */
data class DownloadOption(
    /** 字符串资源键（= app values/strings.xml 的 name，取值见 [DownloadLabelKeys]） */
    val labelKey: String,
    val url: String,
    val extension: String,
    val mimeType: String,
    val dir: DownloadDir = DownloadDir.AlbumRoot,
)

/** 打开中的下载对话框：预览 + （可选）格式选择 + 保存/取消 */
data class DownloadDialogState(
    val titleKey: String,
    val previewUrl: String,
    val options: List<DownloadOption>,
    val preview: DownloadPreview = DownloadPreview.Cover,
)

object CardDownloads {

    /** 卡面选项：普通（common_img）在前、动态（gold_img）在后；空串视同缺失 */
    fun coverOptions(info: CardBasicInfo): List<DownloadOption> = buildList {
        info.commonImg?.takeIf { it.isNotBlank() }?.let { url ->
            add(DownloadOption(DownloadLabelKeys.OPTION_COMMON, url, "png", "image/png"))
        }
        info.goldImg?.takeIf { it.isNotBlank() }?.let { url ->
            add(DownloadOption(DownloadLabelKeys.OPTION_DYNAMIC, url, "gif", "image/gif"))
        }
    }

    /** 技能图标：无图返回 null（图标不可点击、不打开对话框） */
    fun iconOption(skill: CardSkill): DownloadOption? {
        val url = skill.iconUrl?.takeIf { it.isNotBlank() } ?: return null
        val extension = imageExtensionFromUrl(url)
        return DownloadOption(
            labelKey = DownloadLabelKeys.OPTION_ICON,
            url = url,
            extension = extension,
            mimeType = imageMimeType(extension),
            dir = DownloadDir.SkillIcon,
        )
    }

    /** 卡面对话框；两种格式都没有 ⇒ null（下载按钮禁用，不打开对话框） */
    fun coverDialog(info: CardBasicInfo): DownloadDialogState? {
        val options = coverOptions(info)
        if (options.isEmpty()) return null
        return DownloadDialogState(
            titleKey = DownloadLabelKeys.TITLE_COVER,
            previewUrl = options.first().url,
            options = options,
            preview = DownloadPreview.Cover,
        )
    }

    /** 图标对话框；无图 ⇒ null */
    fun iconDialog(skill: CardSkill): DownloadDialogState? {
        val option = iconOption(skill) ?: return null
        return DownloadDialogState(
            titleKey = DownloadLabelKeys.TITLE_ICON,
            previewUrl = option.url,
            options = listOf(option),
            preview = DownloadPreview.Icon,
        )
    }
}
