// Windows 桌面凭据存储（P0-C2）：DPAPI 加密文件，语义与 Android 的 CredentialStore 逐条对齐。
//
// 🔴 存储介质差异、语义不差异：
//   • 每个账户的 Cookie 明文各自 DPAPI 加密（CryptProtectData，绑定当前 Windows 用户/机器）后再 Base64
//     写进 JSON 的 slots[uid]；明文**绝不落盘**，日志与异常里也不出现明文/密文；
//   • 🔴 与 Android「解密失败静默当作未登录」刻意不同：文件损坏 / DPAPI 解不开（跨用户、被篡改、
//     系统凭据被清理）一律 **fail-fast 抛 IllegalStateException** —— 静默登出会让用户以为"只是掉线"，
//     实际是凭据被换了机器读不出来，问题被掩盖。只有「文件不存在」= 真未登录，返回空状态。
//
// 文件：`<dataDir>/credentials.json`（生产）；测试注入临时路径。

package com.gigi.tcg.data.auth

import com.gigi.tcg.data.ServerId
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 桌面凭据文件（明文 JSON；只有 [slots]/[legacy] 的值是 DPAPI 密文）。
 * UTF-8 落盘，字段全带默认值 ⇒ 老版本缺字段不炸（同 StoredAccount 的口径）。
 */
@Serializable
data class DesktopCredentialFile(
    val version: Int = 1,
    val activeUid: String? = null,
    val accounts: List<StoredAccount> = emptyList(),
    /** uid -> Base64(DPAPI(cookie)) */
    val slots: Map<String, String> = emptyMap(),
    /** Base64(DPAPI(cookie))：旧版单槽兼容（升级回退 / 调试注入） */
    val legacy: String? = null,
)

/**
 * DPAPI 凭据仓库。
 *
 * 懒加载 + 单锁：所有公开方法都在同一把锁内「读快照 → 改 → 落盘」，
 * 桌面壳可能多实例（各自 new 一个），同一份文件因此必须由实例内锁串行化；
 * P0 只有壳里一个实例，跨实例互斥留到 P1 有多窗口时再说。
 */
class DpapiCredentialStore(private val storeFile: Path) : CredentialVault {

    private val lock = Any()

    /** 懒加载快照；null = 还没读过盘 */
    private var snapshot: DesktopCredentialFile? = null

    // ===== 读取 =====

    /** 当前激活账户的凭据；无激活账户时回退旧版单槽；均无 → null */
    override fun cookieHeader(): String? = synchronized(lock) {
        val file = loaded()
        val active = activeUidOf(file)
        if (active != null) {
            val slot = file.slots[active] ?: return@synchronized null
            return@synchronized unprotect(active, slot)
        }
        file.legacy?.let { return@synchronized unprotect(LEGACY_UID, it) }
        null
    }

    override fun cookieHeaderFor(uid: String): String? = synchronized(lock) {
        if (!CredentialIndex.isSafeUid(uid)) return@synchronized null
        val slot = loaded().slots[uid] ?: return@synchronized null
        unprotect(uid, slot)
    }

    /** V37-I：null/空白 uid 回落激活账户语义（含旧版单槽回退），与 Android 版同义 */
    override fun cookieHeader(uid: String?): String? =
        if (uid.isNullOrEmpty()) cookieHeader() else cookieHeaderFor(uid)

    override fun accounts(): List<StoredAccount> = synchronized(lock) { loaded().accounts }

    override fun activeUid(): String? = synchronized(lock) { activeUidOf(loaded()) }

    // ===== 写入 =====

    override fun save(cookieFragments: String, account: StoredAccount) {
        require(CredentialIndex.isSafeUid(account.uid)) { "非法 uid：拒绝用作存储键" }
        synchronized(lock) {
            val file = loaded()
            val rest = file.accounts.filterNot { it.uid == account.uid }
            val record = account.copy(lastActiveEpochMs = System.currentTimeMillis())
            persist(
                file.copy(
                    activeUid = record.uid,
                    accounts = listOf(record) + rest,
                    slots = file.slots + (record.uid to protect(cookieFragments)),
                    legacy = null,
                ),
            )
        }
    }

    /** 旧版单槽写：有已登记激活账户则只更新该账户槽，否则写旧版单槽 */
    override fun save(cookieFragments: String) {
        synchronized(lock) {
            val file = loaded()
            val active = activeUidOf(file)
            if (active != null && file.accounts.any { it.uid == active }) {
                persist(file.copy(slots = file.slots + (active to protect(cookieFragments)), legacy = null))
            } else {
                persist(file.copy(legacy = protect(cookieFragments)))
            }
        }
    }

    /** 仅置激活（原位更新：只改该条 lastActiveEpochMs，索引顺序不动） */
    override fun setActiveUid(uid: String) {
        synchronized(lock) {
            if (!CredentialIndex.isSafeUid(uid)) return
            val file = loaded()
            val next = CredentialIndex.activateInPlace(file.accounts, uid, System.currentTimeMillis()) ?: return
            persist(file.copy(accounts = next, activeUid = uid))
        }
    }

    override fun updateAccountAvatar(uid: String, avatar: String?): Boolean = synchronized(lock) {
        val file = loaded()
        val next = CredentialIndex.replaceAvatar(file.accounts, uid, avatar) ?: return@synchronized false
        persist(file.copy(accounts = next))
        true
    }

    /**
     * 升级收养：无正式账户且有旧版单槽 ⇒ 解密后按账户重存并清旧槽。
     * 解密失败会抛（fail-fast），不会被当成"没有旧凭据"悄悄跳过。
     */
    override fun adoptActiveCookie(uid: String, server: ServerId, nickname: String?): Boolean = synchronized(lock) {
        val file = loaded()
        val active = activeUidOf(file)
        if (active != null && file.accounts.any { it.uid == active }) return@synchronized false
        if (!CredentialIndex.isSafeUid(uid)) return@synchronized false
        val legacy = file.legacy ?: return@synchronized false
        val cookie = unprotect(LEGACY_UID, legacy)
        val rest = file.accounts.filterNot { it.uid == uid }
        val record = StoredAccount(
            uid = uid,
            nickname = nickname,
            serverId = server.id,
            lastActiveEpochMs = System.currentTimeMillis(),
        )
        persist(
            file.copy(
                activeUid = uid,
                accounts = listOf(record) + rest,
                slots = file.slots + (uid to protect(cookie)),
                legacy = null,
            ),
        )
        true
    }

    override fun removeAccount(uid: String): List<StoredAccount> = synchronized(lock) {
        val file = loaded()
        if (!CredentialIndex.isSafeUid(uid)) return@synchronized file.accounts
        val wasActive = activeUidOf(file) == uid
        val rest = file.accounts.filterNot { it.uid == uid }
        persist(
            file.copy(
                activeUid = if (wasActive) null else file.activeUid,
                accounts = rest,
                slots = file.slots - uid,
                legacy = if (wasActive) null else file.legacy,
            ),
        )
        rest
    }

    override fun clearLegacy() {
        synchronized(lock) {
            val file = loaded()
            if (file.legacy == null) return
            persist(file.copy(legacy = null))
        }
    }

    /** 全清（调试/测试用）：与 Android `clear()` 同义，落一份空状态而不是删文件 */
    fun clear() {
        synchronized(lock) {
            persist(DesktopCredentialFile())
        }
    }

    // ===== 状态装载 =====

    /** 激活 uid 生效的判据与 Android 版一致：合法 + 确在索引里 */
    private fun activeUidOf(file: DesktopCredentialFile): String? =
        file.activeUid?.takeIf { uid -> CredentialIndex.isSafeUid(uid) && file.accounts.any { it.uid == uid } }

    private fun loaded(): DesktopCredentialFile {
        snapshot?.let { return it }
        val file = readFromDisk()
        snapshot = file
        return file
    }

    /**
     * 读盘：不存在 → 空状态（真未登录）；存在但 JSON 坏/版本非法 → 抛损坏（绝不静默登出）。
     * 空文件（0 字节）按"刚创建还没写"处理，等同不存在。
     */
    private fun readFromDisk(): DesktopCredentialFile {
        if (!Files.exists(storeFile)) return DesktopCredentialFile()
        val text = try {
            String(Files.readAllBytes(storeFile), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            throw IllegalStateException("凭据文件损坏：$storeFile", e)
        }
        if (text.isBlank()) return DesktopCredentialFile()
        val parsed = try {
            JSON.decodeFromString<DesktopCredentialFile>(text)
        } catch (e: SerializationException) {
            throw IllegalStateException("凭据文件损坏：$storeFile", e)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("凭据文件损坏：$storeFile", e)
        }
        if (parsed.version != CURRENT_VERSION) {
            throw IllegalStateException("凭据文件损坏：$storeFile（版本 ${parsed.version} 不受支持）")
        }
        return parsed
    }

    // ===== 落盘 =====

    private fun persist(next: DesktopCredentialFile) {
        val target = storeFile.toAbsolutePath()
        val parent = target.parent
        if (parent != null) Files.createDirectories(parent)
        val bytes = JSON.encodeToString(DesktopCredentialFile.serializer(), next).toByteArray(StandardCharsets.UTF_8)
        val temp = if (parent != null) parent.resolve("${target.fileName}.tmp") else target.resolveSibling("${target.fileName}.tmp")
        Files.write(temp, bytes)
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            // 跨卷/文件系统不支持原子替换时回退普通移动；仍失败则冒泡（写不进去必须让上层知道）
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        }
        snapshot = next
    }

    // ===== DPAPI =====

    private fun protect(plain: String): String {
        val cipher = runCatching {
            Crypt32Util.cryptProtectData(plain.toByteArray(StandardCharsets.UTF_8), UI_FORBIDDEN)
        }.getOrElse { throw IllegalStateException("DPAPI 加密失败：无法写入本机凭据", it) }
        return Base64.getEncoder().encodeToString(cipher)
    }

    /**
     * 解密一个槽位。失败**不返回 null**：跨用户/篡改/系统凭据被清理必须显形（见文件头红线）。
     * 异常文案只带 uid，不带明文/密文。
     */
    private fun unprotect(uid: String, encoded: String): String {
        val payload = try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("DPAPI 解密失败（uid=$uid）：请勿删除系统凭据，重新扫码登录", e)
        }
        val plain = try {
            Crypt32Util.cryptUnprotectData(payload, UI_FORBIDDEN)
        } catch (e: Throwable) {
            throw IllegalStateException("DPAPI 解密失败（uid=$uid）：请勿删除系统凭据，重新扫码登录", e)
        }
        return String(plain, StandardCharsets.UTF_8)
    }

    private companion object {
        const val CURRENT_VERSION = 1

        /** 旧版单槽在异常文案里的代称（不是合法 uid，绝不用于 slots 键） */
        const val LEGACY_UID = "legacy"

        /** 无 UI 参与解密（服务/无桌面会话场景下 DPAPI 默认会尝试弹窗） */
        const val UI_FORBIDDEN = WinCrypt.CRYPTPROTECT_UI_FORBIDDEN

        val JSON = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
            encodeDefaults = true
        }
    }
}
