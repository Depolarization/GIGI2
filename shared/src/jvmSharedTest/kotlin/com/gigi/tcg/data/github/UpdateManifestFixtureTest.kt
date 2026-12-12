// P3-3：真实口径的双平台 update.json 必须能被现有 Kotlin 模型原样吃下。
//
// 这份 fixture 不是手写猜的：它就是 scripts/generate_update_manifest.py 用真实产物
// （app-release.apk 4,403,017 B + GIGI-1.0.5-windows-x64.zip 69,265,439 B）生成的输出，
// 原样拷进测试资源。所以这条测试同时锁住三件事：
//   1. 生成器的字段名/嵌套结构与 UpdateInfo / UpdatePlatformInfo 逐字兼容；
//   2. 顶层仍是 Android 旧口径（老客户端只读顶层）；
//   3. 桌面请求 windows 拿到 ZIP，Android 路径拿 APK，且 windows 绝不回落到 APK。
package com.gigi.tcg.data.github

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestFixtureTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun fixture(): UpdateInfo {
        val stream = checkNotNull(javaClass.getResourceAsStream(FIXTURE_PATH)) { "测试资源缺失：$FIXTURE_PATH" }
        val text = stream.use { it.readBytes().decodeToString() }
        return json.decodeFromString<UpdateInfo>(text)
    }

    @Test
    fun `fixture decodes with both platforms`() {
        val info = fixture()
        assertEquals("1.0.5", info.versionName)
        assertEquals(6, info.versionCode)
        assertEquals(setOf("android", "windows"), info.platforms.keys)
    }

    @Test
    fun `windows platform points at the green zip`() {
        val windows = fixture().forPlatform(UPDATE_PLATFORM_WINDOWS)
        assertNotNull("windows 分区必须解析出来", windows)
        windows!!
        assertTrue(
            "windows.downloadUrl 必须是 windows ZIP，实际=${windows.downloadUrl}",
            windows.downloadUrl.orEmpty().endsWith("/GIGI-1.0.5-windows-x64.zip"),
        )
        assertEquals("windows.size 必须是 ZIP 的真实字节数", 69_265_439L, windows.size ?: -1L)
        assertEquals("windows 的 sha256 必须是 64 位小写 hex", 64, windows.sha256.orEmpty().length)
        assertEquals(windows.sha256.orEmpty().lowercase(), windows.sha256.orEmpty())
        assertEquals("1.0.5", windows.versionName)
        assertEquals("windows 的 versionCode 跟根 version.code 一致（信息位）", 6, windows.versionCode)
    }

    @Test
    fun `android keeps reading the legacy top level`() {
        val android = fixture().forPlatform(null)
        assertNotNull("forPlatform(null) 必须仍拿到旧扁平口径", android)
        android!!
        assertTrue(
            "Android 路径必须拿 APK，实际=${android.downloadUrl}",
            android.downloadUrl.orEmpty().endsWith("/app-release.apk"),
        )
        assertEquals(4_403_017L, android.size ?: -1L)
        assertEquals("1.0.5", android.versionName)
    }

    @Test
    fun `windows never falls back to the apk`() {
        val windows = fixture().forPlatform(UPDATE_PLATFORM_WINDOWS)!!
        assertFalse(
            "桌面绝不能拿到 APK（把 APK 当 Windows 包会直接让用户下载错东西）",
            windows.downloadUrl.orEmpty().endsWith(".apk"),
        )
        // 分区名大小写不敏感：桌面传 "Windows" 也得命中
        val mixed = fixture().forPlatform("Windows")!!
        assertEquals(windows.downloadUrl, mixed.downloadUrl)
    }

    @Test
    fun `platforms android equals top level field by field`() {
        val info = fixture()
        val android = info.platforms["android"]
        assertNotNull("platforms.android 必须存在（与顶层同口径）", android)
        android!!
        assertEquals(info.versionName, android.versionName)
        assertEquals(info.versionCode, android.versionCode)
        assertEquals(info.body, android.body)
        assertEquals(info.downloadUrl, android.downloadUrl)
        assertEquals(info.publishedAt, android.publishedAt)
        assertEquals(info.sha256, android.sha256)
        assertEquals(info.size, android.size)
    }

    private companion object {
        const val FIXTURE_PATH = "/update-manifest-two-platforms.json"
    }
}
