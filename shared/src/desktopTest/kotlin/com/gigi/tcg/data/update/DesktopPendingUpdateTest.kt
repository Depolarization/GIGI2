// S6：待应用更新记录（pending）的纯函数 / 防呆 / 属性序列化 / 脚本内容 / 落盘往返单测。
//
// 与 DesktopUpdateDownloaderTest 同一套口径：本机 HttpServer + 临时目录，不联网、不弹窗。
// 不跑 gradle；本文件只做静态自检（断言逐条列在回报里）。

package com.gigi.tcg.data.update

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class DesktopPendingUpdateTest {

    private val root: Path = Paths.get("build", "tmp", "s6", "pending")
    private val payload = ByteArray(64 * 1024) { (it % 251).toByte() }

    @After
    fun cleanEach() {
        if (!Files.exists(root)) return
        Files.walk(root).use { s -> s.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } } }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun downloadsRoot(): Path = root.resolve("Downloads")

    private fun zipFile(name: String): Path =
        downloadsRoot().resolve(UPDATE_DOWNLOAD_DIR_NAME).resolve(name)

    // ===== Properties 序列化 =====

    @Test
    fun `properties 往返保留 Windows 反斜杠路径`() {
        val pending = PendingUpdate(
            zipPath = Paths.get("D:\\Downloads\\GIGI\\GIGI-1.0.5-windows.zip"),
            targetDir = Paths.get("D:\\Program Files\\GIGI"),
            version = "1.0.5",
            sha256 = "b".repeat(64),
        )
        val text = encodePendingProperties(pending)
        val decoded = decodePendingProperties(text) ?: error("应能读回")

        assertEquals(pending.zipPath, decoded.zipPath)
        assertEquals(pending.targetDir, decoded.targetDir)
        assertEquals("1.0.5", decoded.version)
        assertEquals("b".repeat(64), decoded.sha256)
        assertEquals(PendingUpdate.STATUS_PENDING, decoded.status)
        assertNull(decoded.errorMessage)
    }

    @Test
    fun `等号冒号反斜杠都能往返`() {
        // 合法 Windows 形态：盘符冒号、反斜杠、空格、中文、文件名段里的 `=`；避免文件名段出现 `:`（非法）
        val pending = PendingUpdate(
            zipPath = Paths.get("C:\\Program Files\\GIGI\\GIGI 1.0.5 包 x=y.zip"),
            targetDir = Paths.get("C:\\GIGI"),
            version = "1.0.5",
            sha256 = null,
        )
        val decoded = decodePendingProperties(encodePendingProperties(pending)) ?: error("应能读回")
        assertEquals(pending.zipPath.toAbsolutePath().normalize(), decoded.zipPath.toAbsolutePath().normalize())
        assertNull(decoded.sha256)
    }

    @Test
    fun `损坏与缺关键字段返回 null`() {
        assertNull(decodePendingProperties(""))
        assertNull(decodePendingProperties("# 只有注释\n"))
        assertNull(decodePendingProperties("zipPath=C:\\only-zip.zip"))
        assertNull(decodePendingProperties("targetDir=C:\\only-target"))
    }

    @Test
    fun `结果文件解析成功失败与空文本`() {
        assertEquals("applied" to "覆盖成功", parsePendingResult("status=applied\nmessage=覆盖成功"))
        val failed = parsePendingResult("status=failed\nmessage=解压失败: 占用")
        assertEquals("failed", failed?.first)
        assertEquals("解压失败: 占用", failed?.second)
        assertNull(parsePendingResult(null))
        assertNull(parsePendingResult("   "))
        assertNull(parsePendingResult("status="))
    }

    // ===== 目标目录防呆 =====

    @Test
    fun `含 GIGI_exe 的目录通过防呆`() {
        val installDir = Files.createDirectories(root.resolve("install-ok"))
        Files.writeString(installDir.resolve("GIGI.exe"), "fake", StandardCharsets.UTF_8)
        assertTrue(validateTargetDir(installDir) is TargetDirCheck.Ok)
    }

    @Test
    fun `盘符根与空目录被拒绝`() {
        val rootPath = Paths.get("").toAbsolutePath().root ?: error("当前平台没有根路径")
        when (val check = validateTargetDir(rootPath)) {
            is TargetDirCheck.Invalid -> assertTrue(check.reason.contains("盘符根"))
            TargetDirCheck.Ok -> error("根目录必须被拒")
        }
        // 空路径归一化后指向工作目录，缺 GIGI.exe ⇒ 防呆拒绝（安全失败）
        val blank = Paths.get("")
        assertTrue(validateTargetDir(blank) is TargetDirCheck.Invalid)
    }

    @Test
    fun `目录存在但缺 exe 被拒绝`() {
        val noExe = Files.createDirectories(root.resolve("install-noexe"))
        when (val check = validateTargetDir(noExe)) {
            is TargetDirCheck.Invalid -> assertTrue(check.reason.contains("GIGI.exe"))
            TargetDirCheck.Ok -> error("缺 exe 必须被拒")
        }
    }

    // ===== ZIP 位置防呆 =====

    @Test
    fun `ZIP 落在 Downloads GIGI 目录通过 其他位置拒绝`() {
        val ok = zipFile("GIGI-1.0.5-windows.zip")
        assertTrue(validateZipLocation(ok, downloadsRoot()))
        // Downloads 根下不算
        assertFalse(validateZipLocation(downloadsRoot().resolve("GIGI-1.0.5-windows.zip"), downloadsRoot()))
        // 目录外不算
        assertFalse(validateZipLocation(root.resolve("elsewhere").resolve("x.zip"), downloadsRoot()))
    }

    // ===== 安装目录反推 =====

    @Test
    fun `由 codeSource 反推安装目录`() {
        val jar = Paths.get("D:\\GIGI\\app\\gigi.jar")
        assertEquals(Paths.get("D:\\GIGI"), resolveInstallDir(jar))
        val classes = Paths.get("D:\\GIGI\\app\\classes")
        assertEquals(Paths.get("D:\\GIGI"), resolveInstallDir(classes))
    }

    // ===== helper 脚本内容 =====

    @Test
    fun `脚本包含等待超时 exe 防呆位置校验与成败日志`() {
        val pending = PendingUpdate(
            zipPath = zipFile("GIGI-1.0.5-windows.zip"),
            targetDir = Paths.get("D:\\GIGI"),
            version = "1.0.5",
            sha256 = "b".repeat(64),
        )
        val logFile = root.resolve("logs").resolve("update-apply.log")
        val resultFile = root.resolve("pending_update.result")
        val script = buildApplyScript(pending, pid = 4321, logFile = logFile, resultFile = resultFile, timeoutSeconds = 120)

        assertTrue(script, script.contains("\$MainPid = 4321"))
        assertTrue(script, script.contains("Get-Process -Id \$MainPid"))
        assertTrue(script, script.contains("\$TimeoutSeconds = 120"))
        assertTrue(script, script.contains("超时 \$TimeoutSeconds 秒等待主进程退出，强制继续覆盖"))
        assertTrue(script, script.contains("Join-Path \$TargetDir \$ExeName"))
        assertTrue(script, script.contains("GIGI.exe"))
        assertTrue(script, script.contains("Downloads[\\\\/]GIGI[\\\\/]"))
        assertTrue(script, script.contains("Expand-Archive"))
        assertTrue(script, script.contains("更新覆盖成功"))
        assertTrue(script, script.contains("覆盖失败"))
        assertTrue(script, script.contains(logFile.toAbsolutePath().toString()))
        assertTrue(script, script.contains(resultFile.toAbsolutePath().toString()))
    }

    @Test
    fun `psQuote 单引号翻倍转义`() {
        assertEquals("'C:\\GIGI'", psQuote("C:\\GIGI"))
        assertEquals("'it''s'", psQuote("it's"))
    }

    // ===== 落盘存储往返 =====

    @Test
    fun `store 写入读回标记失败清除`() {
        val dataDir = Files.createDirectories(root.resolve("data"))
        val store = DesktopPendingUpdateStore(dataDir)
        val pending = PendingUpdate(
            zipPath = zipFile("GIGI-1.0.5-windows.zip"),
            targetDir = root.resolve("install-ok").also { Files.createDirectories(it) },
            version = "1.0.5",
            sha256 = "c".repeat(64),
        )
        store.write(pending)
        val read = store.read() ?: error("应读回")
        assertEquals(
            pending.zipPath.toAbsolutePath().normalize(),
            read.zipPath.toAbsolutePath().normalize(),
        )
        assertEquals(PendingUpdate.STATUS_PENDING, read.status)

        store.markFailed("解压被占用")
        val failed = store.read() ?: error("应读回")
        assertEquals(PendingUpdate.STATUS_FAILED, failed.status)
        assertEquals("解压被占用", failed.errorMessage)

        store.clear()
        assertNull(store.read())
    }

    // ===== 下载器集成（本机 HttpServer） =====

    @Test
    fun `sha 匹配且防呆通过后登记 pending`() = runBlocking {
        val dataDir = Files.createDirectories(root.resolve("data-ok"))
        val installDir = Files.createDirectories(root.resolve("install-ok-2"))
        Files.writeString(installDir.resolve("GIGI.exe"), "fake", StandardCharsets.UTF_8)

        val subject = DesktopUpdateDownloader(
            http = OkHttpClient(),
            downloadsRoot = downloadsRoot(),
            reveal = { true },
            dataDir = dataDir,
            installDirResolver = { installDir },
        )
        val result = subject.download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", sha256(payload))
        val success = result as? UpdateDownloadResult.Success ?: error("应成功：$result")
        assertNotNull(success.pending)
        assertEquals(
            installDir.toAbsolutePath().normalize(),
            success.pending!!.targetDir.toAbsolutePath().normalize(),
        )
        assertEquals("1.0.5", success.pending!!.version)
        assertEquals(
            zipFile("GIGI-1.0.5-windows.zip").toAbsolutePath().normalize(),
            success.pending!!.zipPath.toAbsolutePath().normalize(),
        )

        val onDisk = DesktopPendingUpdateStore(dataDir).read() ?: error("pending 必须落盘")
        assertEquals(PendingUpdate.STATUS_PENDING, onDisk.status)
    }

    @Test
    fun `无 sha256 不登记自动覆盖`() = runBlocking {
        val dataDir = Files.createDirectories(root.resolve("data-nosha"))
        val installDir = Files.createDirectories(root.resolve("install-nosha"))
        Files.writeString(installDir.resolve("GIGI.exe"), "fake", StandardCharsets.UTF_8)

        val subject = DesktopUpdateDownloader(
            http = OkHttpClient(),
            downloadsRoot = downloadsRoot(),
            reveal = { true },
            dataDir = dataDir,
            installDirResolver = { installDir },
        )
        val result = subject.download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", null)
        val success = result as? UpdateDownloadResult.Success ?: error("应成功：$result")
        assertNull(success.pending)
        assertNull(DesktopPendingUpdateStore(dataDir).read())
    }

    @Test
    fun `防呆未过不登记 pending 但下载仍成功`() = runBlocking {
        val dataDir = Files.createDirectories(root.resolve("data-guard"))
        // 指向空目录：缺 GIGI.exe，防呆必须拦
        val badInstall = Files.createDirectories(root.resolve("install-bad"))

        val subject = DesktopUpdateDownloader(
            http = OkHttpClient(),
            downloadsRoot = downloadsRoot(),
            reveal = { true },
            dataDir = dataDir,
            installDirResolver = { badInstall },
        )
        val result = subject.download(listOf(url("/ok/GIGI-1.0.5-windows.zip")), "1.0.5", sha256(payload))
        val success = result as? UpdateDownloadResult.Success ?: error("应成功：$result")
        assertNull(success.pending)
        assertNull(DesktopPendingUpdateStore(dataDir).read())
        // ZIP 仍在下载目录（D9：失败保留原位，不删包）
        assertTrue(Files.exists(zipFile("GIGI-1.0.5-windows.zip")))
    }

    private fun url(path: String): String = "http://127.0.0.1:$port$path"

    companion object {
        private lateinit var server: HttpServer
        internal var port: Int = 0

        @BeforeClass
        @JvmStatic
        fun start() {
            server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            port = server.address.port
            server.createContext("/ok/") { exchange -> respond(exchange, 200, payloadBytes()) }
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
    }
}
