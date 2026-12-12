// P2-5：更新下载地址策略的 `.zip` 口径（Windows 包）。
//
// 与 apk 的规则完全对称：只有「GitHub Release 资产 + .zip」才允许套镜像，
// 且必须有 sha256（镜像只能换通道，内容正确性靠摘要兜底）。
// 域名判据仍走 HttpUrl 解析 —— `github.com.evil.com` / `github.com@evil.com` 一律拒绝。

package com.gigi.tcg.data.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateZipPolicyTest {

    private val zip =
        "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-1.0.5-windows.zip"
    private val hash = "b".repeat(64)

    @Test
    fun `GitHub Release 的 zip 资产放行`() {
        assertTrue(UpdateUrlPolicy.isTrustedDownloadUrl(zip))
        // 大小写后缀同样认（workflow 产物名可能带 .ZIP）
        assertTrue(UpdateUrlPolicy.isTrustedDownloadUrl(zip.replace(".zip", ".ZIP")))
        assertTrue(
            UpdateUrlPolicy.isTrustedDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/x.zip",
            ),
        )
    }

    @Test
    fun `zip 的镜像候选顺序与缺 sha256 口径`() {
        assertEquals(
            listOf("https://ghfast.top/$zip", "https://gh-proxy.com/$zip", zip),
            UpdateUrlPolicy.downloadCandidates(zip, hash),
        )
        // 没有 sha256 ⇒ 不套镜像（无法校验的第三方传输没有意义）
        assertEquals(listOf(zip), UpdateUrlPolicy.downloadCandidates(zip, null))
        assertEquals(listOf(zip), UpdateUrlPolicy.downloadCandidates(zip, "   "))
    }

    @Test
    fun `镜像只承载 release 资产 其他 zip 与非 zip 一律不进镜像`() {
        assertTrue(UpdateUrlPolicy.isTrustedDownloadUrl("https://ghfast.top/$zip"))
        // 镜像域名套一个非 release 路径
        assertFalse(UpdateUrlPolicy.isTrustedDownloadUrl("https://ghfast.top/https://github.com/x.zip"))
        // release 资产但是 .exe / 无扩展名：不认
        assertFalse(
            UpdateUrlPolicy.isTrustedDownloadUrl(
                "https://ghfast.top/https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-setup.exe",
            ),
        )
        // 官方 release 的 .exe 同样不套镜像（但仍属可信域名，走直链）
        assertEquals(
            listOf("https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-setup.exe"),
            UpdateUrlPolicy.downloadCandidates(
                "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-setup.exe",
                hash,
            ),
        )
    }

    @Test
    fun `伪装域名仍然拒绝`() {
        assertFalse(UpdateUrlPolicy.isTrustedDownloadUrl("https://github.com.evil.com/a/releases/download/v1/x.zip"))
        assertFalse(UpdateUrlPolicy.isTrustedDownloadUrl("https://github.com@evil.com/x.zip"))
        assertFalse(UpdateUrlPolicy.isTrustedDownloadUrl("http://github.com/Depolarization/GIGI2/releases/download/v1/x.zip"))
        assertFalse(UpdateUrlPolicy.isTrustedDownloadUrl(null))
    }

    @Test
    fun `apk 与 zip 共用同一条 release 资产判据`() {
        val apk = "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/app-release.apk"
        assertEquals(
            listOf("https://ghfast.top/$apk", "https://gh-proxy.com/$apk", apk),
            UpdateUrlPolicy.downloadCandidates(apk, hash),
        )
    }
}
