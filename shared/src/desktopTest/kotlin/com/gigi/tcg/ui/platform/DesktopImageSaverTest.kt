// P2-4：桌面图片落盘（卡面/卡背/技能图标 + 二维码）的单测。
//
// 全部在临时目录里跑，chooser / 字节来源都注入 ⇒ 不弹真对话框、不联网：
// 覆盖 Saved / Cancelled / 写失败三分支 + 命名/目录/去重/二维码 PNG 口径。
// 真实「点保存 → 落盘 → 查看」由 .task/evidence/P2-4 的真窗证据承担。

package com.gigi.tcg.ui.platform

import com.gigi.tcg.di.ImageSaveResult
import com.gigi.tcg.ui.login.encodeQrBitmap
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient

class DesktopImageSaverTest {

    private val root: Path = Paths.get("build", "tmp", "p2-4", "image-saver")
    private val pictures: Path = root.resolve("Pictures")
    private val now = LocalDateTime.of(2026, 12, 12, 18, 30)

    /** 12 字节假 PNG 头：落盘只关心「字节原样 + 原子性」，像素口径由二维码测试覆盖 */
    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)

    @AfterTest
    fun clean() {
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    private fun saver(
        chooseTarget: (String, String, Path) -> Path? = { _, _, _ -> null },
        bytes: ByteArray = pngBytes,
    ) = DesktopImageSaver(
        // 测试永不发请求（fetchBytes 已注入），这里只需要一个可构造的实例
        http = OkHttpClient(),
        picturesRoot = pictures,
        now = { now },
        chooseTarget = chooseTarget,
        fetchBytes = { bytes },
    )

    // ===== 纯函数口径 =====

    @Test
    fun albumDirOmitsBlankSegments() {
        assertEquals(pictures.resolve("GIGI"), albumDirFor(pictures, null, null))
        assertEquals(pictures.resolve("GIGI"), albumDirFor(pictures, "", "  "))
        assertEquals(
            pictures.resolve("GIGI").resolve("技能图标").resolve("261958214"),
            albumDirFor(pictures, "技能图标", "261958214"),
        )
        // 用户可控串不能把文件带出相册根（`..` / 内嵌分隔符一律清洗）
        assertEquals(pictures.resolve("GIGI").resolve(".._"), albumDirFor(pictures, "..\\", null))
        assertEquals(pictures.resolve("GIGI"), albumDirFor(pictures, "..", null))
    }

    @Test
    fun albumRelativePathUsesForwardSlashes() {
        assertEquals("Pictures/GIGI", desktopAlbumRelativePath(null))
        assertEquals("Pictures/GIGI/二维码", desktopAlbumRelativePath("二维码"))
        assertEquals("Pictures/GIGI/二维码", desktopAlbumRelativePath(" 二维码 "))
    }

    @Test
    fun fileNameSanitizesIllegalCharsAndNormalizesExtension() {
        assertEquals("卡_面__.png", imageFileName("卡/面*?", "PNG"))
        assertEquals("卡面.gif", imageFileName("卡面", ".GIF"))
        // 扩展名怪值回落 png（Android 侧只会给 png/gif/jpg）
        assertEquals("卡面.png", imageFileName("卡面", ""))
        assertEquals("卡面.png", imageFileName("卡面", "??"))
    }

    @Test
    fun fileNameTruncatesAndFallsBackWhenBlank() {
        val long = "面".repeat(200)
        val name = imageFileName(long, "png")
        assertEquals(60 + ".png".length, name.length)
        // 空白 / 全是点 ⇒ 回落「卡面」（同一 TextKeys 兜底，与 Android 逐字一致）
        assertEquals("卡面.png", imageFileName("   ", "png"))
        assertEquals("卡面.png", imageFileName("...", "png"))
    }

    @Test
    fun uniqueImageFileAppendsDashIndex() {
        Files.createDirectories(root)
        val first = root.resolve("卡面.png")
        assertEquals(first, uniqueImageFile(first))
        Files.write(first, byteArrayOf(1))
        val second = uniqueImageFile(first)
        assertEquals("卡面-1.png", second.fileName.toString())
        Files.write(second, byteArrayOf(2))
        // 占用名字的**目录**也要跳过（否则 move 到同名目录里，图就丢了）
        Files.createDirectories(root.resolve("卡面-2.png"))
        assertEquals("卡面-3.png", uniqueImageFile(first).fileName.toString())
    }

    // ===== 落盘三分支 =====

    @Test
    fun saveWritesBytesToChosenPathAndReturnsHandle() = runTest {
        Files.createDirectories(pictures.resolve("GIGI"))
        val target = pictures.resolve("GIGI").resolve("甘雨.png")
        val result = saver(chooseTarget = { defaultName, title, initialDir ->
            assertEquals("甘雨.png", defaultName)
            assertEquals(IMAGE_SAVE_DIALOG_TITLE, title)
            assertEquals(pictures.resolve("GIGI"), initialDir)
            target
        }).saveImage("https://example.com/ganyu.png", "甘雨", "png", "image/png", null, null)

        val saved = assertIs<ImageSaveResult.Saved>(result)
        assertEquals(target.toAbsolutePath().toString(), saved.handle)
        assertTrue(pngBytes.contentEquals(Files.readAllBytes(target)))
        // 原子写的 tmp 不能残留
        Files.list(target.parent).use { list -> assertTrue(list.noneMatch { it.fileName.toString().endsWith(".tmp") }) }
    }

    @Test
    fun cancelReturnsCancelledAndWritesNothing() = runTest {
        var opened = 0
        val result = saver(chooseTarget = { _, _, _ ->
            opened += 1
            null
        }).saveImage("https://example.com/x.png", "X", "png", "image/png", "角色牌", "261958214")

        assertEquals(ImageSaveResult.Cancelled, result)
        assertEquals(1, opened)
        // 默认目录会为「对话框初始目录」提前建好，但里面不能出现任何文件
        val album = albumDirFor(pictures, "角色牌", "261958214")
        if (Files.isDirectory(album)) {
            Files.list(album).use { list -> assertEquals(0L, list.count()) }
        }
    }

    @Test
    fun writeFailureSurfacesReadableReason() = runTest {
        Files.createDirectories(root)
        // 目标父路径是「文件」⇒ 建目录必定失败，落盘报可读原因（不能是空 message）
        val blocker = root.resolve("not-a-dir")
        Files.write(blocker, byteArrayOf(1))
        val target = blocker.resolve("卡面.png")

        val error = runCatching {
            saver(chooseTarget = { _, _, _ -> target })
                .saveImage("https://example.com/x.png", "卡面", "png", "image/png", null, null)
        }.exceptionOrNull()

        val io = assertIs<IOException>(error)
        assertContains(io.message.orEmpty(), "写入失败")
        assertFalse(Files.exists(target))
    }

    @Test
    fun chosenPathOutsideAlbumDirIsNotDeduplicated() = runTest {
        // 用户显式选了别处 + 同名文件已在：桌面语义是「照他选的写」（覆盖确认交给系统对话框）
        Files.createDirectories(root.resolve("desktop"))
        val target = root.resolve("desktop").resolve("卡面.png")
        Files.write(target, byteArrayOf(7, 7))

        val saved = assertIs<ImageSaveResult.Saved>(
            saver(chooseTarget = { _, _, _ -> target })
                .saveImage("https://example.com/x.png", "卡面", "png", "image/png", null, null),
        )

        assertEquals(target.toAbsolutePath(), Paths.get(saved.handle!!))
        assertTrue(pngBytes.contentEquals(Files.readAllBytes(target)))
    }

    @Test
    fun sameNameInsideAlbumDirGetsSuffix() = runTest {
        val album = albumDirFor(pictures, null, null)
        Files.createDirectories(album)
        val occupied = album.resolve("卡面.png")
        Files.write(occupied, byteArrayOf(3))

        val saved = assertIs<ImageSaveResult.Saved>(
            saver(chooseTarget = { _, _, _ -> occupied })
                .saveImage("https://example.com/x.png", "卡面", "png", "image/png", null, null),
        )

        assertEquals("卡面-1.png", Paths.get(saved.handle!!).fileName.toString())
        assertEquals(1, Files.readAllBytes(occupied).size) // 原图（1 字节）未被覆盖
    }

    // ===== 二维码 =====

    @Test
    fun qrPngEncodingStartsWithPngMagic() {
        val bytes = encodePng(encodeQrBitmap("https://passport.mihoyo.com/qr?t=1", 120))
        assertTrue(bytes.size > 100)
        assertEquals(
            listOf(0x89.toByte(), 0x50, 0x4E, 0x47),
            bytes.take(4),
        )
    }

    @Test
    fun qrSaveLandsInAlbumDirWithDatedNameAndDedupes() = runTest {
        val base = "扫码登录_${LocalDate.of(2026, 12, 12)}"
        val qr = encodeQrBitmap("https://passport.mihoyo.com/qr?t=1", 120)
        val subject = saver()

        val first = assertIs<ImageSaveResult.Saved>(subject.saveQrPng(qr, base, "二维码"))
        val second = assertIs<ImageSaveResult.Saved>(subject.saveQrPng(qr, base, "二维码"))

        val expectedDir = pictures.resolve("GIGI").resolve("二维码")
        assertEquals(expectedDir.resolve("$base.png").toAbsolutePath(), Paths.get(first.handle!!))
        assertEquals(expectedDir.resolve("$base-1.png").toAbsolutePath(), Paths.get(second.handle!!))
        val bytes = Files.readAllBytes(Paths.get(first.handle!!))
        assertEquals(listOf(0x89.toByte(), 0x50, 0x4E, 0x47), bytes.take(4))
        // 二维码不带 UID 一级，路径里不能出现空段
        assertEquals("Pictures/GIGI/二维码", subject.albumRelativePath("二维码"))
    }

    @Test
    fun qrSaveFallsBackToDatedNameWhenBaseIsBlank() = runTest {
        val saved = assertIs<ImageSaveResult.Saved>(
            saver().saveQrPng(encodeQrBitmap("https://x.test/qr", 80), "  ", "二维码"),
        )
        assertEquals("扫码登录_2026-12-12.png", Paths.get(saved.handle!!).fileName.toString())
    }

    @Test
    fun deleteSavedQrOnlyTouchesAlbumDir() = runTest {
        val inside = pictures.resolve("GIGI").resolve("二维码").resolve("扫码登录_2026-12-12.png")
        Files.createDirectories(inside.parent)
        Files.write(inside, byteArrayOf(1))
        val outside = root.resolve("用户自己的图.png")
        Files.write(outside, byteArrayOf(1))

        val subject = saver()
        subject.deleteSavedQr(inside.toString())
        subject.deleteSavedQr(outside.toString())
        subject.deleteSavedQr(null)
        subject.deleteSavedQr("  ")
        subject.deleteSavedQr("不是路径::\\/@")

        assertFalse(Files.exists(inside))
        assertTrue(Files.exists(outside), "相册目录外的文件绝不能被删")
    }
}
