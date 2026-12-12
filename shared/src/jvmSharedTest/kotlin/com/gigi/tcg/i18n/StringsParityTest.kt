// P1-2：app 的 strings.xml 与 shared 的 composeResources 三语文案**键值一致性**校验（可重复执行）。
//
// 为什么放在测试里而不是 Gradle 任务：它跟单测同一个执行入口（:shared:desktopTest /
// :shared:testDebugUnitTest），谁改文案谁跑测试就会立刻红，不需要额外记住一个任务名。
//
// 校验口径（任一不满足即失败）：
//   ① 三语（values / values-en / values-zh-rTW）在 shared 里的 key 集合必须完全相同；
//   ② app 每个语言的每个 key，都必须在 shared 同语言里存在**且文本逐字相同**；
//   ③ 同一个 key 的占位符集合（%1$s / %d 这类）在 app↔shared 以及三语之间必须一致
//      —— 占位符错位是运行时 String.format 崩溃的经典来源；
//   ④ shared 多出来的 key（P1-2 新增的 p0_*）必须非空，且三语都有值（允许暂用简中，但不得留空）。
//
// 工作目录 = shared 模块根（Gradle 单测默认），故 app 侧路径写 ../app/...。

package com.gigi.tcg.i18n

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StringsParityTest {

    private val localeDirs = listOf("values", "values-en", "values-zh-rTW")

    private val placeholder = Regex("""%(\d+\$)?[a-zA-Z]""")

    private fun appFile(locale: String) = File("../app/src/main/res/$locale/strings.xml")

    private fun sharedFile(locale: String) =
        File("src/commonMain/composeResources/$locale/strings.xml")

    /** name → 文本内容（DOM 已做实体反转义，两侧同一套解析口径 ⇒ 可直接逐字比较） */
    private fun parse(file: File): Map<String, String> {
        assertTrue("找不到文案文件：${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // 纯本地静态文件：禁掉 DTD/外部实体，避免解析器联网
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

    private fun placeholders(text: String): Set<String> =
        placeholder.findAll(text).map { it.value }.toSet()

    /**
     * P3-6-A：AAPT 归一化。
     *
     * Android 的 aapt/aapt2 会把字符串值最外层的一对双引号**剥掉**（引号只用来保护首尾空格），
     * 而 Compose Resources 是**原样读取**、不剥引号 —— 所以同一份 `"• "` 在 Android 上显示
     * `• `，在桌面端会显示 `"• "`（带引号）。修复方向是 shared 侧只写裸值，app 侧继续保留
     * 引号（AAPT 需要它来保空格）。因此这里比较前先把 app 值按 AAPT 的口径归一化，
     * 再与 shared 逐字对比。
     */
    private fun aaptNormalize(text: String): String =
        if (text.length >= 2 && text.startsWith('"') && text.endsWith('"')) {
            text.substring(1, text.length - 1)
        } else {
            text
        }

    @Test
    fun `三语 key 集合完全一致`() {
        val sets = localeDirs.associateWith { parse(sharedFile(it)).keys }
        val reference = sets.getValue("values")
        localeDirs.forEach { locale ->
            val actual = sets.getValue(locale)
            assertEquals(
                "[$locale] key 集合与 values 不一致：缺=${reference - actual} 多=${actual - reference}",
                reference,
                actual,
            )
        }
        println("[P1-2] 三语 key 数：" + localeDirs.joinToString(" / ") { "$it=${sets.getValue(it).size}" })
    }

    @Test
    fun `app 每个 key 在 shared 同语言里逐字存在`() {
        localeDirs.forEach { locale ->
            val app = parse(appFile(locale))
            val shared = parse(sharedFile(locale))
            // 兜底：文案文件被读成空表（路径/编码炸了）会掩盖下面所有断言
            assertTrue("[$locale] app 文案为空，路径或解析有问题", app.isNotEmpty())
            val missing = app.keys - shared.keys
            assertTrue("[$locale] shared 缺失 app 的 key：$missing", missing.isEmpty())

            val mismatched = app
                .mapValues { (_, value) -> aaptNormalize(value) }
                .filter { (key, value) -> shared[key] != value }
                .keys
            assertTrue(
                "[$locale] 文本与 app 不一致的 key（AAPT 归一化后逐字比对失败）：$mismatched",
                mismatched.isEmpty(),
            )
            // P1-4b：不再硬编码 app 键数（V76 删过 1 个键就把 468 写死的断言打红）。
            // 这里的意图只是「app 有一批键、且 shared 一个不漏」，数量以文件为准。
            assertTrue("[$locale] app 键数异常过少：${app.size}", app.size > 400)
        }
        val counts = localeDirs.associateWith { parse(appFile(it)).size }
        assertEquals("三语 app 键数必须一致：$counts", 1, counts.values.toSet().size)
        println("[P1-4b] app 键数（三语一致）：${counts.getValue("values")}")
    }

    @Test
    fun `占位符集合在 app 与 shared 及三语之间一致`() {
        localeDirs.forEach { locale ->
            val app = parse(appFile(locale))
            val shared = parse(sharedFile(locale))
            app.keys.forEach { key ->
                val want = placeholders(app.getValue(key))
                val got = placeholders(shared.getValue(key))
                assertEquals("[$locale] key=$key 的占位符不一致（app=$want shared=$got）", want, got)
            }
        }

        // 三语之间：不同语言的占位符集合必须相同（顺序/个数都不能漂）
        val locales = localeDirs.associateWith { parse(sharedFile(it)) }
        val reference = locales.getValue("values")
        reference.forEach { (key, text) ->
            val want = placeholders(text)
            localeDirs.drop(1).forEach { locale ->
                val got = placeholders(locales.getValue(locale).getValue(key))
                assertEquals("[$locale] key=$key 的占位符与简中不一致（zh=$want other=$got）", want, got)
            }
        }
    }

    @Test
    fun `shared 新增的 key 三语都有非空值`() {
        val appKeys = parse(appFile("values")).keys
        val added = mutableMapOf<String, Int>()
        localeDirs.forEach { locale ->
            val shared = parse(sharedFile(locale))
            val extras = shared.keys - appKeys
            added[locale] = extras.size
            extras.forEach { key ->
                assertTrue(
                    "[$locale] 新增 key=$key 的值不得为空（待翻译也必须先沿用简中）",
                    shared.getValue(key).isNotBlank(),
                )
            }
            assertTrue("[$locale] 新增 key 必须是 P1-2 约定的 p0_ 前缀：$extras", extras.all { it.startsWith("p0_") })
        }
        assertEquals("三语新增 key 数必须一致", 1, added.values.toSet().size)
        println("[P1-2] 新增（待翻译）key 数：" + added.getValue("values"))
    }
}
