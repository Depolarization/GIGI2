// 系统选图器（组牌器图片导入用）：Android = 系统照片选择器；桌面 = AWT FileDialog(OPEN)。
// 取消选择不回调；读取失败回调空 ByteArray（由 ViewModel 转成「无法读取图片」错误）。

package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberDeckImagePicker(onPicked: (ByteArray) -> Unit): () -> Unit