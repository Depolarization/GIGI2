// P2-3：AppImage 壳的「占位 / 失败态」回归锁。
// 壳是 commonMain 唯一一处静态图语义：Loading ⇒ shimmer（或静态底）、Error ⇒ 失败图标、
// Success ⇒ 什么也不叠。三个分支一旦被删/被并，用户看到的就是空白格 —— 与 P2-3 之前
// 桌面「GIF 无解码器时整片空白」是同一类故障。
//
// 与 AppImageDrawOrderTest 同风格：对真实源码做文本断言，锁住结构而不是像素。
package com.gigi.tcg.ui.components

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class AppImagePlaceholderTest {

    private val src: String by lazy {
        val file = File("src/commonMain/kotlin/com/gigi/tcg/ui/components/AppImage.kt")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        file.readText()
    }

    /** 不变量 1：三态齐全，且 Loading 有 shimmer / 静态底两种表达 */
    @Test
    fun allThreePhasesAreHandled() {
        assertTrue(src.contains("RemoteImagePhase.Success ->"))
        assertTrue(src.contains("RemoteImagePhase.Error -> LoadFailurePlaceholder()"))
        assertTrue(src.contains("RemoteImagePhase.Loading -> if (shimmer) ShimmerPlaceholder() else StaticPlaceholder()"))
    }

    /** 不变量 2：换 model 必须重置相位（否则复用到下一张卡会先显示上一张的成功态） */
    @Test
    fun phaseResetsOnModelChange() {
        assertTrue("phase 必须以 model 为 key", src.contains("var phase by remember(model)"))
        assertTrue(src.contains("RemoteImagePhase.Loading"))
    }

    /** 不变量 3：平台实现必须无条件绘制（SizeResolver 死锁），壳不得包成 if(success) */
    @Test
    fun platformImageIsAlwaysComposed() {
        val callPos = src.indexOf("PlatformRemoteImage(")
        val whenPos = src.indexOf("when (phase)")
        assertTrue("应调用 PlatformRemoteImage", callPos >= 0)
        assertTrue("应先无条件调用平台实现，再叠占位", whenPos > callPos)
    }

    /** 不变量 4：换 model 时平台侧必须随 key 重建，避免缓存命中时 Success→Success 漏报导致卡 Loading 闪烁 */
    @Test
    fun platformImageIsKeyedByModel() {
        val keyPos = src.indexOf("key(model)")
        val callPos = src.indexOf("PlatformRemoteImage(")
        assertTrue("应使用 key(model) 包住平台取图", keyPos >= 0)
        assertTrue("key(model) 必须在 PlatformRemoteImage 调用之前", keyPos < callPos)
    }

    /** 不变量 5：shimmer 亮带必须与底色合成成不透明色，避免透出底层卡图造成闪烁观感 */
    @Test
    fun shimmerBandIsOpaque() {
        assertTrue("亮带必须 compositeOver(base) 保持不透明", src.contains("compositeOver(base)"))
        assertTrue("不得直接把半透明 onSurface 放进渐变", !src.lines().any {
            it.contains("val highlight") && it.contains("copy(alpha") && !it.contains("compositeOver")
        })
    }
}
