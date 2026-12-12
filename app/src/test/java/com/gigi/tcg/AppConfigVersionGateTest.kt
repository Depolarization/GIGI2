// P1-5：版本号**单一源**的闸门。
//
// 事实源：仓库根 `version.properties`（version.name / version.code）。
// 三个消费方都由它派生，本测试守「:app 侧两条链没有分叉」：
//   1. :app 的 defaultConfig 读 version.properties → BuildConfig.VERSION_NAME/CODE；
//   2. :shared 构建从同一份文件生成 VersionConfig → AppConfig.VERSION_NAME/CODE（AppConfig 只转发）。
// 任何一处重新手写数字、或生成链断掉，这里就红。

package com.gigi.tcg

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigVersionGateTest {

    @Test
    fun appConfigMatchesBuildConfig() {
        assertEquals(
            "AppConfig.VERSION_NAME 与 BuildConfig.VERSION_NAME 分叉：检查 version.properties 与生成链",
            BuildConfig.VERSION_NAME,
            AppConfig.VERSION_NAME,
        )
        assertEquals(
            "AppConfig.VERSION_CODE 与 BuildConfig.VERSION_CODE 分叉：检查 version.properties 与生成链",
            BuildConfig.VERSION_CODE,
            AppConfig.VERSION_CODE,
        )
    }

    @Test
    fun bothMatchVersionPropertiesSingleSource() {
        // 工作目录是 :app 模块根（Gradle 默认），仓库根 = ..
        val root = File(".").absoluteFile.parentFile
        val file = listOf(
            root.resolve("version.properties"),
            File("../version.properties").absoluteFile,
        ).firstOrNull { it.isFile }
        assertTrue("找不到仓库根 version.properties（唯一手写源）", file != null)

        val props = Properties().also { p -> file!!.inputStream().use { p.load(it) } }
        val name = props.getProperty("version.name")?.trim()
        val code = props.getProperty("version.code")?.trim()?.toIntOrNull()
        assertEquals(file!!.absolutePath, name, BuildConfig.VERSION_NAME)
        assertEquals(file.absolutePath, code, BuildConfig.VERSION_CODE)
    }

    @Test
    fun versionShapeIsReleasable() {
        // jpackage / Play 双端共用：name 必须是三段数字，code 必须为正且随版本递增
        assertTrue("versionName 应为 M.m.p：${BuildConfig.VERSION_NAME}", Regex("""^\d+\.\d+\.\d+$""").matches(BuildConfig.VERSION_NAME))
        assertTrue("versionCode 应为正数：${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 0)
        // 桌面关于页/日志版本串必须是 1.0.5（6）—— 与 P1-5 验收口径对齐
        assertEquals("1.0.5", BuildConfig.VERSION_NAME)
        assertEquals(6, BuildConfig.VERSION_CODE)
    }
}
