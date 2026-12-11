// 平台运行环境的**平台无关契约**（P0-C1）：桌面壳与 Android 壳各给一份实现，
// data/domain 层只认这个接口，不 import 任何平台类型。
// 实现：desktopMain/DesktopPlatformEnv（Windows）、androidMain/AndroidPlatformEnv。

package com.gigi.tcg.platform

import java.nio.file.Path

interface PlatformEnv {

    /** 平台标识："windows" / "android"（日志与诊断用） */
    val platformName: String

    /** 数据根目录（Windows: %APPDATA%\GIGI；Android: filesDir），已确保存在 */
    val dataDir: Path

    /** 应用版本名（=[com.gigi.tcg.AppConfig.VERSION_NAME]） */
    val versionName: String

    /** 应用版本号（=[com.gigi.tcg.AppConfig.VERSION_CODE]） */
    val versionCode: Int

    /** 用系统默认浏览器打开 URL；失败只记日志，绝不抛给调用方 */
    fun openUrl(url: String)

    /** 用系统默认程序打开本地文件/目录；失败只记日志 */
    fun openPath(path: Path)

    /** 轻提示（Android: Toast；桌面 P0 无托盘 ⇒ 落日志） */
    fun showToast(message: String)
}

/**
 * 当前进程的 [PlatformEnv] 单例槽。启动时由各端壳 install 一次：
 * - Windows: `installDesktopPlatform()`
 * - Android: 见 :app 的装配点（P0 不安装，仅保证编译）
 * 未安装时访问 [env] 直接 fail-fast —— 静默兜底会让"忘了装"变成难查的 NPE。
 */
object Platform {

    @Volatile
    private var envOrNull: PlatformEnv? = null

    val env: PlatformEnv
        get() = envOrNull ?: error("PlatformEnv 未安装：启动时先 Platform.install(...)")

    val installed: Boolean get() = envOrNull != null

    fun install(env: PlatformEnv) {
        envOrNull = env
    }
}
