// 图码互转（码 → 图）的 Android 平台实现：复用卡组图软件渲染会话（prepareAndroidDeckExport），
// 保存落相册 Pictures/GIGI/<图码互转>/（不带 UID），分享把落盘后的 MediaStore uri 交给系统分享面板。
//
// API 24-28 的公共目录落盘拿不到 MediaStore uri（CardImageSaver.saveEncodedImage 返回 null），
// 此时 share() 退化为「只保存」，由页面提示从相册分享。

package com.gigi.tcg.ui.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.gigi.tcg.R
import com.gigi.tcg.di.AndroidUiPrefsPort
import com.gigi.tcg.ui.export.font.fontChoice
import com.gigi.tcg.di.DeckImageConvertPort
import com.gigi.tcg.di.DeckImageConvertSession
import com.gigi.tcg.i18n.LocaleStrings
import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.ui.dialogs.cardcover.CardImageSaver
import com.gigi.tcg.ui.dialogs.cardcover.exportDateText
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidDeckImageConvertPort(private val appContext: Context) : DeckImageConvertPort {
    override suspend fun prepare(spec: DeckImageSpec, baseName: String): DeckImageConvertSession {
        // prepare() 读一次字体偏好；卡牌样式在 prepareAndroidDeckExport 内经唯一封装读取
        val fontChoice = AndroidUiPrefsPort(appContext).fontChoice()
        val export = prepareAndroidDeckExport(appContext, spec, uid = null, deckLabel = baseName, fontChoice)
        return AndroidDeckImageConvertSession(appContext, export, spec, baseName)
    }
}

private class AndroidDeckImageConvertSession(
    private val appContext: Context,
    private val export: AndroidDeckExportSession,
    private val spec: DeckImageSpec,
    private val baseName: String,
) : DeckImageConvertSession {
    private val lock = Any()
    private var png: ByteArray? = null
    private var savedUri: String? = null

    private suspend fun pngBytes(): ByteArray {
        synchronized(lock) { png }?.let { return it }
        val encoded = withContext(Dispatchers.Default) {
            val image = export.renderRgba()
            try {
                DeckPngCodec.encode(image)
            } catch (e: OutOfMemoryError) {
                throw IOException("卡组图编码内存不足", e)
            }
        }
        synchronized(lock) { if (png == null) png = encoded }
        return encoded
    }

    /** 落相册（同一会话内只写一次，重复保存 / 分享复用同一个 uri） */
    private suspend fun persist(): String? {
        synchronized(lock) { savedUri }?.let { return it }
        val bytes = pngBytes()
        val name = deckExportBaseName(baseName, spec.title, exportDateText())
        val subDir = LocaleStrings.getOrDefault(R.string.export_dir_deck_convert, "图码互转")
        val uri = withContext(Dispatchers.IO) {
            CardImageSaver(appContext).saveEncodedImage(
                bytes = bytes,
                baseName = name,
                extension = "png",
                mimeType = "image/png",
                subDir = subDir,
                accountUid = null,
            )
        }?.toString()
        if (uri != null) synchronized(lock) { savedUri = uri }
        return uri
    }

    override suspend fun render(): ImageBitmap = export.render()

    override suspend fun save(): DeckSaveResult = try {
        val uri = persist()
        DeckSaveResult.Saved(message = "", uris = listOfNotNull(uri))
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Exception) {
        GigiLog.w(TAG, "save deck-convert image failed", e)
        DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED))
    } catch (e: OutOfMemoryError) {
        GigiLog.w(TAG, "save deck-convert image OOM", e)
        DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED))
    }

    override suspend fun share(): DeckSaveResult = try {
        val uri = persist()
        if (uri == null) {
            // API < 29 没有 MediaStore uri：仅保存，页面按「已保存」提示（图片已在相册，可从相册分享）
            DeckSaveResult.Saved(message = "", uris = emptyList())
        } else {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(chooser)
            DeckSaveResult.Saved(message = "", uris = listOf(uri))
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Exception) {
        GigiLog.w(TAG, "share deck-convert image failed", e)
        DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SHARE_FAILED))
    } catch (e: OutOfMemoryError) {
        GigiLog.w(TAG, "share deck-convert image OOM", e)
        DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SHARE_FAILED))
    }

    override fun close() {
        export.close()
        synchronized(lock) {
            png = null
            savedUri = null
        }
    }

    private companion object {
        const val TAG = "GIGI.DeckConvertPort"
    }
}
