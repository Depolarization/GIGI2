// P1-3b：二维码落盘目标（V27 冻结契约）—— 原在 :app 的 LoginViewModel.kt 内，
// VM 迁走（:shared）后留在这里，继续供 QrSaveTargetTest 与 Android 侧落盘实现使用。
//
// - 位置 = Pictures/GIGI/<export_dir_qr>/，二维码是临时图，按任务契约**不带 UID 一级**；
// - 文件名前缀 = R.string.login_qr_title 的本地化文案（实测产物 `扫码登录_2026-09-27.png`；
//   添加账户分支顶栏标题虽为「添加账户」，落盘前缀仍按此口径，保持历史文件名不变）；
// - PNG 强制：黑白码走 JPEG 会压出噪点、影响扫码（历史决策，不得改回 JPEG）。
//
// 🔴 :shared 的 LoginViewModel 不再读这个类：它用 TextKeys.EXPORT_DIR_QR / LOGIN_QR_TITLE
// 得到与这里完全相同的目录名与前缀（同一份 strings.xml），落盘本身走 QrAlbumPort。
// 本类保留是为了「文件名口径」仍有单一可测锚点（QrSaveTargetTest 断言它）。

package com.gigi.tcg.ui.login

import android.graphics.Bitmap
import androidx.annotation.StringRes
import com.gigi.tcg.R
import com.gigi.tcg.ui.dialogs.cardcover.EXPORT_DIR_QR

internal data class QrSaveTarget(
    @StringRes val dirRes: Int,
    @StringRes val fileNamePrefixRes: Int,
    val format: Bitmap.CompressFormat,
)

internal fun qrSaveTarget(): QrSaveTarget = QrSaveTarget(
    dirRes = EXPORT_DIR_QR,
    fileNamePrefixRes = R.string.login_qr_title,
    format = Bitmap.CompressFormat.PNG,
)
