// 桌面的 GigiPlatform（P1-4a）：剪贴板走 AWT / 打开链接走 Desktop.browse / 分享暂无系统面板。
//
// 桌面没有「系统分享面板」这一等公民（Windows 有 Share charm，但 Java 侧无稳定 API），
// 这里退化成「复制到剪贴板 + 提示由调用方自己说明」，行为上仍完成「把文本交出去」的语义。
package com.gigi.tcg.ui.platform

import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI

class DesktopGigiPlatform : GigiPlatform {

    override fun copyToClipboard(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    override fun openUrl(url: String): Boolean = runCatching {
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
        if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
            desktop.browse(URI(url))
            true
        } else {
            false
        }
    }.getOrDefault(false)

    override fun share(text: String) {
        copyToClipboard(text)
    }
}
