package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.local_font_pick_title
import com.gigi.tcg.ui.export.font.fontExtensionFromHeader
import com.gigi.tcg.ui.export.font.hasSupportedFontHeader
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr

private fun awtChooseFontPath(title: String): String? {
    val show = {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.file = "*.ttf;*.otf;*.ttc"
        dialog.isVisible = true
        val dir = dialog.directory
        val name = dialog.file
        if (dir != null && name != null) File(dir, name).absolutePath else null
    }
    // FileDialog 必须在 EDT 上创建；已在 EDT（Compose 主线程）时直接调用，避免自我死锁
    if (EventQueue.isDispatchThread()) return show()
    var result: String? = null
    EventQueue.invokeAndWait { result = show() }
    return result
}

@Composable
actual fun rememberLocalFontPicker(
    onPicked: (bytes: ByteArray, ext: String, fileName: String) -> Unit,
    onInvalid: () -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val dialogTitle = stringResource(Res.string.local_font_pick_title)
    val callback by rememberUpdatedState(onPicked)
    val invalid by rememberUpdatedState(onInvalid)
    return remember(dialogTitle) {
        {
            scope.launch {
                val path = withContext(Dispatchers.Main) { awtChooseFontPath(dialogTitle) } ?: return@launch
                val file = File(path)
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { file.readBytes() }.getOrElse { ByteArray(0) }
                }
                when {
                    bytes.isEmpty() -> invalid()
                    !fontBytesRenderable(bytes) -> invalid()
                    else -> callback(bytes, fontExtensionFromHeader(bytes), file.name)
                }
            }
        }
    }
}

actual fun fontBytesRenderable(bytes: ByteArray): Boolean {
    if (!hasSupportedFontHeader(bytes)) return false
    return runCatching {
        // 与 DeckImage.loadTypeface 同一加载口径：Skia FontMgr.makeFromData 真实创建
        val data = Data.makeFromBytes(bytes)
        FontMgr.default.makeFromData(data, 0) != null
    }.getOrDefault(false)
}
