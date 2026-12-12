// P1-5：桌面侧文本落盘的原子写工具（ui_prefs / announcement_reads 共用）。
//
// 为什么要原子写：这两个文件都是 UI 频繁写入的小状态（切一次布局、点掉一条公告就写一次），
// 进程被强杀 / 断电时直接 Files.write 会留下半截文件；而 Properties.load、按行读 id 这类
// 「宽容解析」会把半截内容当合法空值吞下去 —— 用户看到的是「偏好又没了」。
// 做法：同目录临时文件 + ATOMIC_MOVE（同卷保证原子），不支持时退化为 REPLACE_EXISTING。
//
// 读侧一律不抛：文件缺失 / 权限异常 / 解析失败都按「没有数据」处理（调用方给空默认值）。

package com.gigi.tcg.data.cache

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

internal object DesktopAtomicFile {

    /** 读出全部字节；不存在 / 不是普通文件 / IO 失败 → null（不抛） */
    fun readBytes(file: Path): ByteArray? = try {
        if (Files.isRegularFile(file)) Files.readAllBytes(file) else null
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /** 读出 UTF-8 文本；同 [readBytes] 的口径 */
    fun readText(file: Path): String? = readBytes(file)?.toString(StandardCharsets.UTF_8)

    /** 原子写 UTF-8 文本；失败抛 IOException（由调用方决定是记日志还是忽略） */
    fun writeText(file: Path, text: String) =
        writeBytes(file, text.toByteArray(StandardCharsets.UTF_8))

    /** 原子写字节：同目录 tmp → ATOMIC_MOVE 覆盖目标 */
    fun writeBytes(file: Path, bytes: ByteArray) {
        val dir = file.toAbsolutePath().parent
            ?: throw IOException("目标文件没有父目录：$file")
        Files.createDirectories(dir)
        val tmp = Files.createTempFile(dir, file.fileName.toString() + ".", ".tmp")
        try {
            Files.write(tmp, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            try {
                Files.deleteIfExists(tmp)
            } catch (_: IOException) {
                // 临时文件清不掉不影响正确性：下次写入会再建新名字
            }
        }
    }
}
