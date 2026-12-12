// P2-4：「打开 / 定位文件」的桌面实现（Windows）。
//
// 与 Android 的差别：Android 有 ACTION_VIEW + MediaStore uri（相册应用自己会定位到那张图），
// 桌面没有相册概念，只有两条路：
//   1. 默认看图程序打开文件（java.awt.Desktop.open）—— 语义最接近 Android 的「查看」；
//   2. 资源管理器选中该文件（`explorer.exe /select,<path>`）—— 「打开所在文件夹」能定位到刚存的文件。
//
// 约定（红线）：本文件所有方法**绝不抛**。打开失败最多记一条 GigiLog.w，调用方（保存成功的 toast
// action、导出完成的「打开所在文件夹」）不能因为外壳没有默认看图程序就崩。

package com.gigi.tcg.platform

import java.awt.Desktop
import java.nio.file.Files
import java.nio.file.Path

object DesktopReveal {

    /** 是否 Windows（只有它有 explorer /select；其余系统一律退化为「打开父目录」） */
    val isWindows: Boolean
        get() = System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)

    /** 用系统默认程序打开文件。成功 = true；没有关联程序 / 桌面不支持 → false（不抛） */
    fun openWithDefault(file: Path): Boolean = runCatching {
        if (!Desktop.isDesktopSupported()) return@runCatching false
        val desktop = Desktop.getDesktop()
        if (!desktop.isSupported(Desktop.Action.OPEN)) return@runCatching false
        desktop.open(file.toFile())
        true
    }.getOrDefault(false)

    /** 资源管理器里选中该文件（不是打开它）。成功 = true（不抛） */
    fun select(file: Path): Boolean = runCatching {
        if (!isWindows || !Files.exists(file)) return@runCatching false
        // /select,<path> 必须作为**一个**参数传：explorer 自己解析逗号后的路径，不接受拆分
        val process = ProcessBuilder("explorer.exe", "/select,${file.toAbsolutePath()}").start()
        // explorer.exe 对 /select 的退出码恒为 1（它把命令转交给已在运行的实例）⇒ 只看能否启动
        process.waitFor()
        true
    }.getOrDefault(false)

    /** 打开目录本身（资源管理器窗口）。成功 = true（不抛） */
    fun openDirectory(dir: Path): Boolean = openWithDefault(dir)
}
