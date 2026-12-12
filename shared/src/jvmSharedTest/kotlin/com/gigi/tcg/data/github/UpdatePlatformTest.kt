// P2-5：update.json 平台分区的解析口径（shared，双端共用同一份判定）。
//
// 三条必须锁死的纪律：
//   1. 旧扁平清单（只有顶层字段）对 Android 仍然逐字可用 —— 向后兼容不能靠「改清单」；
//   2. 桌面请求 `windows` 时**绝不**回落到顶层那个 APK —— 把 APK 当 Windows 包装给用户是事故；
//   3. 取不到本平台分区 ⇒ `forPlatform` 返回 null，调用方抛可读 IOException，
//      **不能**当成「已是最新」（否则用户永远看不到更新）。

package com.gigi.tcg.data.github

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePlatformTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** 旧扁平清单：只有顶层字段（P3 之前的 update.json 长这样） */
    private val flat = UpdateInfo(
        versionName = "1.0.5",
        versionCode = 6,
        downloadUrl = "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/app-release.apk",
    )

    /** 多平台清单：顶层保留 Android 旧口径，windows 单独一格 */
    private val multi = UpdateInfo(
        versionName = "1.0.5",
        versionCode = 6,
        downloadUrl = "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/app-release.apk",
        platforms = mapOf(
            "windows" to UpdatePlatformInfo(
                versionName = "1.0.5",
                versionCode = 1,
                downloadUrl = "https://github.com/Depolarization/GIGI2/releases/download/v1.0.5/GIGI-1.0.5-windows.zip",
                sha256 = "b".repeat(64),
            ),
        ),
    )

    @Test
    fun `旧扁平清单 Android 照旧可用`() {
        val resolved = flat.forPlatform(null)
        assertEquals("1.0.5", resolved?.versionName)
        assertEquals(6, resolved?.versionCode)
        assertEquals(flat.downloadUrl, resolved?.downloadUrl)
    }

    @Test
    fun `旧扁平清单桌面拒绝 不回落到顶层 APK`() {
        assertNull("windows 不能拿旧扁平清单里的 APK", flat.forPlatform(UPDATE_PLATFORM_WINDOWS))
        assertNull(flat.forPlatform("windows"))
    }

    @Test
    fun `platforms 分区正常取到且字段透传`() {
        val windows = multi.forPlatform(UPDATE_PLATFORM_WINDOWS)
        assertEquals("1.0.5", windows?.versionName)
        assertEquals(1, windows?.versionCode)
        assertTrue(windows?.downloadUrl?.endsWith(".zip") == true)
        assertEquals("b".repeat(64), windows?.sha256)
        // 分区名大小写不敏感（workflow 手写清单时不该因为 `Windows` 就失效）
        assertEquals(windows, multi.forPlatform("Windows"))
    }

    @Test
    fun `缺 windows 分区时返回 null 且错误文案可读`() {
        val onlyAndroid = multi.copy(platforms = emptyMap())
        assertNull(onlyAndroid.forPlatform(UPDATE_PLATFORM_WINDOWS))
        val message = platformMissingMessage(UPDATE_PLATFORM_WINDOWS)
        assertTrue(message, message.contains("windows"))
        assertTrue(message, message.contains("platforms.windows"))
        assertTrue("不能是「已是最新」的口吻", !message.contains("已是最新"))
    }

    @Test
    fun `顶层 platform 字段与请求冲突时 platforms 优先`() {
        // 顶层自报 windows（万一维护者把整份清单写成 Windows 专用），但 platforms 里另有 windows 分区
        val conflicting = multi.copy(platform = "windows")
        val windows = conflicting.forPlatform(UPDATE_PLATFORM_WINDOWS)
        assertTrue("platforms.windows 必须优先于顶层", windows?.downloadUrl?.endsWith(".zip") == true)

        // 顶层自报 android：桌面既没分区也没匹配的顶层 ⇒ 严格失败
        assertNull(multi.copy(platform = "android", platforms = emptyMap()).forPlatform(UPDATE_PLATFORM_WINDOWS))
        // 而顶层自报 windows 且没有分区时，桌面可以用这份顶层（整包只服务 Windows）
        assertEquals(
            "1.0.5",
            multi.copy(platform = "windows", platforms = emptyMap()).forPlatform(UPDATE_PLATFORM_WINDOWS)?.versionName,
        )
    }

    @Test
    fun `顶层自报 windows 时 Android 不会误用`() {
        val windowsOnly = flat.copy(platform = "windows")
        assertNull("Android 不能把 Windows 专用清单当成自己的更新", windowsOnly.forPlatform(null))
    }

    @Test
    fun `只有 platforms 没有顶层时 Android 退回 platforms_android`() {
        val partitioned = UpdateInfo(
            platforms = mapOf(
                "android" to UpdatePlatformInfo(versionName = "1.0.6", versionCode = 7),
                "windows" to UpdatePlatformInfo(versionName = "1.0.6", versionCode = 2),
            ),
        )
        assertEquals("1.0.6", partitioned.forPlatform(null)?.versionName)
        assertEquals(7, partitioned.forPlatform(null)?.versionCode)
        assertEquals(2, partitioned.forPlatform(UPDATE_PLATFORM_WINDOWS)?.versionCode)
    }

    // ===== 真清单样本（desktopTest/resources）=====

    private fun sample(): UpdateInfo {
        val file = File("src/desktopTest/resources/update-windows-sample.json")
        assertTrue("样本清单不存在：${file.absolutePath}", file.exists())
        return json.decodeFromString(UpdateInfo.serializer(), file.readText())
    }

    @Test
    fun `样本清单 windows 分区可解析且指向 zip`() {
        val info = sample()
        val windows = info.forPlatform(UPDATE_PLATFORM_WINDOWS)
        assertEquals("1.0.5", windows?.versionName)
        assertEquals(6, windows?.versionCode)
        assertTrue(windows?.downloadUrl?.endsWith("GIGI-1.0.5-windows.zip") == true)
        assertTrue("下载地址必须过白名单", UpdateUrlPolicy.isTrustedDownloadUrl(windows?.downloadUrl))
        assertEquals("b".repeat(64), windows?.sha256)
        assertTrue((windows?.size ?: 0) > 0)
        // Android 侧仍然读顶层（未被平台分区影响）
        assertEquals("1.0.4", info.forPlatform(null)?.versionName)
        assertEquals("303393b999ce0ea75ccee487783fe827a8f6df4daf70276f1ddf038ad30831df", info.forPlatform(null)?.sha256)
    }
}
