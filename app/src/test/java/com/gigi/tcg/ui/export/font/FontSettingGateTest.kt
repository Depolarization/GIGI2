// 字体设置源码闸门（报告 §3.9 / §9.3 FontSettingGateTest）。
//
// 1. UI 文案只能由 [FontSettingState] 推导，禁止用「用户点过的 id」直接渲染；
// 2. Android 字体可用分支关闭伪粗体（isFakeBoldText = false），不得回到 true；
// 3. 全仓主源码不存在 hasGlyph / unicharToGlyph 一类缺字检测调用。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.sourceText
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontSettingGateTest {

    private val settingsEntries =
        sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/SettingsEntries.kt")

    @Test
    fun `UI 文案由字体状态推导 不直接渲染选中 id`() {
        assertTrue("条目文案必须接 FontSettingState", settingsEntries.contains("FontSettingState"))
        assertTrue("尾随文案必须由 effectiveChoice 推导", settingsEntries.contains("effectiveChoice"))
        // 不得在 UI 层把 prefs 记的裸 id 当文案输出
        assertFalse("UI 不得直接引用 prefChoice 原始 id 渲染文案", settingsEntries.contains("prefChoice"))
        assertFalse("UI 不得出现裸 fontId 字段渲染", settingsEntries.contains("fontId"))
    }

    @Test
    fun `设置条目纯名称展示 无许可图标弹窗 无副标题`() {
        // 许可声明并入「关于」：设置条目不得再挂 Info 图标 / 许可对话框 / 许可文案
        assertFalse("条目不得出现 Info 图标", settingsEntries.contains("Icons.Outlined.Info"))
        assertFalse("条目不得出现 licenseOpen 许可弹窗", settingsEntries.contains("licenseOpen"))
        assertFalse("条目不得渲染 font_license_notice", settingsEntries.contains("font_license_notice"))
        assertFalse("条目不得带 subtitle 说明文本", settingsEntries.contains("subtitle"))
        // 关于页正文承接字体许可声明
        val aboutScreen =
            sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/about/AboutScreen.kt")
        assertTrue("关于页必须展示字体许可声明", aboutScreen.contains("font_license_notice"))
    }

    @Test
    fun `Android 渲染关闭伪粗体 字体可用分支 isFakeBoldText 为 false`() {
        val renderer = sourceText("src/main/java/com/gigi/tcg/ui/export/DeckImageRenderer.kt")
        assertTrue("标题/页脚 Paint 必须关闭伪粗体", renderer.contains("isFakeBoldText = false"))
        assertFalse("不得再开启伪粗体", renderer.contains("isFakeBoldText = true"))
    }

    @Test
    fun `字体下载在 IO 线程执行 不在主线程同步 OkHttp`() {
        // 真机 bug：viewModelScope.launch(Main) 里直接跑阻塞 OkHttp → NetworkOnMainThreadException
        val store = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontStore.kt")
        assertTrue(
            "downloadEntry 必须 withContext(Dispatchers.IO)",
            Regex("""suspend fun downloadEntry\([\s\S]{0,400}?withContext\(Dispatchers\.IO\)""")
                .containsMatchIn(store),
        )
        val vm = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontSettingsViewModel.kt")
        assertTrue("requestNotoSans 必须切换到 Dispatchers.IO", vm.contains("withContext(Dispatchers.IO)"))
        assertTrue("导出字体 VM 引入 Dispatchers", vm.contains("import kotlinx.coroutines.Dispatchers"))
        // 结构化校验失败判定替代文案匹配；原始异常消息不再上屏
        assertTrue("VerifyFailed 必须走 hasVerifyCause", vm.contains("hasVerifyCause()"))
        assertFalse("不得再靠中文「尺寸」判校验失败", vm.contains("\"尺寸\""))
        assertFalse("不得再靠 sha256 字面文案判校验失败", vm.contains("contains(\"sha256\""))
        assertFalse("不得再硬编码「清单不可达」上屏", vm.contains("\"清单不可达\""))
        // 真机反馈：确认框打开时清单还没回来会显示「约 — MiB」；打开即 ensureManifest 补拉
        assertTrue("VM 必须提供 ensureManifest()", vm.contains("fun ensureManifest()"))
        assertTrue(
            "确认框打开时必须调用 viewModel.ensureManifest()",
            settingsEntries.contains("viewModel.ensureManifest()"),
        )
    }

    @Test
    fun `本地字体名称对话框 错误视图走 isError supportingText 不弹 Toast`() {
        assertTrue("名称输入框必须用 isError", settingsEntries.contains("isError = error != null"))
        assertTrue("错误文案必须走 supportingText", settingsEntries.contains("supportingText"))
        assertFalse("不得弹 Toast", settingsEntries.contains("showToast"))
        assertFalse("不得调用 Toast.makeText", settingsEntries.contains("Toast.makeText"))
        assertFalse("不得引入 android.widget.Toast", settingsEntries.contains("import android.widget.Toast"))
    }

    @Test
    fun `本地字体显示名上限常量为 6 码点`() {
        val localFonts =
            sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/LocalFonts.kt")
        assertTrue("显示名上限必须为 6 个码点", localFonts.contains("MAX_LOCAL_FONT_NAME_CODE_POINTS: Int = 6"))
    }

    @Test
    fun `本地字体落盘在 IO 线程执行 不在主线程写私有目录`() {
        val vm = sourceText("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/font/FontSettingsViewModel.kt")
        assertTrue("confirmLocalFont 必须切 Dispatchers.IO", vm.contains("withContext(Dispatchers.IO)"))
        assertTrue("VM 引入 Dispatchers", vm.contains("import kotlinx.coroutines.Dispatchers"))
    }

    @Test
    fun `导出字体偏好键字面量仅封装文件出现`() {
        val roots = listOf(
            File("src/main/java"),
            File("../shared/src/jvmSharedMain/kotlin"),
            File("../shared/src/desktopMain/kotlin"),
            File("../shared/src/commonMain/kotlin"),
        )
        roots.forEach { root ->
            if (!root.exists()) return@forEach
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                if (text.contains("deck_export_font_id")) {
                    assertTrue("字面量只允许在 FontSettings.kt 封装文件", file.name == "FontSettings.kt")
                }
            }
        }
    }

    @Test
    fun `全仓主源码不存在缺字检测调用`() {
        val roots = listOf(
            File("src/main/java"),
            File("../shared/src/jvmSharedMain/kotlin"),
            File("../shared/src/desktopMain/kotlin"),
            File("../shared/src/commonMain/kotlin"),
        )
        roots.forEach { root ->
            if (!root.exists()) return@forEach
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                assertFalse("不得出现 hasGlyph 缺字检测：${file.name}", text.contains("hasGlyph"))
                assertFalse("不得出现 unicharToGlyph 缺字检测：${file.name}", text.contains("unicharToGlyph"))
            }
        }
    }
}
