// 文档中心模型（纯 Kotlin，不依赖 Compose）：
// 章节 → 块（标题 / 段落 / 列表项）→ 行内片段（文本 / 链接 / 加粗）。
// 解析器（DocHtmlParser）把外置 HTML 文档解析成这套模型，UI 层再用 Compose Text +
// AnnotatedString + LinkAnnotation 渲染；模型与解析器均可在 JVM 单测里直接验证。

package com.gigi.tcg.ui.docs

/** 行内片段：一段正文里的可渲染单元。 */
sealed interface DocInline {

    /** 普通文本。 */
    data class DocText(val text: String) : DocInline

    /** 外链：显示文案 + 目标地址。点击兜底复用既有的 rememberLinkOpener。 */
    data class DocLink(val text: String, val url: String) : DocInline

    /** 加粗片段（内嵌其它行内片段）。 */
    data class DocBold(val segments: List<DocInline>) : DocInline
}

/** 块级元素：一章正文由若干块组成。 */
sealed interface DocBlock {

    /** 章节/小节标题。 */
    data class DocHeading(val text: String, val level: Int) : DocBlock

    /** 普通段落。 */
    data class DocParagraph(val segments: List<DocInline>) : DocBlock

    /** 列表项；[ordered] 区分有序/无序列表。 */
    data class DocListItem(val ordered: Boolean, val segments: List<DocInline>) : DocBlock
}

/** 一篇已解析的文档（一章）。[title] 取自 HTML 首个 `<h1>`。 */
data class DocChapter(
    val id: String,
    val title: String,
    val blocks: List<DocBlock>,
)
