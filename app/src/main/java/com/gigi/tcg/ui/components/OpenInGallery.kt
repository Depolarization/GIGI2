// P1-4c：从 ui/components/GigiToast.kt 拆出的 **Android 专属**「打开相册看图」实现。
// 迁 shared 的 Toast 三件套（ToastMessage / ToastController / ToastHost）是纯 Compose，
// 唯一带 Intent 的这段留在 app，经 GigiPlatform.openInGallery(uri: String) 由页面调用。
package com.gigi.tcg.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 用系统相册应用打开 [uri] 指向的那张图片。
 *
 * 走 `ACTION_VIEW` + MediaStore 的 content uri（**不**需要 FileProvider）：
 * `CardImageSaver` 在 Q+ 上落盘时就是经 MediaStore insert 建的条目、
 * 直接持有其 uri，交给系统相册即可定位并高亮该文件。
 *
 * 设备上没有能处理该 action 的相册应用、或 URI 无读权限时静默失败（不崩、不弹异常）——
 * 提示已经显示过「已保存」，用户仍可自己去相册找。
 */
// Intent.FLAG_* 是编译期内联常量，JVM 单测可直接断言（构造 Intent 则需要 android.jar，测试不走这条路）
internal const val GALLERY_VIEW_INTENT_FLAGS: Int =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK

fun openInGallery(context: Context, uri: Uri?) {
    if (uri == null) return
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "image/*")
        // 🔴 NEW_TASK 必加：调用方可能传 Application context（GigiNavHost 曾经就是），
        // 非 Activity Context 启动 Activity 缺它必抛 AndroidRuntimeException——
        // 它**不是** ActivityNotFoundException，原先的窄 catch 抓不到 ⇒ 直接闪退（V36 修复）。
        addFlags(GALLERY_VIEW_INTENT_FLAGS)
    }
    // runCatching 覆盖 ActivityNotFoundException / SecurityException / AndroidRuntimeException，
    // 任何一条都不该让 Snackbar「查看」按钮变成崩溃点。
    runCatching { context.startActivity(intent) }
}
