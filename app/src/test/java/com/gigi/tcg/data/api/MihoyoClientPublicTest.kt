// V57 派单 A：MihoyoClient 公开数据通道（getPublic / postPublic）的行为锁。
// 无 MockWebServer：OkHttp 拦截器回 canned 响应，退避重试用 runTest 虚拟时钟（口径同 MihoyoClientRetryTest）。
// ⚠️ MihoyoClient 把 Cookie 拦截器**追加在入参 client 的拦截器之后** ⇒ 短路型脚本（直接回响应）
// 根本走不到 Cookie 拦截器，「凭据没被问到」在它底下是废话断言。故分两种脚本：
//  - 短路型（passThrough = false）：只读请求本身（method / Content-Type / body）；
//  - 放行型（passThrough = true）：先 chain.proceed 把请求交给下游，Cookie 拦截器真实执行；配套 DNS 桩
//    让下游在连接前抛 IOException，脚本截住后回 canned 响应 ⇒ 请求完整走过 Cookie 拦截器而测试不触网。

package com.gigi.tcg.data.api

import com.gigi.tcg.data.model.CardsquareActionsData
import com.gigi.tcg.data.model.CardsquareCommonConfData
import com.gigi.tcg.data.model.CardsquareEncodeData
import com.gigi.tcg.data.model.CardsquareRolesData
import com.gigi.tcg.data.repo.MihoyoCardsquareTransport
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private val publicTestJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = false
}

private const val CONF_URL = "https://example.invalid/event/cardsquare/common_conf"
private const val ROLES_URL = "https://example.invalid/event/cardsquare/roles"
private const val ENCODE_URL = "https://example.invalid/event/cardsquare/encode_card_code"

private const val CONF_OK = """{"retcode":0,"message":"OK","data":{"role_element":[{"id":301,"name":"冰元素"}]}}"""
private const val ROLES_OK =
    """{"retcode":0,"message":"OK","data":{"roles":[{"basic":{"item_id":1101,"name":"甘雨"},"element":301,"hp":12,"skill_cost":3}]}}"""
private const val ENCODE_OK = """{"retcode":0,"message":"OK","data":{"code":"SHARECODE"}}"""

private val encodeBody = JsonObject(
    linkedMapOf<String, JsonElement>(
        "action_cards" to JsonArray(listOf(JsonPrimitive(311102), JsonPrimitive(311101), JsonPrimitive(311101))),
        "role_cards" to JsonArray(listOf(JsonPrimitive(1103), JsonPrimitive(1101))),
    ),
)

private fun Request.readBodyText(): String? = body?.let { requestBody ->
    Buffer().also { requestBody.writeTo(it) }.readUtf8()
}

/**
 * 脚本拦截器。calls = 真实 HTTP 请求数（退避重试会把同一份脚本再走一遍，按下标取响应）。
 * passThrough = true 时先把请求放行到下游（Cookie 拦截器在其后），下游在 DNS 桩处失败后回 canned 响应。
 */
private class PublicScript(
    private val bodies: List<String>,
    private val ioFailures: Int = 0,
    private val passThrough: Boolean = false,
) : Interceptor {
    var calls = 0
        private set

    val seen = mutableListOf<Request>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val index = calls
        calls += 1
        val request = chain.request()
        seen += request
        if (index < ioFailures) throw IOException("connection reset")
        if (passThrough) {
            val downstream = try {
                chain.proceed(request)
            } catch (_: IOException) {
                null // DNS 桩：下游必然在连接前失败
            }
            if (downstream != null) return downstream
        }
        val body = bodies[minOf(index, bodies.lastIndex)]
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()
    }
}

/** 记录「网络层向凭据区要了谁的 cookie」；公开通道下 requestedUids 必须保持为空 */
private class PublicRecordingCredentials : CredentialSource {
    /** Cookie 拦截器跑在 OkHttp 的调度线程上，测试线程事后读取 ⇒ 用并发列表 */
    val requestedUids = CopyOnWriteArrayList<String?>()

    override fun cookieHeader(): String? {
        requestedUids += null
        return "active-cookie"
    }

    override fun cookieHeader(uid: String?): String? {
        if (uid.isNullOrEmpty()) return cookieHeader()
        requestedUids += uid
        return "cookie-of-$uid"
    }
}

/** 短路型：只装一份脚本，请求不会走到 Cookie 拦截器（看请求本身用） */
private fun publicClientWith(vararg bodies: String, ioFailures: Int = 0): Pair<MihoyoClient, PublicScript> {
    val script = PublicScript(bodies.toList(), ioFailures)
    return MihoyoClient(
        OkHttpClient.Builder().addInterceptor(script).build(),
        publicTestJson,
        PublicRecordingCredentials(),
    ) to script
}

/** 放行型：DNS 桩让下游在连接前抛 IOException ⇒ 请求走过 Cookie 拦截器后失败，测试不触网 */
private fun passingClient(script: PublicScript, credentials: CredentialSource): MihoyoClient =
    MihoyoClient(
        OkHttpClient.Builder()
            .addInterceptor(script)
            // OkHttp 4.12 的 Dns 是普通 Kotlin interface（非 fun interface），lambda 做 SAM 转换会被编译器拒绝 ⇒ 用匿名对象
            .dns(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        throw UnknownHostException("单测不触网：$hostname")
                },
            )
            // 关掉连接层自愈：保证每一发请求下游只尝试一条路由（Cookie 拦截器每发只跑一遍）
            .retryOnConnectionFailure(false)
            .build(),
        publicTestJson,
        credentials,
    )

/** 假链：截停在 proceed 之前（不触网），只回看拦截器改写后的请求 */
private class PublicFakeChain(private val request: Request) : Interceptor.Chain {
    var sent: Request? = null

    override fun request(): Request = request

    override fun proceed(request: Request): Response {
        sent = request
        throw IOException("PublicFakeChain stop")
    }

    override fun connection(): Connection? = null

    override fun call(): Call = throw UnsupportedOperationException()

    override fun connectTimeoutMillis(): Int = 0

    override fun readTimeoutMillis(): Int = 0

    override fun writeTimeoutMillis(): Int = 0

    override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

    override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

    override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
}

class MihoyoClientPublicTest {
    // ===== ① POST：方法 / Content-Type / 请求体 =====

    @Test
    fun `postPublic 发 POST 且 Content_Type 为 application json 请求体逐字等于入参`() = runTest {
        val (client, script) = publicClientWith(ENCODE_OK)

        val data: CardsquareEncodeData = client.postPublic(ENCODE_URL, encodeBody)

        assertEquals("SHARECODE", data.code)
        assertEquals(1, script.calls)
        val request = script.seen.single()
        assertEquals("POST", request.method)
        assertEquals("application/json", request.header("Content-Type"))
        assertEquals("application/json", request.body?.contentType().toString())
        assertEquals(
            """{"action_cards":[311102,311101,311101],"role_cards":[1103,1101]}""",
            request.readBodyText(),
        )
    }

    @Test
    fun `postPublic 请求体用 JsonObject_toString 序列化 显式 null 原样上网`() = runTest {
        val body = JsonObject(
            linkedMapOf<String, JsonElement>(
                "cost_id" to JsonNull,
                "tag_id" to JsonNull,
                "type_id" to JsonNull,
                "role_ids" to JsonArray(listOf(JsonPrimitive(1101), JsonPrimitive(1103))),
            ),
        )
        val (client, script) = publicClientWith("""{"retcode":0,"message":"OK","data":{"actions":[]}}""")

        client.postPublic<CardsquareActionsData>(ENCODE_URL, body)

        // 请求体由 JsonObject.toString() 产出：显式 null 与键序原样上网，与 Json 实例的 encodeDefaults / explicitNulls 无关
        assertEquals(
            """{"cost_id":null,"tag_id":null,"type_id":null,"role_ids":[1101,1103]}""",
            script.seen.single().readBodyText(),
        )
    }

    // ===== ② GET：不带 Cookie =====

    @Test
    fun `getPublic 发 GET 且不向凭据区要 Cookie`() = runTest {
        val credentials = PublicRecordingCredentials()
        val script = PublicScript(listOf(ROLES_OK), passThrough = true)
        val client = passingClient(script, credentials)

        val data: CardsquareRolesData = client.getPublic(ROLES_URL)

        assertEquals("GET", script.seen.single().method)
        assertEquals("甘雨", data.roles?.single()?.basic?.name)
        assertEquals(301, data.roles?.single()?.element)
        assertTrue("公开数据不得读凭据，实际被问到：${credentials.requestedUids}", credentials.requestedUids.isEmpty())
    }

    @Test
    fun `带 PublicDataTag 的请求经 Cookie 拦截器后既不问凭据也不带 Cookie 头`() {
        val credentials = PublicRecordingCredentials()
        val client = MihoyoClient(OkHttpClient.Builder().build(), publicTestJson, credentials)
        // 同时带账户 tag 与公开 tag（公开标记优先），并模拟上游已经写了 Cookie
        val tagged = Request.Builder()
            .url(ROLES_URL)
            .tag(CookieUidTag::class.java, CookieUidTag("157777921"))
            .tag(PublicDataTag::class.java, PublicDataTag())
            .header("Cookie", "stale_cookie_from_upstream")
            .build()
        val chain = PublicFakeChain(tagged)

        try {
            client.cookieInterceptor().intercept(chain)
            fail("PublicFakeChain 在 proceed 处截停，不应走通")
        } catch (_: IOException) {
        }

        assertTrue(credentials.requestedUids.isEmpty())
        assertNull(chain.sent?.header("Cookie"))
    }

    // ===== ③ 回归锁：既有 get() 仍走凭据 =====

    @Test
    fun `既有 get 仍向凭据区要激活账户 Cookie`() = runTest {
        val credentials = PublicRecordingCredentials()
        val script = PublicScript(listOf(ROLES_OK), passThrough = true)
        val client = passingClient(script, credentials)

        val data: CardsquareRolesData = client.get(ROLES_URL)

        assertEquals("甘雨", data.roles?.single()?.basic?.name)
        assertEquals("GET", script.seen.single().method)
        assertEquals(listOf<String?>(null), credentials.requestedUids.toList())
    }

    @Test
    fun `既有 get 带 uid 时仍按该账户要 Cookie`() = runTest {
        val credentials = PublicRecordingCredentials()
        val script = PublicScript(listOf(ROLES_OK), passThrough = true)
        val client = passingClient(script, credentials)

        client.get(ROLES_URL, CardsquareRolesData.serializer(), "", "157777921")

        assertEquals(listOf<String?>("157777921"), credentials.requestedUids.toList())
    }

    // ===== ④ 错误口径（与 get() 一致）=====

    @Test
    fun `postPublic 遇业务码抛 retcode 口径的 ApiError 且不重试`() = runTest {
        val (client, script) = publicClientWith("""{"retcode":-501111,"message":"无法识别，请重新输入","data":null}""")
        val start = currentTime
        try {
            client.postPublic<CardsquareEncodeData>(ENCODE_URL, encodeBody)
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_RETCODE, e.kind)
            assertEquals(-501111, e.retcode)
            assertEquals("无法识别，请重新输入", e.message)
        }
        assertEquals("业务码重试不可能成功", 1, script.calls)
        assertEquals(0, currentTime - start)
    }

    @Test
    fun `postPublic 的 1034 走专属文案且不发第二发`() = runTest {
        val (client, script) = publicClientWith("""{"retcode":1034,"message":"","data":null}""")
        try {
            client.postPublic<CardsquareEncodeData>(ENCODE_URL, encodeBody)
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_RETCODE, e.kind)
            assertEquals(1034, e.retcode)
            assertEquals(MihoyoClient.CAPTCHA_REQUIRED_MESSAGE, e.message)
        }
        assertEquals(1, script.calls)
    }

    @Test
    fun `postPublic 在 message 缺失时按 retcode 兜底文案`() = runTest {
        val (client, _) = publicClientWith("""{"retcode":10001,"message":"","data":null}""")
        try {
            client.postPublic<CardsquareEncodeData>(ENCODE_URL, encodeBody)
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_RETCODE, e.kind)
            assertEquals(10001, e.retcode)
            assertEquals("接口返回 retcode=10001", e.message)
        }
    }

    @Test
    fun `postPublic 在 retcode 为 0 但 data 缺失时同样抛错`() = runTest {
        val (client, script) = publicClientWith("""{"retcode":0,"message":"OK","data":null}""")
        try {
            client.postPublic<CardsquareEncodeData>(ENCODE_URL, encodeBody)
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(API_ERROR_KIND_RETCODE, e.kind)
            assertEquals(0, e.retcode)
            assertEquals("接口返回 retcode=0", e.message)
        }
        assertEquals(1, script.calls)
    }

    // ===== ⑤ 退避重试 =====

    @Test
    fun `postPublic 首发网络失败后按退避重试并成功`() = runTest {
        val (client, script) = publicClientWith(ENCODE_OK, ioFailures = 1)
        val start = currentTime
        val data: CardsquareEncodeData = client.postPublic(ENCODE_URL, encodeBody)
        val elapsed = currentTime - start

        assertEquals("SHARECODE", data.code)
        assertEquals(2, script.calls)
        // 首发失败后等 700ms 基准 + 0-300ms 抖动
        assertTrue("elapsed=$elapsed 应落在 [700,1000]", elapsed in 700..1000)
    }

    // ===== 适配器：仓库经它走的也是公开通道 =====

    @Test
    fun `MihoyoCardsquareTransport 把 get 与 post 都导向公开通道`() = runTest {
        val credentials = PublicRecordingCredentials()
        val script = PublicScript(listOf(CONF_OK, ENCODE_OK), passThrough = true)
        val transport = MihoyoCardsquareTransport(passingClient(script, credentials))

        val conf: CardsquareCommonConfData = transport.get(CONF_URL, CardsquareCommonConfData.serializer())
        val encoded: CardsquareEncodeData = transport.post(ENCODE_URL, encodeBody, CardsquareEncodeData.serializer())

        assertEquals(listOf("冰元素"), conf.roleElement?.map { it.name })
        assertEquals("SHARECODE", encoded.code)
        assertEquals(listOf("GET", "POST"), script.seen.map { it.method })
        assertEquals("application/json", script.seen[1].header("Content-Type"))
        assertTrue("适配器不得让公开请求读凭据", credentials.requestedUids.isEmpty())
    }
}
