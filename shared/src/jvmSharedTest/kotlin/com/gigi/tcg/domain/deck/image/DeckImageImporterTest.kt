// 官方图鉴特征同步 + 缓存 + 增量 + stale 强制刷新单测（本地 HttpServer 提供图标，不走外网）。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareBasic
import com.gigi.tcg.data.model.CardsquareDecodeData
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.data.repo.Catalog
import com.gigi.tcg.di.CardsquarePort
import com.gigi.tcg.ui.export.computeDeckCardGrid
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

class DeckImageImporterTest {

    private data class FakeCards(
        val roles: List<CardsquareRole>,
        val actions: List<CardsquareActionCard>,
        var stale: Boolean = false,
        var pendingUpdate: FakeCards? = null,
    )

    private class FakeCardsquarePort(var current: FakeCards) : CardsquarePort {
        val forceRoles = AtomicInteger(0)
        val forceActions = AtomicInteger(0)

        override suspend fun roles(force: Boolean): Catalog<CardsquareRolesData> {
            if (force) {
                forceRoles.incrementAndGet()
                current.pendingUpdate?.let {
                    current = it
                    current.stale = false
                }
            }
            return Catalog(CardsquareRolesData(roles = current.roles), stale = current.stale)
        }

        override suspend fun actionCards(roleIds: Collection<Int>, force: Boolean): Catalog<CardsquareActionsData> {
            if (force) {
                forceActions.incrementAndGet()
                current.pendingUpdate?.let {
                    current = it
                    current.stale = false
                }
            }
            return Catalog(CardsquareActionsData(actions = current.actions), stale = current.stale)
        }

        override suspend fun decodeCode(code: String): CardsquareDecodeData = error("unused")
        override suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String = error("unused")
    }

    private fun argb(r: Int, g: Int, b: Int): Int = (255 shl 24) or (r shl 16) or (g shl 8) or b

    /** 生成可区分、非背景色的卡面图案（80×120） */
    private fun patternPixels(id: Int, w: Int = 80, h: Int = 120): PixelImage {
        val px = IntArray(w * h)
        val baseR = 35 + (id * 47) % 170
        val baseG = 45 + (id * 83) % 160
        val baseB = 40 + (id * 61) % 170
        for (y in 0 until h) {
            for (x in 0 until w) {
                val band = (x / 6 + y / 9 + id) % 4
                val diag = ((x + y * 2) / 13 + id) % 3
                val block = x in (w / 5 + id % 7)..(w / 2 + id % 5) && y in (h / 4)..(h / 2 + id % 9)
                val r = if (block) 250 - baseR else (baseR + band * 30).coerceAtMost(250)
                val g = if (block) 20 + (id * 7) % 80 else (baseG + diag * 45).coerceAtMost(250)
                val b = if (block) 200 - (id * 11) % 120 else (baseB + band * 25).coerceAtMost(250)
                px[y * w + x] = argb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
            }
        }
        return PixelImage(w, h, px)
    }

    private fun pngBytes(img: PixelImage): ByteArray {
        val bi = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_RGB)
        bi.setRGB(0, 0, img.width, img.height, img.pixels, 0, img.width)
        val out = ByteArrayOutputStream()
        ImageIO.write(bi, "png", out)
        return out.toByteArray()
    }

    private fun pasteCenteredScaled(dst: PixelImage, src: PixelImage, rect: ImageRect) {
        // 让槽位内缩 10% 的裁切区域恰好对应图标内缩 6% 的裁切区域（1 - 2*0.10）/ (1 - 2*0.06)
        val scale = 0.8 / 0.88
        val w = (rect.width * scale).toInt()
        val h = (rect.height * scale).toInt()
        val left = rect.left + (rect.width - w) / 2
        val top = rect.top + (rect.height - h) / 2
        for (y in 0 until h) {
            val sy = (y * src.height / h).coerceIn(0, src.height - 1)
            val dy = top + y
            if (dy !in 0 until dst.height) continue
            for (x in 0 until w) {
                val sx = (x * src.width / w).coerceIn(0, src.width - 1)
                val dx = left + x
                if (dx !in 0 until dst.width) continue
                dst.pixels[dy * dst.width + dx] = src.pixels[sy * src.width + sx]
            }
        }
    }

    private fun deckPng(roleIds: List<Int>, actionIds: List<Int>, patterns: Map<Int, PixelImage>): ByteArray {
        val image = PixelImage(750, 1336, IntArray(750 * 1336) { argb(232, 226, 218) })
        val grid = computeDeckCardGrid(750, 3, 30)
        grid.roleSlots.forEachIndexed { i, slot ->
            val id = roleIds.getOrNull(i) ?: return@forEachIndexed
            pasteCenteredScaled(
                image,
                patterns.getValue(id),
                ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx),
            )
        }
        grid.actionSlots.forEachIndexed { i, slot ->
            val id = actionIds.getOrNull(i) ?: return@forEachIndexed
            pasteCenteredScaled(
                image,
                patterns.getValue(id),
                ImageRect(slot.xPx, slot.yPx, slot.xPx + slot.widthPx, slot.yPx + slot.heightPx),
            )
        }
        return pngBytes(image)
    }

    @Test
    fun `首次同步下载并缓存 再次识别不打网络 目录变更只增量下载`() = runBlocking {
        val patterns = (9001..9003).associateWith { patternPixels(it) } +
            (9101..9105).associateWith { patternPixels(it) }
        val hits = ConcurrentHashMap<String, AtomicInteger>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            hits.computeIfAbsent(path) { AtomicInteger(0) }.incrementAndGet()
            val id = path.removePrefix("/icon/").removeSuffix(".png").toIntOrNull()
            val body = id?.let { patterns[it] }?.let { pngBytes(it) }
            if (body == null) {
                ex.sendResponseHeaders(404, -1)
            } else {
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            ex.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            fun basic(id: Int, name: String, maxCnt: Int) = CardsquareBasic(
                itemId = id,
                name = name,
                icon = "$base/icon/$id.png",
                maxCnt = maxCnt,
            )
            fun oldCards() = FakeCards(
                roles = (9001..9003).map { id -> CardsquareRole(basic = basic(id, "角色$id", 1)) },
                actions = (9101..9104).map { id -> CardsquareActionCard(basic = basic(id, "行动牌$id", 2)) },
            )
            val fakePort = FakeCardsquarePort(oldCards())
            val cacheDir = File.createTempFile("deck-image-cache", "").let {
                it.delete()
                it.mkdirs()
                it.toPath()
            }
            val http = OkHttpClient()
            val importer = DeckImageImporter(fakePort, http, cacheDir)

            val actionsOld = (0 until 30).map { 9101 + (it / 2) % 4 }
            val bytesOld = deckPng(listOf(9001, 9002, 9003), actionsOld, patterns)
            val progress = mutableListOf<DeckImageImportProgress>()
            val first = importer.recognize(bytesOld) { progress += it }
            assertIs<DeckImageRecognitionResult.Success>(first)
            assertEquals(listOf(9001, 9002, 9003), first.roles.map { it.id })
            assertEquals(actionsOld, first.actions.map { it.id })
            assertTrue(first.lowConfidenceNames.isEmpty())
            assertTrue(progress.any { it is DeckImageImportProgress.Recognizing })
            assertEquals(7, hits.size)
            assertTrue(File(cacheDir.toFile(), "deck_image_features.bin").isFile)

            // 新实例同缓存目录：不重新下载图标
            val importer2 = DeckImageImporter(fakePort, http, cacheDir)
            val second = importer2.recognize(bytesOld)
            assertIs<DeckImageRecognitionResult.Success>(second)
            assertEquals(actionsOld, second.actions.map { it.id })
            assertTrue(hits.values.all { it.get() == 1 }, "第二次识别不应再下载图标")

            // 目录新增 1 张行动牌：只下载新增 1 张图标，旧条目复用
            val updated = oldCards().copy(
                actions = (9101..9105).map { id -> CardsquareActionCard(basic = basic(id, "行动牌$id", 2)) },
            )
            fakePort.current = updated
            val importer3 = DeckImageImporter(fakePort, http, cacheDir)
            val actionsNew = (0 until 30).map { if (it < 4) 9105 else 9101 + (it / 2) % 4 }
            val bytesNew = deckPng(listOf(9001, 9002, 9003), actionsNew, patterns)
            val third = importer3.recognize(bytesNew)
            assertIs<DeckImageRecognitionResult.Success>(third)
            assertEquals(actionsNew, third.actions.map { it.id })
            assertEquals(1, hits["/icon/9105.png"]?.get())
            assertTrue(hits.filterKeys { it != "/icon/9105.png" }.values.all { it.get() == 1 })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `新卡未命中低置信时强制刷新目录并重试一次`() = runBlocking {
        val patterns = (9201..9203).associateWith { patternPixels(it) } +
            (9301..9305).associateWith { patternPixels(it) }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val hits = AtomicInteger(0)
        server.createContext("/") { ex ->
            hits.incrementAndGet()
            val id = ex.requestURI.path.removePrefix("/icon/").removeSuffix(".png").toIntOrNull()
            val body = id?.let { patterns[it] }?.let { pngBytes(it) }
            if (body == null) {
                ex.sendResponseHeaders(404, -1)
            } else {
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            ex.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            fun basic(id: Int, maxCnt: Int) = CardsquareBasic(
                itemId = id,
                name = "卡$id",
                icon = "$base/icon/$id.png",
                maxCnt = maxCnt,
            )
            val old = FakeCards(
                roles = (9201..9203).map { CardsquareRole(basic = basic(it, 1)) },
                actions = (9301..9304).map { CardsquareActionCard(basic = basic(it, 2)) },
                stale = false,
            )
            val newer = old.copy(
                actions = (9301..9305).map { CardsquareActionCard(basic = basic(it, 2)) },
                pendingUpdate = null,
            )
            old.pendingUpdate = newer
            val fakePort = FakeCardsquarePort(old)
            val cacheDir = File.createTempFile("deck-image-force", "").let {
                it.delete()
                it.mkdirs()
                it.toPath()
            }
            val importer = DeckImageImporter(fakePort, OkHttpClient(), cacheDir)
            // 先建立旧目录索引并缓存特征
            val roles = (9201..9203).map { it.toLong() }
            val oldActions = (0 until 30).map { 9301 + (it / 2) % 4 }
            val oldPatterns = patterns.filterKeys { it <= 9304 }
            val first = importer.recognize(deckPng(roles.map { it.toInt() }, oldActions, oldPatterns))
            assertIs<DeckImageRecognitionResult.Success>(first)
            assertEquals(7, hits.get())

            // 新卡 9305 出现在图片中，但首次索引来自旧目录；识别低置信/未识别后应 force 刷新目录、增量下载并重试成功
            val newActions = (0 until 30).map { if (it < 4) 9305 else 9301 + (it / 2) % 4 }
            val bytesNew = deckPng(roles.map { it.toInt() }, newActions, patterns)
            val result = importer.recognize(bytesNew)
            assertIs<DeckImageRecognitionResult.Success>(result)
            assertEquals(newActions, result.actions.map { it.id })
            assertTrue(fakePort.forceRoles.get() >= 1, "应强制刷新过角色目录")
            assertEquals(8, hits.get(), "只应额外下载新增的 1 张图标")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `空字节与无效图片返回 ImageUnreadable 且不请求目录`() = runBlocking {
        val fakePort = FakeCardsquarePort(
            FakeCards(roles = emptyList(), actions = emptyList()),
        )
        val cacheDir = File.createTempFile("deck-image-bad", "").let {
            it.delete()
            it.mkdirs()
            it.toPath()
        }
        val importer = DeckImageImporter(fakePort, OkHttpClient(), cacheDir)
        val r1 = importer.recognize(ByteArray(0))
        assertEquals(DeckImageRecognitionResult.Failure(DeckImageImportFailure.ImageUnreadable), r1)
        val r2 = importer.recognize("not an image".toByteArray())
        assertEquals(DeckImageRecognitionResult.Failure(DeckImageImportFailure.ImageUnreadable), r2)
        assertEquals(0, fakePort.forceRoles.get())
        assertEquals(0, fakePort.forceActions.get())
    }
}