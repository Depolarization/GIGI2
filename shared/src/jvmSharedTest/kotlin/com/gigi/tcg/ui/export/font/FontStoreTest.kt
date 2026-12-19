// 字体下载链路纯函数闸门（报告 §3.6 / §9.3）：
// - 二进制镜像口径：清单带 sha256 才套镜像（githubproxy.cc 优先，官方直链兜底；gh-proxy / ghfast.top 已移出）；
// - 无 sha256 不套镜像，只走官方直链；
// - 不触碰私有目录/env（落盘/自愈由 VM 状态机与真机复核覆盖）。

package com.gigi.tcg.ui.export.font

import com.gigi.tcg.data.github.FontManifestEntry
import com.gigi.tcg.data.github.FontManifestFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FontStoreTest {

    private fun entry(sha: String) = FontManifestEntry(
        fontId = "noto-sans-cjk-sc",
        downloadBaseUrl = "https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/",
        files = listOf(
            FontManifestFile(role = "regular", assetName = "regular.otf", size = 100L, sha256 = sha),
            FontManifestFile(role = "bold", assetName = "bold.otf", size = 100L, sha256 = sha),
        ),
    )

    @Test
    fun `带 sha256 时镜像优先 官方直链兜底`() {
        val candidates = binaryCandidates(entry("abc123"), entry("abc123").files.first())
        // 用户裁定：镜像改走 githubproxy.cc（同 Release 资产）；gh-proxy / ghfast 移除；官方直链兜底
        assertEquals(2, candidates.size)
        assertEquals(
            "https://githubproxy.cc/https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/regular.otf",
            candidates[0],
        )
        assertEquals(
            "https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/regular.otf",
            candidates[1],
        )
        org.junit.Assert.assertFalse("gh-proxy 不得再进候选", candidates.any { it.contains("gh-proxy") })
        org.junit.Assert.assertFalse("ghfast.top 不得再进候选", candidates.any { it.contains("ghfast.top") })
    }

    @Test
    fun `无 sha256 不套镜像 只走官方直链`() {
        val candidates = binaryCandidates(entry(""), entry("").files.first())
        assertEquals(1, candidates.size)
        assertEquals(
            "https://github.com/Depolarization/GIGI2/releases/download/fonts-v1/regular.otf",
            candidates[0],
        )
    }

    @Test
    fun `空 downloadBaseUrl 不产生候选`() {
        val empty = FontManifestEntry(
            fontId = "x",
            downloadBaseUrl = "   ",
            files = listOf(FontManifestFile(role = "regular", assetName = "a.otf", sha256 = "z")),
        )
        assertTrue(binaryCandidates(empty, empty.files.first()).isEmpty())
    }

    @Test
    fun `校验失败走结构化异常 cause 链 不靠文案匹配`() {
        val direct = FontVerifyException("尺寸不符：清单 100 / 实际 99")
        assertTrue(direct.hasVerifyCause())
        val wrapped = java.io.IOException("字体下载失败：wrap", direct)
        assertTrue(wrapped.hasVerifyCause())
        val network = java.io.IOException("HTTP 404")
        org.junit.Assert.assertFalse(network.hasVerifyCause())
    }

    @Test
    fun `异常描述保留类名 即便 message 为 null`() {
        val noMessage = RuntimeException()
        assertEquals("RuntimeException", describeError(noMessage))
        assertEquals("IOException: HTTP 502", describeError(java.io.IOException("HTTP 502")))
    }
}
