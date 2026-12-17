// P1-3b：:shared 的 DownloadOption.labelKey（字符串键）→ Android 资源 id 的查表。
//
// 为什么要查表：CardDownloadOptions.kt 已迁到 :shared（CardDetailViewModel 依赖它），
// 那里不能写 R.string，于是文案字段从 @StringRes Int 改成字符串键。
// 这里把键换回真资源 id，UI 侧只多一次函数调用，文案与资源一字未改。
// 🔴 新增下载文案必须同时补 DownloadLabelKeys（:shared）与下面这张表。

package com.gigi.tcg.ui.screens.carddetail

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.common_unknown
import com.gigi.tcg.shared.generated.download_dialog_title_cover
import com.gigi.tcg.shared.generated.download_dialog_title_icon
import com.gigi.tcg.shared.generated.download_option_avatar
import com.gigi.tcg.shared.generated.download_option_common
import com.gigi.tcg.shared.generated.download_option_dynamic
import com.gigi.tcg.shared.generated.download_option_icon
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** 键 → R.string；未知键返回 0（stringResource 会抛），故意显眼，便于第一时间发现漏登记 */
fun downloadLabelRes(key: String): StringResource = when (key) {
    DownloadLabelKeys.OPTION_COMMON -> Res.string.download_option_common
    DownloadLabelKeys.OPTION_DYNAMIC -> Res.string.download_option_dynamic
    DownloadLabelKeys.OPTION_AVATAR -> Res.string.download_option_avatar
    DownloadLabelKeys.OPTION_ICON -> Res.string.download_option_icon
    DownloadLabelKeys.TITLE_COVER -> Res.string.download_dialog_title_cover
    DownloadLabelKeys.TITLE_ICON -> Res.string.download_dialog_title_icon
    // 未知键回落「未知」而不是 0：stringResource(0) 会抛，宁可显示可读文案
    else -> Res.string.common_unknown
}
