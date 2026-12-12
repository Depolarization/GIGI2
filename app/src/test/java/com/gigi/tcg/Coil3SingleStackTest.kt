// P2-3：Coil 单栈回归锁（:app 侧）。
//
// 三段断言：
// 1. :app 源码里不得再出现 coil2 的 `import coil.`（迁移漏一个文件 = 两套静态图栈并存）；
// 2. GigiApp 必须实现 coil3 的 SingletonImageLoader.Factory 并注册 GifDecoder（动图解码器漏注册
//    ⇒ GIF 卡面回落到失败占位，V10-D 修过一次的老问题）；
// 3. 依赖声明必须三件同版本 3.2.0（app 与 shared 都查），且不得残留 `io.coil-kt:coil-` 坐标。
package com.gigi.tcg

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Coil3SingleStackTest {

    private val appMain: File = File("src/main/java")
    private val appGradle: File = File("build.gradle.kts")
    private val sharedGradle: File = File("../shared/build.gradle.kts")

    @Test
    fun appSourcesHaveNoCoil2Imports() {
        val offenders = appMain.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.readLines().any { it.startsWith("import coil.") } }
            .map { it.path }
            .toList()
        assertTrue(":app 仍有 coil2 的 import（双栈）：$offenders", offenders.isEmpty())
    }

    @Test
    fun gigiAppRegistersGifDecoderOnCoil3() {
        val src = File("src/main/java/com/gigi/tcg/GigiApp.kt").readText()
        assertTrue("必须实现 coil3 的 SingletonImageLoader.Factory", src.contains("SingletonImageLoader.Factory"))
        assertTrue("必须引用 coil3 的 GifDecoder", src.contains("coil3.gif.GifDecoder"))
        assertTrue("必须注册 GifDecoder.Factory()", src.contains("add(GifDecoder.Factory())"))
        assertTrue("不得回退到 coil2 的 ImageLoaderFactory", !src.contains("coil.ImageLoaderFactory"))
    }

    @Test
    fun coil3DependenciesAreSingleVersion() {
        listOf(appGradle, sharedGradle).forEach { file ->
            val text = file.readText()
            assertTrue("${file.path} 缺少 coil-compose 3.2.0", text.contains("io.coil-kt.coil3:coil-compose:3.2.0"))
            assertTrue("${file.path} 缺少 coil-network-okhttp 3.2.0", text.contains("io.coil-kt.coil3:coil-network-okhttp:3.2.0"))
            assertTrue("${file.path} 缺少 coil-gif 3.2.0", text.contains("io.coil-kt.coil3:coil-gif:3.2.0"))
            val coil2 = Regex("""io\.coil-kt:coil-""").findAll(text).count()
            assertEquals("${file.path} 仍残留 coil2 坐标", 0, coil2)
        }
    }
}
