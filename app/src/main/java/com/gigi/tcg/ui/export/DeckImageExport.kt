// 卡组导出图的内容组装（P2-2 起为**薄适配层**）。
//
// 纯布局模型（全部常量 / computeDeckImageLayout / 页脚 / 文件名清洗）与 spec 组装都已下沉
// :shared `jvmSharedMain/com/gigi/tcg/ui/export/`（DeckImageModel.kt / DeckExportSpec.kt，同包名，
// app 侧调用点零改动）。本文件只剩「R.string 文案 → DeckExportTexts」的搬运与依赖资源的反馈文案。
//
// 🔴 不得引用 android.graphics（绘制在 ui/export/DeckImageRenderer.kt，桌面版在
// :shared desktopMain/com/gigi/tcg/export/deck/DeckImage.kt）。

package com.gigi.tcg.ui.export

import androidx.annotation.StringRes
import com.gigi.tcg.R
import com.gigi.tcg.data.model.GcgDeck
import com.gigi.tcg.i18n.LocaleStrings

/** 文案通道同 CardStatsExport：有 resolver 走资源，纯 JVM 单测回落中文默认值 */
private fun exportText(@StringRes id: Int, default: String): String = LocaleStrings.getOrDefault(id, default)

private fun exportText(@StringRes id: Int, default: String, vararg args: Any): String =
    LocaleStrings.getOrDefault(id, default, *args)

/** Android 文案（三语）：与共享的 [DeckExportTexts.Chinese] 同键同义 */
private fun androidDeckExportTexts(): DeckExportTexts = DeckExportTexts(
    authorPrefix = exportText(R.string.export_deck_author, "分享人：%1\$s"),
    sectionRole = exportText(R.string.export_deck_section_role, "出战阵容"),
    sectionAction = exportText(R.string.export_deck_section_action, "出战牌组"),
    brand = exportText(R.string.export_footer, "七圣召唤"),
    cardSummary = exportText(R.string.my_deck_card_summary, "角色牌 %1\$d · 行动牌 %2\$d"),
)

/**
 * 由 [GcgDeck] 组装导出内容（3 参调用点保持原签名：Android 侧不需要品牌行）。
 *
 * @param deckTitle 调用方在组合期算好的牌组名（`deckDisplayName(deck)`，永不空白）
 */
fun buildDeckImageSpec(
    deck: GcgDeck,
    deckTitle: String,
    nickname: String?,
    uid: String?,
    dateText: String,
    footerTitleLines: List<String> = emptyList(),
): DeckImageSpec = buildDeckImageSpec(
    deck = deck,
    deckTitle = deckTitle,
    nickname = nickname,
    uid = uid,
    dateText = dateText,
    footerTitleLines = footerTitleLines,
    texts = androidDeckExportTexts(),
    footerBrandLine = "",
)

/** 一次导出的反馈：成功→「已保存卡组图片到相册」；失败→带原因的「导出失败：…」；原因缺失→纯失败文案 */
fun deckExportFeedback(succeeded: Boolean, error: String?): String =
    if (succeeded) {
        exportText(R.string.deck_export_saved, "已保存卡组图片到相册")
    } else {
        error?.takeIf { it.isNotBlank() }
            ?.let { exportText(R.string.stats_export_failed_detail, "导出失败：%1\$s", it) }
            ?: exportText(R.string.error_export_failed, "导出失败")
    }

/** 相册类型子目录名资源（最终目录 `Pictures/GIGI/卡组/<UID>/`）。与 EXPORT_DIR_CHAR/ACTION/QR 同族 */
@StringRes
val EXPORT_DIR_DECK: Int = R.string.export_dir_deck
