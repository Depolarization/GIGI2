// P0-C2：桌面 DPAPI 凭据存储的行为验证（真跑 DPAPI，不做 mock）。
// 临时目录 build/tmp/p0-c2，测试结束删除；不写到项目根以外。

package com.gigi.tcg.data.auth

import com.gigi.tcg.data.ServerId
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DpapiCredentialStoreTest {

    private val dir: Path = Paths.get("build", "tmp", "p0-c2")
    private val storeFile: Path = dir.resolve("credentials.json")

    @AfterTest
    fun clean() {
        if (!Files.exists(dir)) return
        Files.walk(dir).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    private fun store() = DpapiCredentialStore(storeFile)

    @Test
    fun `空状态：无账户、无激活、无凭据`() {
        val store = store()
        assertTrue(store.accounts().isEmpty())
        assertNull(store.activeUid())
        assertNull(store.cookieHeader())
        assertNull(store.cookieHeaderFor("123456"))
        assertFalse(Files.exists(storeFile), "只读不写：空仓库不应创建文件")
    }

    @Test
    fun `save 后可读且新实例重载一致（证明落盘）`() {
        val cookie = "ltuid=123; cookie_token_v2=abc"
        store().save(cookie, StoredAccount(uid = "123", nickname = "旅行者", serverId = "cn_gf01"))

        val reloaded = store()
        assertEquals(listOf("123"), reloaded.accounts().map { it.uid })
        assertEquals("旅行者", reloaded.accounts().single().nickname)
        assertEquals("123", reloaded.activeUid())
        assertEquals(cookie, reloaded.cookieHeader())
        assertEquals(cookie, reloaded.cookieHeaderFor("123"))
        assertTrue(Files.exists(storeFile))
    }

    @Test
    fun `setActiveUid 原位更新：顺序不变、时间戳前移`() {
        val store = store()
        store.save("c=1", StoredAccount("111", "A"))
        store.save("c=2", StoredAccount("222", "B"))
        store.save("c=3", StoredAccount("333", "C"))
        assertEquals(listOf("333", "222", "111"), store.accounts().map { it.uid })

        val before = store.accounts().first { it.uid == "111" }.lastActiveEpochMs
        Thread.sleep(30)
        store.setActiveUid("111")

        assertEquals(listOf("333", "222", "111"), store.accounts().map { it.uid }, "切账户不得重排索引")
        val after = store.accounts().first { it.uid == "111" }.lastActiveEpochMs
        assertTrue(after > before, "lastActiveEpochMs 必须前移：$before -> $after")
        assertEquals("111", store.activeUid())
        assertEquals("111", DpapiCredentialStore(storeFile).activeUid())
    }

    @Test
    fun `updateAccountAvatar 同值不写盘`() {
        val store = store()
        store.save("c=1", StoredAccount("111", "A", avatar = "https://cdn/a.png"))
        assertFalse(store.updateAccountAvatar("111", "https://cdn/a.png"), "同值必须返回 false")
        assertTrue(store.updateAccountAvatar("111", "https://cdn/b.png"))
        assertEquals("https://cdn/b.png", store.accounts().single().avatar)
        assertEquals("https://cdn/b.png", DpapiCredentialStore(storeFile).accounts().single().avatar)
    }

    @Test
    fun `removeAccount 清槽位与索引`() {
        val store = store()
        store.save("c=1", StoredAccount("111", "A"))
        store.save("c=2", StoredAccount("222", "B"))
        assertEquals("222", store.activeUid())

        val rest = store.removeAccount("222")
        assertEquals(listOf("111"), rest.map { it.uid })
        assertNull(store.activeUid(), "退掉激活账户后激活键必须清空")
        assertNull(store.cookieHeaderFor("222"), "槽位密文必须一并删除")

        val reloaded = DpapiCredentialStore(storeFile)
        assertEquals(listOf("111"), reloaded.accounts().map { it.uid })
        assertNull(reloaded.cookieHeaderFor("222"))
    }

    @Test
    fun `旧版单槽可写可收养`() {
        val store = store()
        store.save("legacy=1")
        assertEquals("legacy=1", store.cookieHeader(), "无正式账户时回退旧版单槽")

        assertTrue(store.adoptActiveCookie("999", ServerId.DEFAULT, "旧用户"))
        assertEquals("999", store.activeUid())
        assertEquals("legacy=1", store.cookieHeaderFor("999"))
        // 收养后再调一次不再生效（已有正式账户）
        assertFalse(store.adoptActiveCookie("888", ServerId.DEFAULT, null))
    }

    @Test
    fun `文件损坏必须 fail-fast 而不是静默登出`() {
        Files.createDirectories(dir)
        Files.write(storeFile, "{broken".toByteArray())
        assertFailsWith<IllegalStateException> { store().accounts() }
        assertFailsWith<IllegalStateException> { store().cookieHeader() }
    }

    @Test
    fun `明文不落盘`() {
        val cookie = "ltuid=123; cookie_token_v2=SECRET-TOKEN-9f8e7d"
        store().save(cookie, StoredAccount("123", "旅行者"))

        val text = String(Files.readAllBytes(storeFile), Charsets.UTF_8)
        assertFalse(text.contains("ltuid=123"), "文件里不得出现 cookie 明文")
        assertFalse(text.contains("SECRET-TOKEN-9f8e7d"), "文件里不得出现凭据明文")
        assertTrue(text.contains("\"version\""), "应当是 JSON 结构：$text")
    }
}
