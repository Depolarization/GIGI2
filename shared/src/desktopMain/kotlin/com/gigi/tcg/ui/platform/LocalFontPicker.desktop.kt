package com.gigi.tcg.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.gigi.tcg.ui.export.font.fontExtensionFromHeader
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOCAL_FONT_PICK_DIALOG_TITLE = "选择字体文件"

private fun awtChooseFontPath(): String? {
    val show = {
        val dialog = FileDialog(null as Frame?, LOCAL_FONT_PICK_DIALOG_TITLE, FileDialog.LOAD)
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
actual fun rememberLocalFontPicker(onPicked: (bytes: ByteArray, ext: String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onPicked)
    return remember {
        {
            scope.launch {
                val path = withContext(Dispatchers.Main) { awtChooseFontPath() } ?: return@launch
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { File(path).readBytes() }.getOrElse { ByteArray(0) }
                }
                if (bytes.isNotEmpty()) callback(bytes, fontExtensionFromHeader(bytes))
            }
        }
    }
}
