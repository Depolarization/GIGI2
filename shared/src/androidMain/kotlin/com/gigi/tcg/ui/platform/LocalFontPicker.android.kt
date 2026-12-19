package com.gigi.tcg.ui.platform

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.gigi.tcg.ui.export.font.fontExtensionFromHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberLocalFontPicker(onPicked: (bytes: ByteArray, ext: String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                }.getOrElse { ByteArray(0) }
            }
            // 文件头判定扩展名；空文件 / 读取失败不回调，由 VM 忽略
            if (bytes.isNotEmpty()) callback(bytes, fontExtensionFromHeader(bytes))
        }
    }
    return remember(launcher) {
        // 不限制 MIME：字体后缀（.ttf/.otf/.ttc）由文件头判定，原始扩展名不可信
        { launcher.launch(arrayOf("*/*")) }
    }
}
