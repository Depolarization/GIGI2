// P1-5：桌面 Bug 报告的行为与**红线**验证。
//
// 红线：报告不得含 cookie / token / authorization / bearer / 密码 / 账号 uid / 二维码 payload。
// 因此这里的测试用例**刻意**往假日志里塞满这些东西，再断言它们一个都不出现在成品里。

package com.gigi.tcg.platform

import com.gigi.tcg.AppConfig
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopBugReportTest {

    private val dir: Path = Paths.get("build", "tmp", "p1-5", "bugreport")
    private val activeUid = "261958214"

    @AfterTest
    fun clean() {
        val root = Paths.get("build", "tmp", "p1-5")
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    private fun report(
        tailLines: Int = 80,
        logLines: List<String>? = null,
        rotatedLines: List<String> = emptyList(),
    ): String {
        if (logLines != null) writeLog("logs/gigi.log", logLines)
        if (rotatedLines.isNotEmpty()) writeLog("logs/gigi.log.1", rotatedLines)
        return DesktopBugReport(
            dataDir = dir,
            versionName = "1.0.5",
            versionCode = 6,
            sensitiveValues = { listOf(activeUid) },
            logTailLines = tailLines,
            screenInfo = { "物理 2560x1600 / 逻辑 1463x914（缩放 175%）" },
        ).buildCopyableReport()
    }

    private fun writeLog(relative: String, lines: List<String>) {
        val file = dir.resolve(relative)
        Files.createDirectories(file.parent)
        Files.write(file, (lines.joinToString("\n") + "\n").toByteArray())
    }

    @Test
    fun containsAllRequiredFields() {
        val text = report(logLines = listOf("2026-12-12 10:00:00.000 INFO  [GigiGate] 桌面平台层就绪"))
        assertTrue(text.contains("应用版本：1.0.5（versionCode 6）"), text)
        assertTrue(text.contains("操作系统："), text)
        assertTrue(text.contains("JVM："), text)
        assertTrue(text.contains("屏幕：物理 2560x1600"), text)
        assertTrue(text.contains("数据目录："), text)
        assertTrue(text.contains(dir.toAbsolutePath().toString()), text)
        assertTrue(text.contains("日志末 1 行"), text)
        assertTrue(text.contains("桌面平台层就绪"), text)
    }

    @Test
    fun sensitiveFieldLinesAreDropped() {
        val text = report(
            logLines = listOf(
                "2026-12-12 10:00:00.000 INFO  [GigiGate] 正常一行",
                "2026-12-12 10:00:01.000 DEBUG [GigiNetDiag] uid=$activeUid cookieLen=653",
                "2026-12-12 10:00:02.000 DEBUG [GigiNetDiag] cookie=e_hk4e_token=abcdef123456",
                "2026-12-12 10:00:03.000 DEBUG [Auth] Authorization: Bearer abcdef123456",
                "2026-12-12 10:00:04.000 DEBUG [Qr] qr_payload={\"payload\":\"xyz\"}",
                "2026-12-12 10:00:05.000 DEBUG [Auth] ltoken=deadbeef luid=$activeUid",
                "2026-12-12 10:00:06.000 INFO  [GigiGate] 结尾一行",
            ),
        )
        assertTrue(text.contains("正常一行"), text)
        assertTrue(text.contains("结尾一行"), text)

        val lowered = text.lowercase()
        for (forbidden in listOf("cookie", "token", "authorization", "bearer", "ltoken", "payload", "hk4e", "password")) {
            assertFalse(lowered.contains(forbidden), "报告出现了敏感词 $forbidden：\n$text")
        }
        assertFalse(text.contains(activeUid), "报告出现了账号 uid：\n$text")
        assertFalse(Regex("""(?i)\buid\s*[=:]\s*\d""").containsMatchIn(text), "报告出现了 uid=数字：\n$text")
    }

    @Test
    fun redactsSensitiveValuesAppearingInNormalLines() {
        // 敏感值藏在「看起来正常」的行里（无字段名）也必须被值级抹除
        val text = report(logLines = listOf("2026-12-12 10:00:00.000 INFO [GigiGate] 切换账户 $activeUid 完成"))
        assertFalse(text.contains(activeUid), text)
        assertTrue(text.contains(DesktopBugReport.REDACTED), text)
    }

    @Test
    fun tailIsLimitedAndBackfilledFromRotatedLog() {
        val thousands = (1..100).map { "2026-12-12 10:00:00.000 INFO  [T] line-$it" }
        val limited = report(logLines = thousands)
        assertTrue(limited.contains("日志末 80 行"), limited)
        assertFalse(limited.contains("line-20\n"), limited)
        assertTrue(limited.contains("line-100"), limited)

        // 当前日志只有 5 行 → 从 gigi.log.1 回填到 80 行
        val rotated = (1..100).map { "2026-12-11 09:00:00.000 INFO  [T] old-$it" }
        val backfilled = report(logLines = (1..5).map { "2026-12-12 10:00:00.000 INFO  [T] new-$it" }, rotatedLines = rotated)
        assertTrue(backfilled.contains("日志末 80 行"), backfilled)
        assertTrue(backfilled.contains("new-5"), backfilled)
        assertTrue(backfilled.contains("old-100"), backfilled)
        assertFalse(backfilled.contains("old-20\n"), backfilled)
    }

    @Test
    fun missingLogSaysNoLogs() {
        val text = report()
        assertTrue(text.contains("（暂无日志）"), text)
    }

    @Test
    fun issueUrlEncodesTitleAndBody() {
        val port = DesktopBugReport(
            dataDir = dir,
            versionName = "1.0.5",
            versionCode = 6,
            screenInfo = { "不可用" },
        )
        val url = port.buildIssueUrl("首页空白 & 崩溃")
        assertTrue(url.startsWith("https://github.com/${AppConfig.GITHUB_REPO}/issues/new?"), url)
        assertTrue(url.contains("title=%5B1.0.5%5D%20"), url)
        // RFC3986：空格 %20，& 必须转义（否则 body 会被截断成额外参数）
        assertFalse(url.substringAfter("title=").substringBefore("&body=").contains(" "), url)
        assertTrue(url.contains("&body="), url)
        assertTrue(url.contains("&labels=bug"), url)
        assertFalse(url.contains("+"), "空格应为 %20：$url")
    }

    @Test
    fun defaultLogTailIsEighty() {
        assertEquals(80, DesktopBugReport.DEFAULT_LOG_TAIL_LINES)
    }
}
