// 图码互转（码 → 图）的桌面平台实现：
// 复用桌面卡组图渲染链路（buildDeckImageSpec 组装 → Skia 标题蒙版 + 软件合成 → PNG），
// 保存走与统计/卡组图相同的 StatsPngExporter（文件对话框 + 原子写），分享写系统剪贴板（图片）。

package com.gigi.tcg.ui.export

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import coil3.PlatformContext
import com.gigi.tcg.data.cache.DesktopUiPrefsStore
import com.gigi.tcg.ui.export.font.FontChoice
import com.gigi.tcg.ui.export.font.LocalFontRecord
import com.gigi.tcg.ui.export.font.fontChoice
import com.gigi.tcg.ui.export.font.localFontRecordFor
import com.gigi.tcg.di.DeckImageConvertPort
import com.gigi.tcg.di.DeckImageConvertSession
import com.gigi.tcg.i18n.TextKeys
import com.gigi.tcg.platform.GigiLog
import com.gigi.tcg.export.deck.DeckRenderAssets
import com.gigi.tcg.export.deck.MAX_DECK_IMAGE_HEIGHT_PX
import com.gigi.tcg.export.deck.checkDeckRenderBudget
import com.gigi.tcg.export.deck.renderDeckImage
import com.gigi.tcg.export.stats.SkiaTextMeasurer
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

class DesktopDeckImageConvertPort : DeckImageConvertPort {
    override suspend fun prepare(spec: DeckImageSpec, baseName: String): DeckImageConvertSession {
        val assets = DeckRenderAssets.load()
        val measurer = SkiaTextMeasurer(bold = true)
        // prepare() 读一次两项导出样式（唯一读取封装）：行动牌槽位 / 角色牌槽位分别盖档
        val prefs = DesktopUiPrefsStore(com.gigi.tcg.platform.Platform.env.dataDir)
        val styledSpec = spec.withFrameStyles(
            actionStyle = prefs.frameStyleActionExport(),
            characterStyle = prefs.frameStyleCharacterExport(),
        )
        val fontChoice = prefs.fontChoice()
        val localRecord = (fontChoice as? FontChoice.Local)?.let { prefs.localFontRecordFor(it.id) }
        val layout = computeDeckImageLayout(styledSpec, measurer)
        checkDeckRenderBudget(layout.widthPx, layout.heightPx)
        if (layout.heightPx > MAX_DECK_IMAGE_HEIGHT_PX) {
            throw IllegalStateException("卡组图尺寸超过桌面单图上限")
        }
        val context: PlatformContext = PlatformContext.INSTANCE
        val (roleImages, actionImages) = withContext(Dispatchers.IO) {
            val roles = loadDeckImages(context, styledSpec.roleCards.map { it.imageUrl })
            val actions = loadDeckImages(context, styledSpec.actionCards.map { it.imageUrl })
            roles to actions
        }
        return DesktopDeckImageConvertSession(styledSpec, layout, assets, roleImages, actionImages, baseName, fontChoice, localRecord)
    }
}

private class DesktopDeckImageConvertSession(
    private val spec: DeckImageSpec,
    private val layout: DeckImageLayout,
    private val assets: DeckRenderAssets,
    private val roleImages: List<DeckRgbaImage?>,
    private val actionImages: List<DeckRgbaImage?>,
    private val baseName: String,
    private val fontChoice: com.gigi.tcg.ui.export.font.FontChoice = com.gigi.tcg.ui.export.font.FontChoice.System,
    private val localRecord: LocalFontRecord? = null,
) : DeckImageConvertSession {
    private val lock = Any()
    private var rendered: ImageBitmap? = null
    private var renderedPng: ByteArray? = null
    private var closed = false
    private val exporter = StatsPngExporter(
        chooseTarget = ::awtChooseSaveTarget,
        dialogTitle = StatsPngExporter.DECK_SAVE_DIALOG_TITLE,
    )

    private suspend fun renderInternal(): Pair<ImageBitmap, ByteArray> = withContext(Dispatchers.Default) {
        synchronized(lock) {
            val image = rendered
            val bytes = renderedPng
            if (image != null && bytes != null) return@withContext image to bytes
        }
        val (png, _) = renderDeckImage(spec, layout, assets, roleImages, actionImages, fontChoice, localRecord)
        val compose = Image.makeFromEncoded(png).toComposeImageBitmap()
        synchronized(lock) {
            if (closed) throw IllegalStateException("转换会话已关闭")
            rendered = compose
            renderedPng = png
        }
        compose to png
    }

    override suspend fun render(): ImageBitmap = renderInternal().first

    override suspend fun save(): DeckSaveResult = withContext(Dispatchers.IO) {
        try {
            val png = renderInternal().second
            when (val result = exporter.save(baseName, png)) {
                is StatsSaveResult.Saved -> DeckSaveResult.Saved(
                    message = TextKeys.text(TextKeys.DECKCONVERT_SAVED),
                    uris = listOf(result.file.toString()),
                )
                StatsSaveResult.Cancelled -> DeckSaveResult.Cancelled
                is StatsSaveResult.Failed -> {
                    GigiLog.w(TAG, "export deck-convert image failed")
                    DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED))
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            GigiLog.w(TAG, "save deck-convert image failed", t)
            DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SAVE_FAILED))
        }
    }

    override suspend fun share(): DeckSaveResult = withContext(Dispatchers.IO) {
        try {
            val png = renderInternal().second
            copyImageToClipboard(DeckPngCodec.decode(png))
            DeckSaveResult.Saved(message = TextKeys.text(TextKeys.DECKCONVERT_COPIED), uris = emptyList())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            GigiLog.w(TAG, "share deck-convert image failed", t)
            DeckSaveResult.Failed(TextKeys.text(TextKeys.DECKCONVERT_SHARE_FAILED))
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            rendered = null
            renderedPng = null
        }
    }

    private companion object {
        const val TAG = "GIGI.DeckConvertPort"
    }
}

private fun copyImageToClipboard(image: DeckRgbaImage) {
    val buffered = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
    buffered.setRGB(0, 0, image.width, image.height, image.pixels, 0, image.width)
    val transfer = object : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor
        override fun getTransferData(flavor: DataFlavor): Any = buffered
    }
    Toolkit.getDefaultToolkit().systemClipboard.setContents(transfer, null)
}
