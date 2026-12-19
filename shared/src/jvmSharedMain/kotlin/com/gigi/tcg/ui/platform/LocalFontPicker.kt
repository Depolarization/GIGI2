// 本地字体文件选择器：Android = SAF OpenDocument；桌面 = AWT FileDialog(LOAD)。
// 取消选择不回调；读取失败 / 空文件不回调。回调第二参为文件头判定出的扩展名（ttf/otf/ttc）。

package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun rememberLocalFontPicker(onPicked: (bytes: ByteArray, ext: String) -> Unit): () -> Unit
