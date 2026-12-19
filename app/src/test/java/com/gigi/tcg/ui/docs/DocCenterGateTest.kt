// 文档中心闸门（2026-12-19）：把「说明拆分为独立全屏文档页」的结构契约钉住——
// 路由挂载、登录页与我的页共用同一 composable、目录/正文分离、单章渲染、
// 无 WebView、无第三方 Markdown 库、旧单一大对话框不再被挂载、公告逐条已读保留、
// 三语 HTML 资源齐备。工程无 Compose UI 测试，沿用 sourceText 闸门惯例。

package com.gigi.tcg.ui.docs

import com.gigi.tcg.sourceText
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocCenterGateTest {

    private val docsDir = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/docs")
    private val docCenter = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/docs/DocCenter.kt")
    private val navHost = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
    private val login = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/login/LoginScreen.kt")

    @Test
    fun `docs 路由独立挂载且标题来自壳层`() {
        assertTrue("必须有独立 docs 路由", navHost.contains("ROUTE_DOCS = \"docs\""))
        assertTrue("路由必须挂载 DocCenterBody", navHost.contains("DocCenterBody("))
        assertTrue("子页标题走 SHELL_TITLES（about_title 说明）", navHost.contains("ROUTE_DOCS to Res.string.about_title"))
        assertFalse("文档中心不得进底部 Tab 列表", navHost.contains("\"docs\" to BottomTab") || navHost.contains("BottomTab.DOCS"))
    }

    @Test
    fun `登录页与我的页共用同一文档中心 composable`() {
        assertTrue("登录页必须复用 DocCenterScreen", login.contains("DocCenterScreen("))
        assertTrue("NavHost 必须挂载 DocCenterBody", navHost.contains("DocCenterBody("))
        assertFalse("登录页不得再挂旧 AboutDialog", login.contains("AboutDialog("))
        assertFalse("NavHost 不得再挂旧 AboutDialog", navHost.contains("AboutDialog("))
    }

    @Test
    fun `目录与正文分离 主区一次只渲染一章`() {
        assertTrue("目录是独立组件 DocDirectory", docCenter.contains("private fun DocDirectory("))
        assertTrue("正文是独立组件 ChapterContent", docCenter.contains("private fun ChapterContent("))
        assertTrue("主区只接收当前一章 chapter", docCenter.contains("chapter: DocChapter?"))
        assertTrue("章节清单来自 DocManifest 而非正文硬编码",
            sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/docs/DocManifest.kt")
                .contains("val chapters: List<DocFile>"))
    }

    @Test
    fun `上一章下一章与目录切换 边界禁用`() {
        assertTrue("必须有上一章回调", docCenter.contains("onPrev"))
        assertTrue("必须有下一章回调", docCenter.contains("onNext"))
        assertTrue("目录条目点击切章", docCenter.contains("onSelect(index)"))
        assertTrue("边界由 DocNavigation 纯函数判定",
            docCenter.contains("DocNavigation.canPrev") && docCenter.contains("DocNavigation.canNext"))
    }

    @Test
    fun `无 WebView 无第三方 Markdown 库`() {
        val forbidden = listOf("android.webkit", "WebView", "markwon", "commonmark", "org.commonmark", "markdown-parser")
        docsDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val code = stripComments(file.readText())
            forbidden.forEach { token ->
                assertFalse("docs 目录不得引入 $token（${file.name}）", code.contains(token, ignoreCase = true))
            }
        }
    }

    @Test
    fun `公告逐条已读逻辑保留 外链兜底复用既有 opener`() {
        val code = stripComments(docCenter)
        assertTrue("必须挂待读公告队列", code.contains("pendingAnnouncements"))
        assertTrue("确认后逐条标记已读", code.contains("markAnnouncementRead"))
        assertTrue("外链必须复用 rememberLinkOpener 兜底", code.contains("rememberLinkOpener("))
        assertTrue("正文外链必须接到同一 opener（Clickable 监听）", code.contains("LinkAnnotation.Clickable(") && code.contains("openUrl(segment.url)"))
        assertFalse("文档中心不得自写浏览器复制兜底", code.contains("about_no_browser"))
    }

    @Test
    fun `三语 HTML 文档齐备 每章含标题`() {
        val locales = listOf("zh", "en", "zh-rTW")
        val files = listOf(
            "01-software.html", "02-tips.html", "03-deckbuilder.html",
            "04-data.html", "05-update.html", "06-thanks.html",
        )
        locales.forEach { locale ->
            files.forEach { name ->
                val file = File("../shared/src/commonMain/composeResources/files/docs/$locale/$name")
                assertTrue("文档缺失: $locale/$name", file.isFile)
                val html = file.readText()
                assertTrue("[$locale/$name] 必须含 h1 章节标题", html.contains("<h1>"))
            }
        }
    }

    @Test
    fun `三语文档保留关键外链与致谢反馈`() {
        for (locale in listOf("zh", "en", "zh-rTW")) {
            val thanks = File("../shared/src/commonMain/composeResources/files/docs/$locale/06-thanks.html")
                .readText()
            assertTrue("[$locale] 致谢 BV 外链必须保留", thanks.contains("https://www.bilibili.com/video/BV1boF5z6E9G"))
            assertTrue("[$locale] 反馈主页外链必须保留", thanks.contains("https://space.bilibili.com/560719483"))
            val software = File("../shared/src/commonMain/composeResources/files/docs/$locale/01-software.html")
                .readText()
            assertTrue("[$locale] 仓库链接必须保留", software.contains("https://github.com/Depolarization/GIGI2"))
            assertTrue("[$locale] 版本占位符必须保留", software.contains("{{version}}"))
        }
    }

    /** 去掉行/块注释后再扫违禁词，避免注释里的说明性文字误触发闸门。 */
    private fun stripComments(src: String): String {
        var out = Regex("""(?s)/\*.*?\*/""").replace(src, "")
        out = Regex("""//[^\n]*""").replace(out, "")
        return out
    }
}
