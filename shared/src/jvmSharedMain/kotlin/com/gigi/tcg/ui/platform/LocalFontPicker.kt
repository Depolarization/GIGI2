// 本地字体文件选择器：Android = SAF OpenDocument；桌面 = AWT FileDialog(LOAD)。
// 取消选择不回调；读取失败 / 不可渲染字体走 [onInvalid]（不弹名称框、不落盘、不写配置）。
// 回调第三参为系统选择器给的原始文件名（含扩展名，仅用于显示名预填）。

package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable

/**
 * @param onPicked 已通过平台字体引擎真实加载校验的字体：字节、文件头扩展名、原始文件名
 * @param onInvalid 文件不可渲染 / 读取失败；UI 侧只出无效提示，不进入名称对话框
 */
@Composable
expect fun rememberLocalFontPicker(
    onPicked: (bytes: ByteArray, ext: String, fileName: String) -> Unit,
    onInvalid: () -> Unit,
): () -> Unit

/**
 * 字节能否被项目导出渲染链路真实加载（Android Typeface / 桌面 Skia FontMgr）。
 * 头部快筛不通过直接 false；通过后再由平台字体引擎实际创建，损坏 / 仅改后缀的文本 / 图片均 false。
 * 调用方须在 IO 线程执行。
 */
expect fun fontBytesRenderable(bytes: ByteArray): Boolean
