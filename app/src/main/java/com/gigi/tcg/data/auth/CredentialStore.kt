// Keystore + AES-GCM 凭据存储（设计文档 §3.4，⑧⑨⑩ 多账户扩展）——**Android 平台实现**。
// P0-B2a：账户索引模型（StoredAccount）、平台契约（CredentialVault）与索引纯函数（CredentialIndex）
// 已迁入 :shared 的 com.gigi.tcg.data.auth；本文件只剩 Keystore/SharedPreferences 落地与委托壳。
// 明文仅出现在 [save] 参数与 [cookieHeader] 返回值；磁盘上只有 Base64(IV + 密文)。
// 槽位模型：每个账户一个 Keystore 别名 gigi_credentials_key_<uid> 与一个密文 prefs 键 ciphertext_<uid>；
// 另有账户索引（uid/nickname/serverId/lastActiveEpochMs，JSON 串）与 activeUid 键存于同一 prefs，
// 索引序稳定：新登录提到最前，切换激活只**原位**更新 lastActiveEpochMs（V39-D，不重排列表）。
// 旧版单槽（ciphertext / gigi_credentials_key）保留为兼容与升级回退：
// 无激活账户时 cookieHeader() 回退读取旧槽（androidTest 注入与升级用户），
// 登录校验成功时由 Gate 经 adoptActiveCookie 收养为正式账户。

package com.gigi.tcg.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.gigi.tcg.data.ServerId
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class CredentialStore(context: Context) : CredentialVault {

    private val appContext = context.applicationContext

    private val prefs =
        appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    // ===== 读取 =====

    /** 当前激活账户的凭据（Cookie 头）；无激活账户时回退旧版单槽；均无 → null */
    override fun cookieHeader(): String? {
        val uid = activeUid()
        if (uid != null) return decryptForKey(CredentialIndex.cipherPrefsKey(uid), CredentialIndex.keyAlias(uid))
        return decryptForKey(LEGACY_CIPHER_KEY, LEGACY_KEY_ALIAS)
    }

    override fun cookieHeaderFor(uid: String): String? {
        if (!CredentialIndex.isSafeUid(uid)) return null
        return decryptForKey(CredentialIndex.cipherPrefsKey(uid), CredentialIndex.keyAlias(uid))
    }

    /** V37-I：网络层按请求目标账户取凭据；null/空白 uid 回落激活账户语义（含旧版单槽回退） */
    override fun cookieHeader(uid: String?): String? =
        if (uid.isNullOrEmpty()) cookieHeader() else cookieHeaderFor(uid)

    /** 账户索引（顺序稳定：新登录在最前，切换激活不重排）；索引损坏时返回空列表，视为无账户 */
    override fun accounts(): List<StoredAccount> = CredentialIndex.parseAccountIndex(prefs.getString(KEY_INDEX, null))

    /** 当前激活账户 uid（无/非法 → null） */
    override fun activeUid(): String? = prefs.getString(KEY_ACTIVE_UID, null)
        ?.takeIf { CredentialIndex.isSafeUid(it) && accounts().any { account -> account.uid == it } }

    // ===== 写入（新登录 / 静默续命成功） =====

    /**
     * 账户级落盘：密文写该账户槽位 + 索引去重后提到最前 + 置为激活。
     * 与旧版单参 [save] 不同，本方法维护完整索引（⑨多账户）。
     */
    override fun save(cookieFragments: String, account: StoredAccount) {
        require(CredentialIndex.isSafeUid(account.uid)) { "非法 uid：拒绝用作存储键" }
        saveCiphertext(
            CredentialIndex.cipherPrefsKey(account.uid),
            CredentialIndex.keyAlias(account.uid),
            cookieFragments,
        )
        clearLegacy()
        val rest = accounts().filterNot { it.uid == account.uid }
        val record = account.copy(lastActiveEpochMs = System.currentTimeMillis())
        writeIndex(listOf(record) + rest)
        prefs.edit().putString(KEY_ACTIVE_UID, record.uid).apply()
    }

    /**
     * 旧版单槽写（兼容 androidTest 凭据注入）：有已登记激活账户时只更新该账户密文
     * （不动索引/激活），否则写旧版单槽（供 cookieHeader 回退读取）。
     */
    override fun save(cookieFragments: String) {
        val uid = activeUid()
        if (uid != null && accounts().any { it.uid == uid }) {
            saveCiphertext(CredentialIndex.cipherPrefsKey(uid), CredentialIndex.keyAlias(uid), cookieFragments)
            clearLegacy()
        } else {
            saveCiphertext(LEGACY_CIPHER_KEY, LEGACY_KEY_ALIAS, cookieFragments)
        }
    }

    /**
     * 仅把 [uid] 置为激活（🔴 **原位更新**：只改该条 lastActiveEpochMs，索引顺序不动）。
     * V39-D：旧实现把选中项提到最前（列表重排），用户视角=「切账户时账户列表跳顺序」；
     * 勾选符号本就由 UI 端 `uid == activeUid` 决定，顺序不动才只有勾在动。
     */
    override fun setActiveUid(uid: String) {
        if (!CredentialIndex.isSafeUid(uid)) return
        val next = CredentialIndex.activateInPlace(accounts(), uid, System.currentTimeMillis()) ?: return
        writeIndex(next)
        prefs.edit().putString(KEY_ACTIVE_UID, uid).apply()
    }

    /**
     * 头像回填（V36/2b）：只改索引里 [uid] 账户的 avatar，不动激活键、顺序与密文。
     * 判据是纯函数 [CredentialIndex.replaceAvatar]（JVM 单测锁死）：uid 未命中 / 头像空白 / 同值 ⇒ 不写、返回 false，
     * 调用方据返回值决定要不要 refreshAccounts()（同值不刷，避免每次进「我的」页都惊动账户列表）。
     */
    override fun updateAccountAvatar(uid: String, avatar: String?): Boolean {
        val next = CredentialIndex.replaceAvatar(accounts(), uid, avatar) ?: return false
        writeIndex(next)
        return true
    }

    // ===== ⑩ 升级收养：旧版单槽凭据 → 正式账户 =====

    /**
     * 激活凭据尚无账户记录时（旧版升级用户），以校验得到的 [uid]/[server] 收养：
     * 旧槽密文解密后按账户槽重加密落盘，删除旧别名，建索引并激活。
     * 返回是否发生了收养。
     */
    override fun adoptActiveCookie(uid: String, server: ServerId, nickname: String?): Boolean {
        val active = activeUid()
        if (active != null && accounts().any { it.uid == active }) return false
        if (!CredentialIndex.isSafeUid(uid)) return false
        val legacy = decryptForKey(LEGACY_CIPHER_KEY, LEGACY_KEY_ALIAS) ?: return false
        save(legacy, StoredAccount(uid = uid, nickname = nickname, serverId = server.id))
        prefs.edit().remove(LEGACY_CIPHER_KEY).apply()
        deleteAlias(LEGACY_KEY_ALIAS)
        return true
    }

    // ===== ⑨ 退出当前账户 =====

    /**
     * 退出 [uid]：清该账户密文 + 删其 Keystore 别名 + 从索引移除（激活键仅当被退账户为激活时清除）。
     * 返回剩余账户（索引序不变）；调用方决定切换下一个还是回登录页。
     */
    override fun removeAccount(uid: String): List<StoredAccount> {
        if (!CredentialIndex.isSafeUid(uid)) return accounts()
        prefs.edit().remove(CredentialIndex.cipherPrefsKey(uid)).apply()
        if (activeUid() == uid) {
            prefs.edit().remove(KEY_ACTIVE_UID).apply()
            clearLegacy()
        }
        deleteAlias(CredentialIndex.keyAlias(uid))
        val rest = accounts().filterNot { it.uid == uid }
        writeIndex(rest)
        return rest
    }

    override fun clearLegacy() {
        prefs.edit().remove(LEGACY_CIPHER_KEY).apply()
        deleteAlias(LEGACY_KEY_ALIAS)
    }

    /** 旧版全清（androidTest 用）：清全部密文/索引/激活键 + 删除索引内与旧版全部 Keystore 别名 */
    fun clear() {
        val keyStore = try {
            keyStore()
        } catch (e: GeneralSecurityException) {
            null
        }
        val aliases = buildSet {
            add(LEGACY_KEY_ALIAS)
            addAll(accounts().map { CredentialIndex.keyAlias(it.uid) })
            try {
                keyStore?.aliases()?.let { entries ->
                    while (entries.hasMoreElements()) {
                        val alias = entries.nextElement()
                        if (alias.startsWith(CredentialIndex.keyAlias(""))) add(alias)
                    }
                }
            } catch (e: GeneralSecurityException) {
            }
        }
        prefs.edit().clear().apply()
        try {
            keyStore?.let { store ->
                aliases.forEach { alias ->
                    if (store.containsAlias(alias)) store.deleteEntry(alias)
                }
            }
        } catch (e: GeneralSecurityException) {
        }
    }

    // ===== 内部（Android 落地：Keystore / SharedPreferences） =====

    private fun saveCiphertext(prefsKey: String, alias: String, plaintext: String) {
        // Keystore 密钥要求随机加密（setRandomizedEncryptionRequired(true)），
        // 加密 IV 必须由系统生成并从 cipher.iv 回读，调用方传入会抛
        // InvalidAlgorithmParameterException: Caller-provided IV not permitted。
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtainKey(alias))
        val iv = requireNotNull(cipher.iv) { "Keystore did not provide a GCM IV" }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val payload = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(ciphertext, 0, payload, iv.size, ciphertext.size)
        prefs.edit()
            .putString(prefsKey, Base64.encodeToString(payload, Base64.NO_WRAP))
            .apply()
    }

    private fun decryptForKey(prefsKey: String, alias: String): String? {
        val encoded = prefs.getString(prefsKey, null) ?: return null
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            if (payload.size <= GCM_IV_BYTES) return null
            val iv = payload.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = payload.copyOfRange(GCM_IV_BYTES, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val key = existingKey(alias) ?: return null
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null // 密文损坏/密钥失效 → 视为未登录，不抛出
        } catch (e: IllegalArgumentException) {
            null // Base64 解码失败等
        }
    }

    private fun deleteAlias(alias: String) {
        try {
            val keyStore = keyStore()
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        } catch (e: GeneralSecurityException) {
            // 密钥本就不可用时，密文已清除即可
        }
    }

    private fun writeIndex(accounts: List<StoredAccount>) {
        prefs.edit()
            .putString(KEY_INDEX, CredentialIndex.encodeAccountIndex(accounts))
            .apply()
    }

    private fun existingKey(alias: String): SecretKey? =
        try {
            (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        } catch (e: GeneralSecurityException) {
            null
        }

    private fun obtainKey(alias: String): SecretKey {
        val keyStore = keyStore()
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore =
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    internal companion object {
        const val PREFS_FILE: String = "gigi_credentials"

        // 旧版单槽（升级回退 / androidTest 注入）
        const val LEGACY_CIPHER_KEY: String = "ciphertext"
        const val LEGACY_KEY_ALIAS: String = "gigi_credentials_key"

        const val KEY_INDEX: String = "account_index"
        const val KEY_ACTIVE_UID: String = "active_uid"

        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128

        // ===== 委托壳（P0-B2a）：实现已迁 :shared 的 CredentialIndex，签名与语义保持不变，
        //       Android 测试与调用点零改动 =====

        /** ⑨ 槽位密文 prefs 键（uid 白名单见 [isSafeUid]，防 prefs 键注入） */
        fun cipherPrefsKey(uid: String): String = CredentialIndex.cipherPrefsKey(uid)

        /** ⑨ 槽位 Keystore 别名（per-account 密钥，退出=删该别名） */
        fun keyAlias(uid: String): String = CredentialIndex.keyAlias(uid)

        fun encodeAccountIndex(accounts: List<StoredAccount>): String =
            CredentialIndex.encodeAccountIndex(accounts)

        /** uid 白名单：仅字母/数字/下划线/连字符 */
        fun isSafeUid(uid: String): Boolean = CredentialIndex.isSafeUid(uid)

        /** 索引反序列化（纯函数）：空/损坏 → 空列表，绝不抛出 */
        fun parseAccountIndex(raw: String?): List<StoredAccount> = CredentialIndex.parseAccountIndex(raw)

        /** 激活账户的原位更新判据（null = 不落盘） */
        fun activateInPlace(
            accounts: List<StoredAccount>,
            uid: String,
            nowMs: Long,
        ): List<StoredAccount>? = CredentialIndex.activateInPlace(accounts, uid, nowMs)

        /** 替换索引中 [uid] 账户头像的判据（null = 无需落盘） */
        fun replaceAvatar(
            accounts: List<StoredAccount>,
            uid: String,
            avatar: String?,
        ): List<StoredAccount>? = CredentialIndex.replaceAvatar(accounts, uid, avatar)
    }
}
