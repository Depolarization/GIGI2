// 轻量 HTML → 文档模型解析器（纯 Kotlin，无第三方 Markdown/HTML 库、无 WebView 依赖）。
//
// 只支持本项目文档实际用到的标签子集：
//   <h1> 章节标题（提取为章节名，不进正文块）
//   <h2> 小节标题
//   <p>  段落
//   <ul>/<ol> 列表，内含 <li> 条目
//   <a href="..."> 外链；<strong>/<b> 加粗
// 解析容错：注释先剥离；未知标签被忽略；实体按常见命名实体反转义。

package com.gigi.tcg.ui.docs

object DocHtmlParser {

    private val COMMENT = Regex("(?s)<!--.*?-->")
    private val H1 = Regex("(?s)<h1[^>]*>(.*?)</h1>")
    private val H2 = Regex("(?s)<h2[^>]*>(.*?)</h2>")
    private val P = Regex("(?s)<p[^>]*>(.*?)</p>")
    private val UL = Regex("(?s)<ul[^>]*>(.*?)</ul>")
    private val OL = Regex("(?s)<ol[^>]*>(.*?)</ol>")
    private val LI = Regex("(?s)<li[^>]*>(.*?)</li>")
    private val A = Regex("(?s)<a\\s+href=\"([^\"]*)\"[^>]*>(.*?)</a>")
    private val STRONG = Regex("(?s)<strong>(.*?)</strong>|<b>(.*?)</b>")

    private val ENTITIES = mapOf(
        "&amp;" to "&",
        "&lt;" to "<",
        "&gt;" to ">",
        "&quot;" to "\"",
        "&#39;" to "'",
        "&nbsp;" to " ",
    )

    /** 解析整章 HTML；[id] 为章节清单内的稳定标识。 */
    fun parse(html: String, id: String): DocChapter {
        val withoutComments = COMMENT.replace(html, "")
        val titleMatch = H1.find(withoutComments)
        val title = titleMatch?.let { stripTags(it.groupValues[1]).trim() }.orEmpty()
        val body = titleMatch?.let { withoutComments.removeRange(it.range) } ?: withoutComments

        val blocks = mutableListOf<DocBlock>()
        // 按文档顺序交错抓取 h2 / p / ul / ol
        val blockRegexes = listOf(H2, P, UL, OL)
        val matches = blockRegexes.flatMap { regex ->
            regex.findAll(body).map { it.range.first to it }
        }.sortedBy { it.first }

        for (entry in matches) {
            val match = entry.second
            when (match.value) {
                else -> when {
                    H2.matches(match.value) -> blocks += DocBlock.DocHeading(
                        stripTags(match.groupValues[1]).trim(),
                        level = 2,
                    )
                    P.matches(match.value) -> blocks += DocBlock.DocParagraph(parseInline(match.groupValues[1]))
                    UL.matches(match.value) -> items(match.groupValues[1], ordered = false, blocks)
                    OL.matches(match.value) -> items(match.groupValues[1], ordered = true, blocks)
                }
            }
        }
        return DocChapter(id = id, title = title.ifBlank { id }, blocks = blocks)
    }

    private fun items(inner: String, ordered: Boolean, blocks: MutableList<DocBlock>) {
        LI.findAll(inner).forEach { li ->
            blocks += DocBlock.DocListItem(ordered = ordered, segments = parseInline(li.groupValues[1]))
        }
    }

    /** 行内解析：文本 / 链接 / 加粗；加粗内允许再嵌套行内片段。 */
    internal fun parseInline(raw: String): List<DocInline> {
        val segments = mutableListOf<DocInline>()
        var cursor = 0
        while (cursor < raw.length) {
            val linkMatch = A.find(raw, cursor)
            val strongMatch = STRONG.find(raw, cursor)
            val next = listOfNotNull(linkMatch, strongMatch).minByOrNull { it.range.first }
            if (next == null) {
                emitPlain(segments, raw.substring(cursor))
                break
            }
            if (next.range.first > cursor) {
                emitPlain(segments, raw.substring(cursor, next.range.first))
            }
            when (next) {
                linkMatch -> {
                    val url = decodeEntities(linkMatch.groupValues[1].trim())
                    val text = stripTags(linkMatch.groupValues[2])
                    segments += DocInline.DocLink(text = text, url = url)
                }
                strongMatch -> {
                    val inner = strongMatch.groupValues[1].ifBlank { strongMatch.groupValues[2] }
                    segments += DocInline.DocBold(parseInline(inner))
                }
            }
            cursor = next.range.last + 1
        }
        return segments
    }

    private fun emitPlain(segments: MutableList<DocInline>, raw: String) {
        val text = normalizeWhitespace(decodeEntities(stripTags(raw)))
        if (text.isNotEmpty()) segments += DocInline.DocText(text)
    }

    /** 去掉残留标签并反转义实体；空白折叠为单空格。 */
    internal fun stripTags(raw: String): String {
        val withoutTags = Regex("(?s)<[^>]*>").replace(raw, "")
        return normalizeWhitespace(decodeEntities(withoutTags))
    }

    private fun decodeEntities(raw: String): String {
        var out = raw
        ENTITIES.forEach { (entity, replacement) -> out = out.replace(entity, replacement) }
        return out
    }

    private fun normalizeWhitespace(raw: String): String =
        Regex("\\s+").replace(raw, " ").trim()
}
