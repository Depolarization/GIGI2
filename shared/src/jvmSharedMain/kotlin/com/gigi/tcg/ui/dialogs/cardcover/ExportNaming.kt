// P1-3b：导出落盘的纯命名助手（无 android.*），从 :app 的 CardImageSaver.kt 原样搬来。
//
// 搬到 :shared 的三个函数是「已经被 VM 用到的」：日期后缀、URL 后缀嗅探、扩展名→MIME。
// 相册路径拼接（buildAlbumRelativePath）仍留在 :app——只有 Android 落盘链在用。
// 包名与声明逐字不变（internal → public 才能在 :app 里跨模块调用），app 侧调用点零改动。

package com.gigi.tcg.ui.dialogs.cardcover

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 导出文件名用的日期后缀：yyyy-MM-dd（本地时区，如 2026-09-27）。
 * SimpleDateFormat 非线程安全，故每次调用新建（同 domain/Format.kt 惯例）；导出跑在 Default/IO 线程池。
 *
 * @param nowMillis 「当前时刻」，默认取系统时间；显式注入供单测固定日期。
 */
fun exportDateText(nowMillis: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))

/**
 * 技能图标按 URL 后缀定扩展名（报告 §7.2：jpg/png，缺省 png）。
 * 忽略 query / fragment；jpeg 归一成 jpg；其余（webp/无后缀）一律按 png。
 */
fun imageExtensionFromUrl(url: String): String {
    val path = url.substringBefore('?').substringBefore('#')
    return when (path.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "jpg"
        "png" -> "png"
        else -> "png"
    }
}

/** 扩展名 → MIME（与 [imageExtensionFromUrl] 配对，保证 MediaStore 元数据与文件一致） */
fun imageMimeType(extension: String): String =
    if (extension == "jpg") "image/jpeg" else "image/png"
