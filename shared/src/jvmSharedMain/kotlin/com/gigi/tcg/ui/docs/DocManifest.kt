// 文档中心章节清单与导航纯函数。
//
// 章节清单与正文分离：这里只声明稳定 id 与 HTML 文件名；正文外置在
// composeResources/files/docs/<lang>/ 下，由 DocRepository 按当前语言读取并解析。

package com.gigi.tcg.ui.docs

import com.gigi.tcg.i18n.AppLanguage

/** 一篇章节清单条目：[id] 稳定标识，[file] 为各语言目录下的 HTML 文件名。 */
data class DocFile(val id: String, val file: String)

object DocManifest {

    /** 章节顺序即目录顺序；新增章节在此追加即可，正文随三语 HTML 同步补齐。 */
    val chapters: List<DocFile> = listOf(
        DocFile("software", "01-software.html"),
        DocFile("tips", "02-tips.html"),
        DocFile("deckbuilder", "03-deckbuilder.html"),
        DocFile("data", "04-data.html"),
        DocFile("update", "05-update.html"),
        DocFile("thanks", "06-thanks.html"),
    )

    /** 语言 → 文档资源子目录（与 composeResources/files/docs/ 下的目录同名）。 */
    fun folderFor(language: AppLanguage): String = when (language) {
        AppLanguage.SimplifiedChinese -> "zh"
        AppLanguage.TraditionalChinese -> "zh-rTW"
        AppLanguage.English -> "en"
    }
}

/** 上一章 / 下一章 / 边界判定纯函数（JVM 单测钉死）。 */
object DocNavigation {

    fun isValid(index: Int, count: Int): Boolean = count > 0 && index in 0 until count

    fun canPrev(index: Int, count: Int): Boolean = isValid(index, count) && index > 0

    fun canNext(index: Int, count: Int): Boolean = isValid(index, count) && index < count - 1

    fun prevIndex(index: Int): Int = (index - 1).coerceAtLeast(0)

    fun nextIndex(index: Int, count: Int): Int = (index + 1).coerceAtMost((count - 1).coerceAtLeast(0))
}
