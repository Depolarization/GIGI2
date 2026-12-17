// 更新下载通道的口径锁（V40-D，源码文本级）。
//
// 为什么要锁：国内访问 GitHub 不稳定（本机实测 api.github.com 200、github.com 直链 000），
// 「点去下载什么都没发生」是最容易被忽略的缺陷。这里锁死三条纪律：
//   1) 优先交给**系统下载器**（不是一律丢浏览器）；
//   2) 非直链 / 系统下载器不可用 ⇒ 必须回落浏览器，**绝不静默**；
//   3) 提示文案三语齐全（缺语种 ⇒ 直接拿到未翻译的英文或空串）。
//
// P1-4c：关于对话框下沉 :shared，系统下载器/运行时权限改走容器与平台端口
// （container.updateDownloader / LocalPlatform.rememberStoragePermissionRequest），口径不变：
// 桌面 updateDownloader == null ⇒ 一律回落浏览器。
package com.gigi.tcg.ui.dialogs.about

import com.gigi.tcg.sourceText
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDownloadFallbackTest {

    private val resRoot = "src/main/res/"
    // 2026-12-15：更新检查逻辑从 AboutDialog 拆到 UpdateCheckHost（说明对话框只剩说明），
    // 下载通道的纪律不变，锁定对象跟着搬家 —— 用 app 口径的路径，sourceFile 会自动探到 :shared。
    private val dialogSrc: String =
        sourceText("src/main/java/com/gigi/tcg/ui/dialogs/about/UpdateCheckHost.kt")

    @Test
    fun downloadUsesSystemDownloaderFirst() {
        assertTrue("应优先交给系统下载器", dialogSrc.contains("downloader?.enqueue("))
        assertTrue("只有文件直链才走下载器", dialogSrc.contains("downloader.isDirectAsset(target)"))
    }

    @Test
    fun nonDirectOrUnavailableFallsBackToBrowser() {
        assertTrue(
            "非直链 / 无系统下载器回落浏览器",
            dialogSrc.contains("downloader == null || !downloader.isDirectAsset(target) -> onOpenUrl(target)"),
        )
        assertTrue("入队失败也要回落浏览器", dialogSrc.contains("if (!granted || !startSystemDownload()) onOpenUrl(target)"))
    }

    /** Q- 写公共 Download 目录要运行时权限；被拒也必须回落浏览器，不能卡死在"点了没反应" */
    @Test
    fun legacyStoragePermissionPathFallsBack() {
        assertTrue("权限申请走平台口", dialogSrc.contains("rememberStoragePermissionRequest()"))
        assertTrue(dialogSrc.contains("requestStorage { granted ->"))
        assertTrue("不得在页面里直接碰 Manifest（Android 实现在 AndroidGigiPlatform）", !dialogSrc.contains("Manifest.permission"))
    }

    /**
     * V52：允许 APK 下载走镜像，但必须满足两条约束：
     *   1) 镜像前缀只在 UpdateUrlPolicy 里拼（下载器自身不出现镜像域名）；
     *   2) 下载完成必须做 sha256 校验，校验失败要删除下载（避免用户从通知栏装上被替换的包）。
     */
    @Test
    fun mirroredDownloadRequiresHashVerification() {
        val updater = sourceText("src/main/java/com/gigi/tcg/data/github/UpdateDownloader.kt")
        val code = updater.lineSequence().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        listOf("gh-proxy", "ghfast", "ghproxy", "jsdelivr").forEach { host ->
            assertTrue("镜像域名应只存在于 UpdateUrlPolicy，下载器不应出现 $host", !code.contains(host))
        }
        assertTrue("下载完成必须校验 sha256", code.contains("sha256Of") && code.contains("expectedSha256"))
        assertTrue("校验失败必须删除下载", code.contains("manager.remove(id)"))
    }

    @Test
    fun downloadStartedToastExistsInAllLocales() {
        listOf("values", "values-en", "values-zh-rTW").forEach { dir ->
            val text = sourceText("$resRoot/$dir/strings.xml")
            assertTrue("$dir 缺少 about_update_download_started", text.contains("name=\"about_update_download_started\""))
        }
    }
}
