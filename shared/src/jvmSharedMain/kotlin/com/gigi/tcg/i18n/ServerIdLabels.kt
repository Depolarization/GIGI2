// P1-4b：服务器显示名的 Compose 通道迁到 :shared（同包同名，app 调用点零改动）。
// app 的 ServerIdLocalisation.kt 保留 @StringRes Sync 通道（LocaleStrings 走 TextKeyAndroid）。

package com.gigi.tcg.i18n

import androidx.compose.runtime.Composable
import com.gigi.tcg.data.ServerId
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.server_cn_gf01
import com.gigi.tcg.shared.generated.server_cn_gf01_short
import com.gigi.tcg.shared.generated.server_cn_qd01
import com.gigi.tcg.shared.generated.server_cn_qd01_short
import org.jetbrains.compose.resources.stringResource

/** 服务器显示名（跟随系统语言）；非 Compose 上下文用 LocaleStrings.get(...) */
@Composable
fun ServerId.displayName(): String = stringResource(
    when (this) {
        ServerId.Official -> Res.string.server_cn_gf01
        ServerId.Channel -> Res.string.server_cn_qd01
    },
)

/** 服务器简称（跟随系统语言） */
@Composable
fun ServerId.displayShortName(): String = stringResource(
    when (this) {
        ServerId.Official -> Res.string.server_cn_gf01_short
        ServerId.Channel -> Res.string.server_cn_qd01_short
    },
)
