// P2-5：桌面更新包下载器（DesktopUpdateDownloader）的单测。
//
// 全部用**本机 HttpServer** + 临时目录，不联网、不弹窗（用户要求不得操作主屏）：
// 覆盖成功（sha 匹配→落盘→选中）、sha 不匹配（删包）、候选回退、同名 -1、
// 传输中断（不留 .part）、以及 enqueue 的「绝不假成功」判据。

package com.gigi.tcg.data.update

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class DesktopUpdateDownloaderTest {

    private val root: Path = Paths.get("build", "tmp", "p2-5", "downloader")
    private val payload = ByteArray(64 * 1024) { (it % 251).toByte() }

    @After
    fun cleanEach() {
        if (!Files.exists(root)) return
        Files.walk(root).use { s -> s.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } } }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun downloader(
        reveal: (Path) -> Boolean = { true },
        downloadsRoot: Path = root.resolve("Downloads"),
    ) = DesktopUpdateDownloader(
        http = OkHttpClient(),
        downloadsRoot = downloadsRoot,
        reveal = reveal,
    )

    private fun url(path: String): String = "http://127.0.0.1:$port$path"

    private fun downloadFolder(): Path = root.resolve("Downloads").resolve("GIGI")

    // ===== 纯函数口径 =====

    @Test
    fun `只有 zip 直链才算本平台资产`() {
        assertTrue(isWindowsZipUrl("https://github.com/x/Download/GIGI-1.0.5-windows.zip"))
        assertTrue(isWindowsZipUrl("https://github.com/x/a.ZIP?token=1#frag"))
        assertFalse(isWindowsZipUrl("https://github.com/x/app-release.apk"))
        assertFalse(isWindowsZipUrl("https://github.com/x/releases/tag/v1.0.5"))
        assertFalse(isWindowsZipUrl("https://github.com/x/download.zip/extra.html"))
        assertFalse(isWindowsZipUrl(null))
        assertFalse(isWindowsZipUrl("  "))
    }

    @Test
    fun `下载文件名带版本与平台后缀`() {
        assertEquals("GIGI-1.0.5-windows.zip", windowsUpdateFileName("1.0.5"))
        assertEquals("GIGI-v1.0.5__beta-windows.zip", windowsUpdateFileName(" v1.0.5 (beta) "))
        assertEquals("GIGI-windows.zip", windowsUpdateFileName(null))
        assertEquals("GIGI-windows.zip", windowsUpdateFileName("   "))
        // 路径分隔符之类必须被清掉，不能借版本号写出目录
        assertEquals("GIGI-.._.._evil-windows.zip", windowsUpdateFileName("../../evil"))
    }

    @Test
    fun `uniqueFile 追加序号且上限不失控`() {
        Files.createDirectories(root.resolve("uniq"))
        val target = root.resolve("uniq").resolve("GIGI-1.0.5-windows.zip")
        assertEquals(target, uniqueFile(target))
        Files.write(target, byteArrayOf(1))
        assertEquals("GIGI-1.0.5-windows-1.zip", uniqueFile(target).fileName.toString())
    }

    // ===== 下载主流程（本机 HttpServer）=====

    @Test
    fun `sha 匹配时落盘并选中`() = runBlocking {
        var revealed: Path? = null
        val result = downloader(reveal = { revealed = it; true })
            .download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", sha256(payload))

        val success = result as? UpdateDownloadResult.Success ?: error("应成功，实际 $result")
        assertEquals(downloadFolder().resolve("GIGI-1.0.5-windows.zip"), success.file)
        assertTrue(Files.readAllBytes(success.file).contentEquals(payload))
        assertEquals("可见结果 = 资源管理器选中该文件", success.file, revealed)
        assertEquals(0L, partCount())
    }

    @Test
    fun `sha 不匹配时删包且不留 part`() = runBlocking {
        val result = downloader().download(
            listOf(url("/ok/GIGI-1.0.5-windows.zip")),
            "1.0.5",
            "c".repeat(64),
        )

        assertTrue("校验失败必须报失败：$result", result is UpdateDownloadResult.Failed)
        assertTrue((result as UpdateDownloadResult.Failed).message.contains("sha256"))
        assertFalse("坏包不能留在下载目录", Files.exists(downloadFolder().resolve("GIGI-1.0.5-windows.zip")))
        assertEquals("临时文件必须清掉", 0L, partCount())
    }

    @Test
    fun `第一个候选 404 时回退到下一个`() = runBlocking {
        val result = downloader().download(
            listOf(url("/missing/GIGI-1.0.5-windows.zip"), url("/ok/GIGI-1.0.5-windows.zip")),
            "1.0.5",
            sha256(payload),
        )
        assertTrue("应回退成功：$result", result is UpdateDownloadResult.Success)
        assertEquals(0L, partCount())
    }

    @Test
    fun `全部候选失败给可读原因`() = runBlocking {
        val result = downloader().download(
            listOf(url("/missing/GIGI-1.0.5-windows.zip"), url("/missing2/GIGI-1.0.5-windows.zip")),
            "1.0.5",
            null,
        )
        val failed = result as? UpdateDownloadResult.Failed ?: error("应失败")
        assertTrue(failed.message, failed.message.contains("HTTP 404"))
        assertTrue("要列出每个候选的失败原因", failed.message.contains("；"))
        assertEquals(0L, partCount())
    }

    @Test
    fun `同名已存在时自动追加序号`() = runBlocking {
        val subject = downloader()
        val first = subject.download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", sha256(payload))
        val second = subject.download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", sha256(payload))

        assertEquals("GIGI-1.0.5-windows.zip", (first as UpdateDownloadResult.Success).file.fileName.toString())
        assertEquals("GIGI-1.0.5-windows-1.zip", (second as UpdateDownloadResult.Success).file.fileName.toString())
    }

    @Test
    fun `传输中断不留 part 也不留成品`() = runBlocking {
        val result = downloader().download(listOf(url("/broken/GIGI-1.0.5-windows.zip")), "1.0.5", null)
        assertTrue("截断响应必须失败：$result", result is UpdateDownloadResult.Failed)
        assertEquals(0L, partCount())
        assertFalse(Files.exists(downloadFolder().resolve("GIGI-1.0.5-windows.zip")))
    }

    @Test
    fun `enqueue 对不可信或非 zip 候选返回 false 不假成功`() {
        val subject = downloader()
        assertFalse(subject.enqueue(emptyList(), "1.0.5", null))
        assertFalse("http 明文不可信", subject.enqueue(listOf(url("/ok/x.zip")), "1.0.5", null))
        assertFalse("apk 不是桌面资产", subject.enqueue(listOf("https://github.com/a/b/releases/download/v1/x.apk"), "1.0.5", null))
        assertFalse("页面 URL 不是资产", subject.enqueue(listOf("https://github.com/a/b/releases/tag/v1"), "1.0.5", null))
    }

    @Test
    fun `enqueue 真正派发后才返回 true`() {
        var dispatched: (suspend () -> Unit)? = null
        var revealed: Path? = null
        val subject = DesktopUpdateDownloader(
            http = OkHttpClient(),
            downloadsRoot = root.resolve("Downloads"),
            reveal = { revealed = it; true },
            dispatch = { block -> dispatched = block },
        )
        val started = subject.enqueue(
            listOf("https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-1.0.5-windows.zip"),
            "1.0.5",
            null,
        )
        assertTrue(started)
        assertTrue("必须真的把下载派发出去（这里不执行，避免联网）", dispatched != null)
        assertNull("派发阶段还没有可见结果", revealed)
    }

    companion object {
        private lateinit var server: HttpServer
        internal var port: Int = 0

        @BeforeClass
        @JvmStatic
        fun start() {
            server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            port = server.address.port
            server.createContext("/ok/") { exchange -> respond(exchange, 200, payloadBytes()) }
            server.createContext("/missing/") { exchange -> respond(exchange, 404, ByteArray(0)) }
            server.createContext("/missing2/") { exchange -> respond(exchange, 404, ByteArray(0)) }
            server.createContext("/broken/") { exchange -> truncate(exchange) }
            server.executor = null
            server.start()
        }

        @AfterClass
        @JvmStatic
        fun stop() {
            server.stop(0)
        }

        private fun payloadBytes(): ByteArray = ByteArray(64 * 1024) { (it % 251).toByte() }

        private fun respond(exchange: HttpExchange, code: Int, body: ByteArray) {
            exchange.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.use { it.write(body) }
            exchange.close()
        }

        /** 声明 64KB 却只写 1KB 就断开 ⇒ 客户端读到 EOF 不完整（模拟传输中断） */
        private fun truncate(exchange: HttpExchange) {
            exchange.sendResponseHeaders(200, 64L * 1024)
            exchange.responseBody.use { out ->
                out.write(ByteArray(1024))
                out.flush()
            }
            exchange.close()
        }
    }

    /** 下载目录里残留的 `.part` 数量（必须恒为 0：要么成功改名，要么失败删掉） */
    private fun partCount(): Long {
        val dir = downloadFolder()
        if (!Files.isDirectory(dir)) return 0
        Files.list(dir).use { list -> return list.filter { it.fileName.toString().endsWith(".part") }.count() }
    }
}
