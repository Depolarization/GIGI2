// 2026-12-19 minimal 收敛验收锁：扫码登录页布局/按钮/状态交互。
// 口径：QR 固定 256dp 方形（不再整宽 Card）、按钮只用工程内 M3 FilledTonalButton/TextButton
// wrap-content 小尺寸（不再两个整宽 OutlinedButton）、操作按状态显隐、长说明迁入顶栏 Info 入口的说明对话框。
package com.gigi.tcg.ui.login

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginScreenMinimalLayoutTest {

    private val src: String by lazy {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/ui/login/LoginScreen.kt")
        assertTrue("LoginScreen.kt 不存在: ${file.absolutePath}", file.isFile)
        file.readText()
            .replace(Regex("""(?s)/\*.*?\*/"""), " ")
            .replace(Regex("""(?m)//[^\n]*"""), " ")
    }

    @Test
    fun `qr tile is fixed 256dp instead of full-width card`() {
        assertTrue("QR 边长常量 256dp", src.contains("internal val LoginQrTileSize = 256.dp"))
        assertTrue("二维码块圆角常量 20dp", src.contains("internal val LoginQrTileCorner = 20.dp"))
        assertTrue("按固定边长布局", src.contains(".size(LoginQrTileSize)"))
        assertFalse("不得回到整宽 Card", src.contains("Card(Modifier.fillMaxWidth())"))
        assertFalse("不得再用方面比撑满宽度", src.contains("aspectRatio(1f)"))
    }

    @Test
    fun `top bar matches app shell with about info entry and buttons match in-app M3 styles`() {
        assertTrue("顶栏左对齐 TopAppBar", src.contains("TopAppBar("))
        assertFalse("不再用居中顶栏", src.contains("CenterAlignedTopAppBar"))
        assertTrue("顶栏 actions 槽存在", src.contains("actions = {"))
        assertTrue("说明入口用 Info 图标（与「我的」页一致）", src.contains("Icons.Outlined.Info"))
        assertTrue("说明入口无障碍描述走 profile_about_entry", src.contains("profile_about_entry"))
        assertTrue("点击入口打开文档中心", src.contains("DocCenterScreen("))
        assertTrue("保存/失败换码用 FilledTonalButton", src.contains("FilledTonalButton("))
        assertTrue("等待态换码用 TextButton", src.contains("TextButton("))
        assertFalse("不再用整宽药丸 OutlinedButton", src.contains("OutlinedButton"))
        assertFalse("按钮不再 weight(1f) 撑半屏", src.contains(".weight(1f)"))
        assertTrue("内容限宽 420dp 居中", src.contains("widthIn(max = 420.dp)"))
    }

    @Test
    fun `actions follow state and page no longer carries two long descriptions`() {
        assertTrue("Waiting 才显示保存/换码", src.contains("phase == QrPhase.Waiting"))
        assertTrue("Failed 时换码升为 tonal 主动作", src.contains("isFailed = state is LoginUiState.Failed"))
        assertTrue("换码中旧码叠遮罩 + 进度环", src.contains("QrPhase.Refreshing -> {"))
        assertFalse("页面不再渲染服务器范围说明行", src.contains("login_servers_supported"))
        assertFalse("不再把状态与支持范围拼成整段", src.contains("statusBlockText"))
    }
}