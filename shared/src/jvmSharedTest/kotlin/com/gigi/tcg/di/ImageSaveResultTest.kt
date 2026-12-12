// P2-4：`ImageSaveResult`（保存结果两分支）的语义锁 + 四个调用点的「取消必须静默」回归锁。
//
// 为什么需要它：桌面接上真文件对话框后，`String?` 里的 null 同时表示「已保存但无句柄」和「用户取消」，
// 前者要提示成功、后者必须完全不出声 —— 两者混在一起就会「点取消也弹已保存」。
// 文本断言防的是后人把 `if (result.announcesSuccess)` 简化回「无条件 show(...)」。

package com.gigi.tcg.di

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSaveResultTest {

    private fun source(relative: String): String {
        val file = File(relative)
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        return file.readText()
    }

    private val cardDetail by lazy {
        source("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/carddetail/CardDetailViewModel.kt")
    }
    private val cardBack by lazy {
        source("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/dialogs/cardback/CardBackDownloadSheet.kt")
    }
    private val loginVm by lazy { source("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/login/LoginViewModel.kt") }
    private val loginScreen by lazy { source("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/login/LoginScreen.kt") }
    private val androidPorts by lazy { source("../app/src/main/java/com/gigi/tcg/di/AndroidPorts.kt") }

    @Test
    fun `cancelled is never announced`() {
        assertFalse(ImageSaveResult.Cancelled.announcesSuccess)
    }

    @Test
    fun `saved with null handle is still a success`() {
        // Android API 24-28：图进了公共目录但没有 MediaStore 条目 ⇒ 只少一个「查看」入口
        assertTrue(ImageSaveResult.Saved(null).announcesSuccess)
    }

    @Test
    fun `saved with handle carries it verbatim`() {
        val saved = ImageSaveResult.Saved("C:/Users/x/Pictures/GIGI/卡面.png")
        assertTrue(saved.announcesSuccess)
        assertEquals("C:/Users/x/Pictures/GIGI/卡面.png", saved.handle)
    }

    @Test
    fun `card detail only toasts inside the announced branch`() {
        val gate = cardDetail.indexOf("if (result.announcesSuccess)")
        assertTrue("CardDetailViewModel 必须先判 announcesSuccess", gate >= 0)
        val toast = cardDetail.indexOf("TOAST_SAVED_TO_ALBUM", gate)
        assertTrue("成功提示必须在 announcesSuccess 分支内", toast > gate)
        val dismiss = cardDetail.indexOf("onSaved()", gate)
        assertTrue("成功回调也必须在同一分支内（取消不关闭对话框）", dismiss > gate)
    }

    @Test
    fun `card back sheet only dismisses on saved`() {
        val branch = cardBack.indexOf("if (result is ImageSaveResult.Saved)")
        assertTrue("CardBackDownloadSheet 必须按 Saved 分支处理", branch >= 0)
        assertTrue("弹层关闭必须发生在 Saved 分支之后", cardBack.indexOf("onDismiss()", branch) > branch)
        assertTrue("取消分支必须有注释/分支说明，不能静默吞掉后无痕迹", cardBack.contains("ImageSaveResult.Cancelled"))
    }

    @Test
    fun `login vm maps cancelled to its own outcome`() {
        assertTrue(loginVm.contains("ImageSaveResult.Cancelled -> QrSaveOutcome.Cancelled"))
        assertTrue("QrSaveOutcome 必须有 Cancelled 分支", loginVm.contains("data object Cancelled : QrSaveOutcome"))
    }

    @Test
    fun `login screen returns early on cancelled`() {
        assertTrue(loginScreen.contains("QrSaveOutcome.Cancelled -> null"))
        assertTrue("取消必须直接返回，不弹 Snackbar", loginScreen.contains("?: return@launch"))
    }

    @Test
    fun `android implementations never report cancelled`() {
        // Android 没有文件对话框 ⇒ 落盘是静默完成的，永远不该产出 Cancelled（行为与文案不变）
        assertFalse(androidPorts.contains("Cancelled"))
        assertTrue(androidPorts.contains("ImageSaveResult.Saved("))
    }
}
