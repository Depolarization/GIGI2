package com.gigi.tcg.ui.platform

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.gigi.tcg.ui.export.font.fontExtensionFromHeader
import com.gigi.tcg.ui.export.font.hasSupportedFontHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberLocalFontPicker(
    onPicked: (bytes: ByteArray, ext: String, fileName: String) -> Unit,
    onInvalid: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onPicked)
    val invalid by rememberUpdatedState(onInvalid)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                }.getOrElse { ByteArray(0) }
            }
            val name = withContext(Dispatchers.IO) { displayFileName(context, uri) }
            when {
                read.isEmpty() -> invalid()
                !fontBytesRenderable(read) -> invalid()
                else -> callback(read, fontExtensionFromHeader(read), name)
            }
        }
    }
    return remember(launcher) {
        // 优先按字体 MIME 过滤（含 Provider 常见的 octet-stream 兜底，避免部分文件管理器把 ttf/otf 归为通用二进制）；
        // 真正的准入仍以文件内容校验（fontBytesRenderable）为准，不信任后缀。
        { launcher.launch(FONT_MIME_TYPES) }
    }
}

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf",
    "font/otf",
    "font/ttc",
    "font/sfnt",
    "application/font-sfnt",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/x-font-opentype",
    "application/vnd.ms-opentype",
    "application/octet-stream",
)

/** SAF 展示名：ContentResolver 查 DISPLAY_NAME；取不到回落 lastPathSegment */
private fun displayFileName(context: Context, uri: Uri): String {
    var name: String? = null
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
        }
    }
    return name ?: uri.lastPathSegment ?: ""
}

actual fun fontBytesRenderable(bytes: ByteArray): Boolean {
    if (!hasSupportedFontHeader(bytes)) return false
    // 与 DeckImageRenderer.loadTypeface 同一加载口径：Typeface.createFromFile 真实创建
    val temp = File.createTempFile("gigi-font-check", ".tmp")
    return try {
        runCatching {
            temp.outputStream().use { it.write(bytes) }
            Typeface.createFromFile(temp.absolutePath)
        }.getOrNull() != null
    } finally {
        temp.delete()
    }
}
