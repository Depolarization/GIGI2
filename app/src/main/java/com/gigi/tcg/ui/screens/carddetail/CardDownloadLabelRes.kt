// P1-3b：:shared 的 DownloadOption.labelKey（字符串键）→ Android 资源 id 的查表。
//
// 为什么要查表：CardDownloadOptions.kt 已迁到 :shared（CardDetailViewModel 依赖它），
// 那里不能写 R.string，于是文案字段从 @StringRes Int 改成字符串键。
// 这里把键换回真资源 id，UI 侧只多一次函数调用，文案与资源一字未改。
// 🔴 新增下载文案必须同时补 DownloadLabelKeys（:shared）与下面这张表。

package com.gigi.tcg.ui.screens.carddetail

import androidx.annotation.StringRes
import com.gigi.tcg.R

/** 键 → R.string；未知键返回 0（stringResource 会抛），故意显眼，便于第一时间发现漏登记 */
@StringRes
fun downloadLabelRes(key: String): Int = when (key) {
    DownloadLabelKeys.OPTION_COMMON -> R.string.download_option_common
    DownloadLabelKeys.OPTION_DYNAMIC -> R.string.download_option_dynamic
    DownloadLabelKeys.OPTION_ICON -> R.string.download_option_icon
    DownloadLabelKeys.TITLE_COVER -> R.string.download_dialog_title_cover
    DownloadLabelKeys.TITLE_ICON -> R.string.download_dialog_title_icon
    else -> 0
}
