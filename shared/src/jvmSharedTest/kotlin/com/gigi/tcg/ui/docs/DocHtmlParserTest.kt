// 文档中心纯函数单测：HTML 解析器（标题/段落/列表/链接/加粗/实体）+ 章节导航边界。
// 不触碰 Compose / 资源读取，JVM 单测直接跑。

package com.gigi.tcg.ui.docs

import com.gigi.tcg.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocHtmlParserTest {

    @Test
    fun `h1 提取为章节标题且不进正文块`() {
        val html = """
            <h1>使用要点</h1>
            <p>第一段正文。</p>
        """.trimIndent()
        val chapter = DocHtmlParser.parse(html, "tips")
        assertEquals("使用要点", chapter.title)
        assertEquals(1, chapter.blocks.size)
        assertTrue(chapter.blocks.first() is DocBlock.DocParagraph)
    }

    @Test
    fun `段落解析加粗与链接行内片段`() {
        val html = """
            <h1>标题</h1>
            <p>这是<strong>加粗</strong>文字，外链 <a href="https://example.com">示例</a>。</p>
        """.trimIndent()
        val chapter = DocHtmlParser.parse(html, "software")
        val paragraph = chapter.blocks.first() as DocBlock.DocParagraph
        val segments = paragraph.segments
        assertTrue(segments.any { it is DocInline.DocBold })
        val link = segments.filterIsInstance<DocInline.DocLink>().first()
        assertEquals("示例", link.text)
        assertEquals("https://example.com", link.url)
    }

    @Test
    fun `无序列表与有序列表条目分别解析`() {
        val html = """
            <h1>标题</h1>
            <ul><li>甲</li><li>乙</li></ul>
            <ol><li>一</li></ol>
        """.trimIndent()
        val chapter = DocHtmlParser.parse(html, "data")
        val items = chapter.blocks.filterIsInstance<DocBlock.DocListItem>()
        assertEquals(3, items.size)
        assertFalse(items[0].ordered)
        assertFalse(items[1].ordered)
        assertTrue(items[2].ordered)
    }

    @Test
    fun `HTML 实体反转义且空白折叠`() {
        val html = """
            <h1>标题</h1>
            <p>A &amp; B &lt; C &nbsp; D</p>
        """.trimIndent()
        val chapter = DocHtmlParser.parse(html, "x")
        val paragraph = chapter.blocks.first() as DocBlock.DocParagraph
        val text = (paragraph.segments.first() as DocInline.DocText).text
        assertEquals("A & B < C D", text)
    }

    @Test
    fun `语言到文档目录映射`() {
        assertEquals("zh", DocManifest.folderFor(AppLanguage.SimplifiedChinese))
        assertEquals("zh-rTW", DocManifest.folderFor(AppLanguage.TraditionalChinese))
        assertEquals("en", DocManifest.folderFor(AppLanguage.English))
    }

    @Test
    fun `章节清单顺序固定且为六章`() {
        assertEquals(6, DocManifest.chapters.size)
        assertEquals("software", DocManifest.chapters[0].id)
        assertEquals("thanks", DocManifest.chapters.last().id)
    }

    @Test
    fun `导航边界：首章无前章 末章无后章`() {
        val count = 6
        assertTrue(DocNavigation.canPrev(0, count).not())
        assertTrue(DocNavigation.canNext(0, count))
        assertTrue(DocNavigation.canPrev(count - 1, count))
        assertTrue(DocNavigation.canNext(count - 1, count).not())
        assertEquals(0, DocNavigation.prevIndex(0))
        assertEquals(1, DocNavigation.nextIndex(0, count))
        assertEquals(count - 1, DocNavigation.nextIndex(count - 1, count))
        assertFalse(DocNavigation.isValid(-1, count))
        assertFalse(DocNavigation.isValid(count, count))
        assertTrue(DocNavigation.isValid(2, count))
    }
}
