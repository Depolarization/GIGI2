// P3-6-A：Compose Resources 的字符串值**不剥引号**（与 Android aapt 不同）。
//
// 历史现象：shared 三语 strings.xml 里沿用了 Android 的写法 `"• "` / `"源码仓库："`，
// 桌面端关于页把它们**连引号一起**显示出来（P1-5 的 about.png 可证），英文 `stats_ratio`
// 也会显示成 `" (share x%)"`。修复方式是 shared 三语只写裸值；本测试守住两件事：
//   ① 任何 string 值都不得以 ASCII 双引号开头/结尾（三语全覆盖）；
//   ② `about_bullet` 的首字符是项目符号、**末尾那个空格还在**（现实证）
//      —— 用 DOM 文本 + 运行时 `getString` 两条路径分别验证，避免「XML 里有空格、
//      Compose 解析时被 trim 掉」这类只看静态文件看不出来的问题；
//   ③ 运行时取到的值与 XML 里的值逐字相同（证明没有隐式 trim/normalize）。
//
// 若将来出现空格在运行时丢失的情况，规范做法是把末尾空格写成 `&#160;`（NBSP）而不是
// 让测试放宽 —— 那时 app 侧的 AAPT 归一化比较会同步需要调整。

package com.gigi.tcg.i18n

import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.about_bullet
import com.gigi.tcg.shared.generated.about_bullet_repo
import com.gigi.tcg.shared.generated.about_label_separator
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ComposeStringQuotesTest {

    private val localeDirs = listOf("values", "values-en", "values-zh-rTW")

    private fun sharedFile(locale: String) =
        File("src/commonMain/composeResources/$locale/strings.xml")

    private fun parse(file: File): Map<String, String> {
        assertTrue("找不到文案文件：${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val out = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            val name = element.getAttribute("name")
            if (name.isBlank()) continue
            out[name] = element.textContent.orEmpty()
        }
        return out
    }

    @Test
    fun `三语没有任何 string 值带外层引号`() {
        localeDirs.forEach { locale ->
            val values = parse(sharedFile(locale))
            assertTrue("[$locale] 文案为空，路径或解析有问题", values.isNotEmpty())
            val quoted = values.filterValues { it.startsWith("\"") || it.endsWith("\"") }.keys
            assertTrue(
                "[$locale] 这些 key 的值带 ASCII 引号（Compose Resources 不会剥引号，界面会显示引号）：$quoted",
                quoted.isEmpty(),
            )
            println("[P3-6-A] $locale 共 ${values.size} 条，带引号 0 条")
        }
    }

    @Test
    fun `about_bullet 是符号加尾部空格`() {
        localeDirs.forEach { locale ->
            val bullet = parse(sharedFile(locale)).getValue("about_bullet")
            assertTrue(
                "[$locale] about_bullet 首字符应为项目符号（• 或 -），实际=${bullet.firstOrNull()}",
                bullet.firstOrNull() == '•' || bullet.firstOrNull() == '-',
            )
            assertTrue(
                "[$locale] about_bullet 末尾空格丢了（Compose 会 trim？需改用 &#160;），实际=${bullet.toCharArray().map { it.code }}",
                bullet.endsWith(' '),
            )
            assertFalse("[$locale] about_bullet 不应带引号：$bullet", bullet.contains('"'))
        }
    }

    @Test
    fun `运行期取到的值与 XML 逐字相同且空格未丢`() = runBlocking {
        // 运行时走的是 Compose Resources 自己的 XML 解析 + 资源打包产物：
        // 与 DOM 值逐字比对，能抓到「解析阶段被 trim / 引号未被剥」两类问题。
        // 注意：三语的 separator / repo 本来就没有尾部空格（简中繁中是全角冒号），
        // 所以「尾部空格」只对 about_bullet（三语都是符号+空格）做硬断言，
        // 其余 key 用「运行期值必须逐字等于三语 XML 之一」来兜。
        val bulletRuntime = getString(Res.string.about_bullet)
        val separatorRuntime = getString(Res.string.about_label_separator)
        val repoRuntime = getString(Res.string.about_bullet_repo)

        assertFalse("运行期 about_bullet 带引号：$bulletRuntime", bulletRuntime.contains('"'))
        assertTrue(
            "运行期 about_bullet 首字符不是项目符号：$bulletRuntime",
            bulletRuntime.firstOrNull() == '•' || bulletRuntime.firstOrNull() == '-',
        )
        assertTrue(
            "运行期 about_bullet 末尾空格丢失（应改 &#160;）：${bulletRuntime.toCharArray().map { it.code }}",
            bulletRuntime.endsWith(' '),
        )

        fun candidates(key: String): Set<String> =
            localeDirs.map { parse(sharedFile(it)).getValue(key) }.toSet()

        mapOf(
            "about_bullet" to bulletRuntime,
            "about_label_separator" to separatorRuntime,
            "about_bullet_repo" to repoRuntime,
        ).forEach { (key, runtime) ->
            assertFalse("运行期 $key 带引号：$runtime", runtime.contains('"'))
            val expected = candidates(key)
            assertTrue(
                "运行期 $key=$runtime 与三语 XML 任一值都不相等（存在隐式 trim/normalize）：$expected",
                runtime in expected,
            )
        }
        println("[P3-6-A] runtime about_bullet=$bulletRuntime  separator=$separatorRuntime  repo=$repoRuntime")
    }
}
