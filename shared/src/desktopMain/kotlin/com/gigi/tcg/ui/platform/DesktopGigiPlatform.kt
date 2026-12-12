// 桌面的 GigiPlatform（P1-4a）：剪贴板走 AWT / 打开链接走 Desktop.browse / 分享暂无系统面板。
//
// 桌面没有「系统分享面板」这一等公民（Windows 有 Share charm，但 Java 侧无稳定 API），
// 这里退化成「复制到剪贴板 + 提示由调用方自己说明」，行为上仍完成「把文本交出去」的语义。
//
// P2-4：openInGallery 有了真身 —— 保存链路给回来的是**本地绝对路径**（不是 Android 的 MediaStore uri），
// 所以不能沿用默认的 openUrl（它按 URL 解析，对 `C:\Users\...\x.png` 不可靠）：
//   ① 文件存在 → 默认看图程序打开（最接近 Android「查看」）；
//   ② 打不开 → 资源管理器选中该文件（定位）；
//   ③ 再失败 → 打开父目录；最后才回落 openUrl。全程不抛。
package com.gigi.tcg.ui.platform

import com.gigi.tcg.platform.DesktopReveal
import com.gigi.tcg.platform.GigiLog
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import java.nio.file.Files
import java.nio.file.Paths

class DesktopGigiPlatform : GigiPlatform {

    /** P2-6：桌面专用交互（刷新按钮 / 翻页箭头 / 右键菜单 / 内容限宽）的唯一判定点 */
    override val isDesktop: Boolean = true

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

    /**
     * 「查看」刚保存的图：桌面侧的句柄是绝对路径。
     * 非本地路径（http/https 等）保持旧行为，交给 [openUrl]。
     */
    override fun openInGallery(uri: String) {
        val file = runCatching { Paths.get(uri) }.getOrNull()
        if (file == null || !Files.isRegularFile(file)) {
            openUrl(uri)
            return
        }
        if (DesktopReveal.openWithDefault(file)) return
        if (DesktopReveal.select(file)) return
        val parent = file.toAbsolutePath().parent
        if (parent != null && DesktopReveal.openDirectory(parent)) return
        GigiLog.w(TAG, "无法打开保存的文件：$uri")
    }

    private companion object {
        const val TAG = "platform"
    }
}
