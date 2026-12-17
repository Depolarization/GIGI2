// P2-7 桌面壳的闸门测试：键盘 / 深色跟随 / 尺寸 / 单实例 / 关窗。
//
// 口径照抄工程既有 SourceGate 惯例：剥注释后断言符号存在或不存在 —— 改坏了必红，还原必绿，
// 且不需要真窗（本轮禁开）。桌面上「手动按一下 Enter」这类操作留 P3 干净机。
package com.gigi.tcg.ui.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopShellGateTest {

    private fun code(relativePath: String): String {
        val file = File(relativePath)
        assertTrue("找不到源码文件：${file.absolutePath}", file.isFile)
        return file.readText()
            .replace(Regex("""(?s)/\*.*?\*/"""), "")
            .replace(Regex("""(?m)^\s*//.*$"""), "")
    }

    // ---------- A. 键盘 ----------

    @Test
    fun `桌面键盘修饰符先判平台再挂 onPreviewKeyEvent`() {
        val src = code("src/commonMain/kotlin/com/gigi/tcg/ui/components/DesktopKeyModifiers.kt")
        assertTrue("必须按 isDesktop 门控", src.contains("LocalPlatform.current.isDesktop"))
        assertTrue("门控成立后必须用 onPreviewKeyEvent（硬件键才收得到）", src.contains("onPreviewKeyEvent"))
        assertTrue("必须只处理 KeyDown，避免一次按键触发两遍", src.contains("KeyEventType.KeyDown"))
        assertTrue("必须经纯函数判定键位", src.contains("desktopKeyIntent("))
        assertTrue("提交后要清焦点", src.contains("focusManager.clearFocus()"))
        // 门控在前：非桌面直接返回原 Modifier
        assertTrue("非桌面必须原样返回 Modifier", src.contains("isDesktop) return this"))
    }

    @Test
    fun `搜索框桌面接入 onSubmit 且手机 IME 入口保持`() {
        val src = code("src/commonMain/kotlin/com/gigi/tcg/ui/components/CompactSearchField.kt")
        assertTrue("必须开放 onSubmit 参数", src.contains("onSubmit: (() -> Unit)? = null"))
        assertTrue("必须挂桌面键盘修饰符", src.contains("desktopKeyHandling("))
        assertTrue("Esc 必须清空输入", src.contains("""onClear = { onValueChange("") }"""))
        assertTrue("既有 IME 入口不能动", src.contains("keyboardActions = keyboardActions"))
        assertFalse("Android 侧不能直接挂 onPreviewKeyEvent", src.contains("onPreviewKeyEvent"))
    }

    @Test
    fun `UID 查询页与导入对话框都有 Enter 提交与 Esc 清空`() {
        // 2026-12-15：UID 查询从对话框改成独立页面（playerdetail/PlayerQueryDialog.kt 已删），
        // 键盘语义随之搬到 PlayerQueryRoute —— Enter 提交查询、Esc 清空输入框。
        val query = code(
            "src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/playerquery/PlayerQueryRoute.kt",
        )
        assertTrue("UID 框要挂键盘修饰符", query.contains("desktopKeyHandling("))
        assertTrue("Enter 必须走 submit()", query.contains("onSubmit = submit"))
        assertTrue("Esc 必须清空输入", query.contains("onClear ="))
        assertFalse("旧对话框不得复活", File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/dialogs/playerdetail/PlayerQueryDialog.kt").isFile)

        val import = code("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/deckbuilder/DeckImportDialog.kt")
        assertTrue("导入框要挂键盘修饰符", import.contains("desktopKeyHandling("))
        assertTrue("Enter 必须走既有 submit()", import.contains("onSubmit = { submit() }"))
        assertTrue("Esc 必须走既有 onDismiss", import.contains("onClear = onDismiss"))
    }

    // ---------- B. 深色跟随 ----------

    @Test
    fun `桌面根用 GigiTheme 跟随系统深浅`() {
        val src = code("src/desktopMain/kotlin/com/gigi/tcg/desktop/DesktopAppRoot.kt")
        assertTrue("必须走 GigiTheme(darkTheme=…)", src.contains("GigiTheme(darkTheme = dark)"))
        assertFalse("不得再硬编码深色板", src.contains("darkColorScheme()"))
        assertTrue("必须轮询桌面主题", src.contains("DesktopSystemTheme.isDark()"))
        assertTrue("必须有轮询间隔", src.contains("POLL_INTERVAL_MS"))
    }

    @Test
    fun `注册表读取用 Advapi32Util 且异常回落`() {
        val src = code("src/desktopMain/kotlin/com/gigi/tcg/desktop/DesktopSystemTheme.kt")
        assertTrue(src.contains("Advapi32Util.registryGetIntValue"))
        assertTrue(src.contains("Themes\\\\Personalize").or(src.contains("Themes\\Personalize")))
        assertTrue(src.contains("AppsUseLightTheme"))
        assertTrue("读失败必须吞掉回落", src.contains("getOrNull()"))
        assertTrue("0 才是深色", src.contains("value == 0"))
    }

    // ---------- C. 尺寸 / 探针 ----------

    @Test
    fun `入口用纯函数算尺寸并提供无窗口探针`() {
        val src = code("../desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt")
        assertTrue("尺寸必须走 clampWindowSize", src.contains("clampWindowSize("))
        assertTrue("必须提供 --ui-probe", src.contains("\"--ui-probe\""))
        assertTrue("必须提供 --instance-probe", src.contains("\"--instance-probe\""))
        assertTrue("探针要记录工作区", src.contains("maximumWindowBounds"))
        assertTrue("探针要记录 DPI", src.contains("sun.java2d.uiScale"))
        assertTrue("最小尺寸沿用 960x640", src.contains("MIN_WINDOW_WIDTH") && src.contains("MIN_WINDOW_HEIGHT"))
    }

    @Test
    fun `再次点当前 tab 弹回根页`() {
        val src = code("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/navigation/GigiNavHost.kt")
        assertTrue("必须有 onTabClick 统一入口", src.contains("val onTabClick"))
        assertTrue("同 tab 再点必须 popBackStack 到根", src.contains("popBackStack(route, inclusive = false)"))
        assertTrue("Rail 与底部 Tab 都必须走 onTabClick", src.split("onClick = { onTabClick(dest.route) }").size >= 3)
    }

    // ---------- D. 单实例 ----------

    @Test
    fun `单实例用 mutex 且失败也放行`() {
        val src = code("src/desktopMain/kotlin/com/gigi/tcg/desktop/DesktopSingleInstance.kt")
        assertTrue("必须 CreateMutexW", src.contains("Kernel32.INSTANCE.CreateMutex"))
        assertTrue("必须判 ERROR_ALREADY_EXISTS", src.contains("ERROR_ALREADY_EXISTS"))
        assertTrue("必须找窗并前置", src.contains("FindWindow") && src.contains("SetForegroundWindow"))
        assertTrue("必须还原窗口", src.contains("SW_RESTORE"))
        assertTrue("拿不到 mutex 按唯一实例继续", src.contains("return SingleInstanceResult.Primary(null)"))
    }

    @Test
    fun `main 在 application 之前判单实例`() {
        val src = code("../desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt")
        val acquireAt = src.indexOf("DesktopSingleInstance().acquire()")
        val appAt = src.indexOf("application {")
        assertTrue("必须先抢 mutex", acquireAt > 0)
        assertTrue("application{} 必须在单实例判定之后", appAt > acquireAt)
        assertTrue("第二实例直接返回，不进 Compose", src.contains("SingleInstanceResult.Secondary"))
    }

    // ---------- E. 关窗 ----------

    @Test
    fun `关窗不再直接 exitApplication`() {
        val src = code("../desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt")
        assertFalse("禁止裸 exitApplication 作为 onCloseRequest", src.contains("onCloseRequest = ::exitApplication"))
        assertTrue("必须走确认 + 排空编排", src.contains("confirmAndDrainClose("))
        assertTrue("确认框用 Swing", src.contains("JOptionPane.showConfirmDialog"))
        assertTrue("等待上限沿用常量", src.contains("CLOSE_DRAIN_TIMEOUT_MS") || src.contains("timeoutMs"))
        assertTrue("退出要回到 EDT", src.contains("exitApplication()"))
    }

    @Test
    fun `导出与下载都登记活跃任务`() {
        val exporter = code("src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopStatsExport.kt")
        assertTrue("统计/卡组导出共用落盘点必须登记", exporter.contains("DesktopWork.begin("))

        val downloader = code("src/desktopMain/kotlin/com/gigi/tcg/data/update/DesktopUpdateDownloader.kt")
        assertTrue("下载必须登记", downloader.contains("DesktopWork.begin("))
        assertTrue("取消要能打断协程", downloader.contains("job?.cancel()"))
        assertTrue("取消后仍要删 .part", downloader.contains("CancellationException"))
    }
}
