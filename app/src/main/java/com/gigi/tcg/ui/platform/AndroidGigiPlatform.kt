package com.gigi.tcg.ui.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Android 的 [GigiPlatform] 实现（P1-4a 新抽）。
 *
 * 从页面里直接调 Android API 的位置集中到这里：页面侧只看接口，
 * 平台 API 版本差异 / Intent 组装都收在实现内部。
 * 用 application context：三个动作都是「把请求交给系统」，不带 Activity 语义，
 * 也就不存在泄漏 Activity 的风险（分享用 FLAG_ACTIVITY_NEW_TASK 起 activity）。
 */
class AndroidGigiPlatform(private val context: Context) : GigiPlatform {

    override fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("GIGI", text))
    }

    override fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    override fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
