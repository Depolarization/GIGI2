// 桌面平台层冒烟（P0-C1）：只验证"能起来"，不验证业务。
// 临时产物全部落在 build/tmp/p0-platform-test 下，测试结束删除。

package com.gigi.tcg.platform

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatformSmokeTest {

    private val tempRoot: Path = Paths.get("build", "tmp", "p0-platform-test")

    @AfterTest
    fun cleanTemp() {
        if (!Files.exists(tempRoot)) return
        Files.walk(tempRoot).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    @Test
    fun `dataDir 指向 GIGI 数据根且已创建`() {
        val env = DesktopPlatformEnv()
        assertTrue(env.dataDir.fileName.toString() == "GIGI", "数据根应是 GIGI，实际=${env.dataDir}")
        assertTrue(Files.isDirectory(env.dataDir), "数据根必须已创建：${env.dataDir}")
        assertEquals("windows", env.platformName)
        assertEquals(com.gigi.tcg.AppConfig.VERSION_CODE, env.versionCode)
    }

    @Test
    fun `PropertiesKeyValueStore 可写可读可删`() {
        val file = tempRoot.resolve("kv.properties")
        val store = PropertiesKeyValueStore(file)

        store.putString("nickname", "旅行者")
        store.putString("lang", "zh-cn")
        assertEquals("旅行者", store.getString("nickname"))
        assertEquals(setOf("nickname", "lang"), store.keys())

        // 重新打开（模拟重启）：值必须从盘上读回来
        assertEquals("旅行者", PropertiesKeyValueStore(file).getString("nickname"))

        store.remove("lang")
        assertNull(store.getString("lang"))
        assertEquals(setOf("nickname"), PropertiesKeyValueStore(file).keys())
    }

    @Test
    fun `QrEncoder 产出合法 PNG`() {
        val png = QrEncoder.encodePng("https://example.com", 256)
        val magic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(png.size > 1000, "PNG 过小：${png.size} 字节")
        assertTrue(png.copyOfRange(0, 8).contentEquals(magic), "前 8 字节必须是 PNG magic")
    }

    @Test
    fun `GigiLog 安装内存 sink 后能收到 ERROR`() {
        val received = mutableListOf<Triple<GigiLog.Level, String, String>>()
        GigiLog.install { level, tag, message, _ -> received += Triple(level, tag, message) }
        try {
            GigiLog.e("smoke", "boom", IllegalStateException("x"))
            assertEquals(1, received.size)
            assertEquals(GigiLog.Level.ERROR, received[0].first)
            assertEquals("smoke", received[0].second)
            assertEquals("boom", received[0].third)
        } finally {
            GigiLog.install(null)
        }
    }
}
