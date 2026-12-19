// 文档资源仓库：按当前语言读取外置 HTML 文档，解析为 [DocChapter] 并双层缓存。
//
// 缓存口径（对齐 doc_center.lua 的 chapterCache / renderedCache）：
//   - htmlCache：已加载的原始 HTML 文本；
//   - chapterCache：已解析（已渲染模型）的章节；切章不重复解析。
// 资源走 Compose Multiplatform Resources 的 files/ 目录，Android 与桌面双端同一份读取路径，
// 不引入 WebView 或第三方 Markdown 库。

package com.gigi.tcg.ui.docs

import com.gigi.tcg.i18n.AppLanguage
import com.gigi.tcg.shared.generated.Res

internal class DocRepository {

    private val htmlCache = mutableMapOf<String, String>()
    private val chapterCache = mutableMapOf<String, DocChapter>()

    /**
     * 读取并解析一章文档。
     *
     * @param substitutions 模板占位符替换（如版本号 `{{version}}`）；键形如 `version`。
     */
    suspend fun load(
        language: AppLanguage,
        file: String,
        substitutions: Map<String, String>,
    ): DocChapter {
        val key = "${DocManifest.folderFor(language)}/$file"
        val html = htmlCache.getOrPut(key) {
            Res.readBytes("files/docs/$key").decodeToString()
        }
        val resolved = applySubstitutions(html, substitutions)
        return chapterCache.getOrPut(key) { DocHtmlParser.parse(resolved, file) }
    }

    private fun applySubstitutions(html: String, substitutions: Map<String, String>): String {
        var out = html
        substitutions.forEach { (key, value) -> out = out.replace("{{$key}}", value) }
        return out
    }
}
