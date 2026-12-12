// 凭据存储的**平台无关契约**（P0-B2a）：账户索引数据模型 + 平台实现接口 + 索引纯函数。
// Android 实现见 app 的 data/auth/CredentialStore.kt（Keystore + AES-GCM + SharedPreferences）；
// 桌面实现（DPAPI + 明文文件）留给 P0-C2，这里只钉形状。
// 明文只出现在 [CredentialVault.save] 参数与 cookieHeader 返回值；平台实现负责密文落地。

package com.gigi.tcg.data.auth

import com.gigi.tcg.data.ServerId
import com.gigi.tcg.data.api.CredentialSource
import com.gigi.tcg.i18n.LocaleStrings
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 多账户索引元素（uid 为身份键 = 原神 game_uid；服务器与账户在登录时绑定，⑧）
 *
 * [avatar]：角色头像 URL（「我的」页账户行用）。登录/续命时若 getUserGameRolesByCookie
 * 下发则落盘，实测该接口**不下发** avatar_url ⇒ 主来源是「我的」页装载链对
 * my_home_page `page_info.avatar_url` 的回填（V36/2b，CredentialVault.updateAccountAvatar）。
 * 🔴 **必须带默认值**：索引是 JSON 串、存量数据里根本没有这个键，
 * kotlinx.serialization 只在字段有默认值时才允许缺失，否则整个索引解析抛异常 →
 * [CredentialIndex.parseAccountIndex] 把它当成"索引损坏"返回空列表 → **老用户直接掉登录态**。
 * 服务端不下发头像 / 旧账号缺字段 ⇒ null，UI 回落圆形占位。
 */
@Serializable
data class StoredAccount(
    val uid: String = "",
    val nickname: String? = null,
    val serverId: String = ServerId.DEFAULT.id,
    val lastActiveEpochMs: Long = 0L,
    val avatar: String? = null,
) {
    /** 绑定服务器（索引数据损坏/非法标识符时兜底默认服务器） */
    fun server(): ServerId = ServerId.from(serverId) ?: ServerId.DEFAULT

    /**
     * 菜单展示名：昵称缺失时以 uid 尾号兜底，保证可区分。
     * P0-B2a：不再持有 R 常量 ⇒ id 固定 -1（平台解析器对非法 id 必抛）恒回落字面量；
     * 文案与 Android 侧 account_default_nickname（"玩家%1$s"）逐字一致，P1 迁 Compose Resources 时恢复多语言。
     */
    fun displayName(): String = nickname?.takeIf { it.isNotBlank() }
        ?: LocaleStrings.getOrDefault(-1, "玩家%1\$s", uid.takeLast(4))
}

/**
 * 凭据仓库（平台无关）。Android = Keystore 密文槽；桌面 = DPAPI 密文文件（P0-C2）。
 *
 * 语义契约（与旧 CredentialStore 一一对应，勿改）：
 * - 每个账户一个密文槽；索引（uid/nickname/serverId/lastActiveEpochMs/avatar）顺序稳定，
 *   新登录提到最前，切换激活只原位改 lastActiveEpochMs，不重排；
 * - 旧版单槽（ciphertext / gigi_credentials_key）保留为升级回退与 androidTest 注入通道；
 * - 索引损坏 ⇒ 视为无账户（绝不抛）。
 */
interface CredentialVault : CredentialSource {

    /** 账户索引（顺序稳定：新登录在最前，切换激活不重排）；索引损坏时返回空列表 */
    fun accounts(): List<StoredAccount>

    /** 当前激活账户 uid（无/非法 → null） */
    fun activeUid(): String?

    /** 按 uid 取该账户的 Cookie 头（非法 uid / 无该槽 → null） */
    fun cookieHeaderFor(uid: String): String?

    /** 账户级落盘：密文写该账户槽位 + 索引去重后提到最前 + 置为激活 */
    fun save(cookieFragments: String, account: StoredAccount)

    /** 旧版单槽写（兼容 androidTest 凭据注入）：有激活账户时只更新该账户密文 */
    fun save(cookieFragments: String)

    /** 仅把 [uid] 置为激活（**原位更新**：只改该条 lastActiveEpochMs，索引顺序不动） */
    fun setActiveUid(uid: String)

    /** 头像回填：只改索引里 [uid] 的 avatar；无需写盘返回 false */
    fun updateAccountAvatar(uid: String, avatar: String?): Boolean

    /** 升级收养：把旧版单槽密文收养为正式账户；返回是否发生收养 */
    fun adoptActiveCookie(uid: String, server: ServerId, nickname: String? = null): Boolean

    /** 退出 [uid]：清密文/删别名/移出索引；返回剩余账户（索引序不变） */
    fun removeAccount(uid: String): List<StoredAccount>

    /** 清旧版单槽（密文 + 别名） */
    fun clearLegacy()
}

/**
 * 账户索引的**纯函数内核**（无平台依赖，JVM 单测可直接调）。
 * 从旧 CredentialStore 的 internal companion 逐字搬出，行为与注释一律不变。
 */
object CredentialIndex {

    private val INDEX_JSON = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    /** ⑨ 槽位密文 prefs 键（uid 白名单见 [isSafeUid]，防 prefs 键注入） */
    fun cipherPrefsKey(uid: String): String = "ciphertext_$uid"

    /** ⑨ 槽位 Keystore 别名（per-account 密钥，退出=删该别名） */
    fun keyAlias(uid: String): String = "gigi_credentials_key_$uid"

    fun encodeAccountIndex(accounts: List<StoredAccount>): String =
        INDEX_JSON.encodeToString(ListSerializer(StoredAccount.serializer()), accounts)

    /**
     * uid 白名单：仅字母/数字/下划线/连字符。Keystore 别名与 prefs 键均含 uid，
     * 不校验会把非法字符（空格、控制符、'../' 等）注入存储键。
     */
    fun isSafeUid(uid: String): Boolean =
        uid.isNotEmpty() && uid.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }

    /** 索引反序列化（纯函数）：空/损坏 → 空列表，绝不抛出 */
    fun parseAccountIndex(raw: String?): List<StoredAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val seen = HashSet<String>()
            INDEX_JSON.decodeFromString<List<StoredAccount>>(raw)
                .filter { isSafeUid(it.uid) && seen.add(it.uid) }
        } catch (e: SerializationException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }

    /**
     * 激活账户的**原位**更新判据（setActiveUid 的纯函数内核，JVM 单测锁死）。
     * 返回 null = 不落盘：uid 非法或未命中索引。
     * 命中 ⇒ 只把该条的 lastActiveEpochMs 换成 [nowMs]，**其余条目与整个顺序原样保留**
     * （V39-D：切换账户不重排列表；「最近使用」只体现在这一列时间戳上）。
     */
    fun activateInPlace(
        accounts: List<StoredAccount>,
        uid: String,
        nowMs: Long,
    ): List<StoredAccount>? {
        if (!isSafeUid(uid)) return null
        if (accounts.none { it.uid == uid }) return null
        return accounts.map { if (it.uid == uid) it.copy(lastActiveEpochMs = nowMs) else it }
    }

    /**
     * 替换索引中 [uid] 账户的头像（updateAccountAvatar 的判据，纯函数）。
     * 返回 null = 无需落盘：uid 未命中、[avatar] 空白、或同值（幂等 ——
     * 头像补齐后每次进「我的」页都重写索引/刷 UI 是纯惊动，必须跳过）。
     */
    fun replaceAvatar(
        accounts: List<StoredAccount>,
        uid: String,
        avatar: String?,
    ): List<StoredAccount>? {
        if (avatar.isNullOrBlank()) return null
        val hit = accounts.firstOrNull { it.uid == uid } ?: return null
        if (hit.avatar == avatar) return null
        return accounts.map { if (it.uid == uid) it.copy(avatar = avatar) else it }
    }
}
