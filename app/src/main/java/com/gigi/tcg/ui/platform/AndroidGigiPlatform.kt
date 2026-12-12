package com.gigi.tcg.ui.platform

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gigi.tcg.ui.components.openInGallery
import com.gigi.tcg.ui.dialogs.cardcover.hasWriteExternalPermission
import com.gigi.tcg.ui.dialogs.cardcover.requiresWriteExternalPermission

/**
 * Android 的 [GigiPlatform] 实现（P1-4a 新抽，P1-4c 扩）。
 *
 * 从页面里直接调 Android API 的位置集中到这里：页面侧只看接口，
 * 平台 API 版本差异 / Intent 组装都收在实现内部。
 * 用 application context：这些动作都是「把请求交给系统」，不带 Activity 语义，
 * 也就不存在泄漏 Activity 的风险（分享 / 看图用 FLAG_ACTIVITY_NEW_TASK 起 activity）。
 */
class AndroidGigiPlatform(private val context: Context) : GigiPlatform {

    override fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("GIGI", text))
    }

    override fun openUrl(url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // 没有浏览器 / 链接不被任何应用认领 ⇒ false，让调用方走「复制链接 + 提示」兜底
        return runCatching { context.startActivity(intent) }.isSuccess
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

    /**
     * 相册「查看」：落到 app 的 [openInGallery]（Intent 标志与 runCatching 的回归锁在
     * OpenInGalleryTest 里逐字断言），本层只负责把字符串地址还原成 Uri。
     */
    override fun openInGallery(uri: String) {
        openInGallery(context, Uri.parse(uri))
    }

    override val needsLegacyStoragePermission: Boolean get() = requiresWriteExternalPermission()

    /**
     * 写相册权限：API < 29 才真要申请；已授权 / 无需权限 ⇒ 立即回调 true，
     * 页面照旧「先申请、拿到再落盘」，与迁移前的 rememberLauncherForActivityResult 同义。
     */
    @Composable
    override fun rememberStoragePermissionRequest(): (onResult: (Boolean) -> Unit) -> Unit {
        if (!requiresWriteExternalPermission()) {
            return { onResult -> onResult(true) }
        }
        var granted by remember { mutableStateOf(hasWriteExternalPermission(context)) }
        var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { ok ->
            granted = ok
            val callback = pending
            pending = null
            callback?.invoke(ok)
        }
        return remember(launcher, granted) {
            { onResult ->
                if (granted) {
                    onResult(true)
                } else {
                    pending = onResult
                    launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
        }
    }
}
