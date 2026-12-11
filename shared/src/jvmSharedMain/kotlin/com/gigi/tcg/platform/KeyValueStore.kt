// 键值存储（P0-C1）：shared 里替代 SharedPreferences 的最小接口。
// 桌面实现 = 属性文件（[PropertiesKeyValueStore]）；Android 侧 P1 再接 SharedPreferences 现实版。
// 值一律按 UTF-8 明文存盘 —— 只放非敏感的偏好/缓存键（凭据走 CredentialVault）。

package com.gigi.tcg.platform

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties

interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

/**
 * 属性文件实现（桌面）。
 *
 * 写盘策略：**临时文件 + 原子替换** —— 直接覆写中途断电会留下半截 properties，
 * 下次启动整份偏好丢失；临时文件同目录保证 move 不跨卷（跨卷时 ATOMIC_MOVE 会抛），
 * 故失败回退普通 REPLACE_EXISTING 移动。写操作 synchronized，读写都在同一把锁里。
 */
class PropertiesKeyValueStore(private val file: Path) : KeyValueStore {

    private val lock = Any()

    private val properties: Properties by lazy { load() }

    override fun getString(key: String): String? = synchronized(lock) { properties.getProperty(key) }

    override fun putString(key: String, value: String) {
        synchronized(lock) {
            properties.setProperty(key, value)
            flush()
        }
    }

    override fun remove(key: String) {
        synchronized(lock) {
            if (properties.remove(key) == null) return
            flush()
        }
    }

    override fun keys(): Set<String> = synchronized(lock) { properties.stringPropertyNames().toSet() }

    private fun load(): Properties {
        val loaded = Properties()
        runCatching {
            if (Files.exists(file)) {
                // 用 Reader 而非 InputStream：Properties.load(InputStream) 按 ISO-8859-1 解码，中文值会烂
                Files.newBufferedReader(file, StandardCharsets.UTF_8).use { loaded.load(it) }
            }
        }
        return loaded
    }

    private fun flush() {
        val parent = file.toAbsolutePath().parent
        if (parent != null) Files.createDirectories(parent)
        val temp = Files.createTempFile(parent, file.fileName.toString(), ".tmp")
        try {
            Files.newBufferedWriter(temp, StandardCharsets.UTF_8).use { writer ->
                properties.store(writer, "GIGI preferences")
            }
            runCatching {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }.onFailure {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(temp) }
        }
    }
}
