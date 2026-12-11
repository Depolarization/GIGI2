// 卡面容器的共享几何与 Lazy key（V60/P1 组件归一）：
// 「我的卡组」与组牌器共用同一套卡面比例 / 圆角 / 稳定 key，组牌器不再反向 import ui.screens.my。

package com.gigi.tcg.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** 卡面宽高比：接口图片 URL 自带 `resize,m_fixed,h_275,w_160`，按原比例摆框，避免 Crop 切掉卡名 */
internal const val CARD_FACE_ASPECT_RATIO: Float = 160f / 275f

/** 卡面圆角（8dp，与既有「我的卡组」一致） */
internal val DeckCardShape = RoundedCornerShape(8.dp)

/** Lazy 列表稳定 key：id 缺失时用 `noid`，仍带 index 保证唯一 */
internal fun stableItemKey(id: Any?, index: Int): String = "${id ?: "noid"}-$index"
