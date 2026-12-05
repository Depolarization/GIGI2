// 米哈游接口客户端：合并 Web 版 client.ts（传输）+ mihoyo.ts（unwrap/退避重试）为一层，
// 内建设计文档 §2.2 三条策略：
// 1. retcode 集中判定（AUTH/RETRYABLE/CAPTCHA 集合见 ApiError.kt，页面禁止自行判定）；
// 2. Cookie 自动注入（凭据明文仅本类内部拦截器可见，业务层拿不到）；
// 3. 全局 1 秒详情节流（tag == TAG_DETAIL 的请求先过 domain.Throttle）。

package com.gigi.tcg.data.api

import com.gigi.tcg.domain.Throttle
import java.io.IOException
import java.net.InetAddress
import kotlin.coroutines.resume
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 退避重试的「该等多久」纯函数（顶层 internal：JVM 单测无协程依赖直接断言）。
 * attempt 从 1 起（第 1 次重试 = 基准 700ms，其后指数翻倍），jitterMs 为本次叠加的随机抖动。
 */
internal fun retryDelayMsFor(attempt: Int, jitterMs: Long): Long =
    MihoyoClient.RETRY_BASE_DELAY_MS * (1L shl (attempt - 1).coerceIn(0, 16)) + jitterMs

/**
 * 网络层诊断通道（V38 排障后保留，DEBUG 级）。
 * 只打 URL / uid / Cookie **长度** / DNS 结果 / 异常链 —— **绝不打 Cookie 内容**。
 * 排查「App 连不上但 adb shell curl 能通」这类 uid 级网络策略问题（如设备 Doze 的
 * REJECT_ALL）时，这几行是唯一能区分「没发请求 / DNS 错 / 连不上 / 响应异常」的证据。
 * JVM 单测里 `android.util.Log` 未 mock 会抛，故 runCatching 兜住（诊断不得影响生产逻辑）。
 */
private fun diagLog(msg: String) {
    runCatching { android.util.Log.d("GigiNetDiag", msg) }
}

/**
 * 是否值得再打一次（业务层退避重试的唯一判据）。
 * - kind=network（连接失败/超时/IO/解析失败）→ 可重试：瞬态网络抖动能自愈；
 * - kind=throttled（本地详情节流拒绝）→ 可重试：等一个窗口即可；
 * - 鉴权码 -100/-101 → 不可重试：应当走续命，不是重发；
 * - CAPTCHA（1034）→ 不可重试：账号/凭据级风控，重试无意义且会加重风控（见 ApiError.kt）；
 * - 其余沿用 [RETRYABLE_RETCODES]（限流/繁忙码）。
 */
internal fun isRetryableError(error: ApiError): Boolean =
    when {
        error.kind == API_ERROR_KIND_RETCODE &&
            (AUTH_FAILED_RETCODES.contains(error.retcode ?: 0) ||
                CAPTCHA_REQUIRED_RETCODES.contains(error.retcode ?: 0)) -> false
        error.kind == API_ERROR_KIND_NETWORK ||
            error.kind == API_ERROR_KIND_THROTTLED ||
            error.cause is IOException -> true
        error.kind == API_ERROR_KIND_RETCODE && RETRYABLE_RETCODES.contains(error.retcode ?: 0) -> true
        else -> false
    }


/**
 * 重试耗尽后的兜底文案：**保留服务端原始 message**（不再硬编码「请求过于频繁」），
 * 只追加「已重试 N 次仍失败」——上层 `apiErrorMessageRes` 仍按 kind=throttled 出限流指引，
 * 日志里则能看出真实原因（原始 message 缺失/空白时退回 retcode 描述）。
 */
internal fun throttledFallbackMessage(
    originalMessage: String?,
    retcode: Int,
    attempts: Int,
): String {
    val orig = originalMessage?.takeIf { it.isNotBlank() } ?: "接口返回 retcode=$retcode"
    return "$orig（已重试 $attempts 次仍失败）"
}

/**
 * 参数错误码：实测服务端对非法入参返回它
 * （`{"retcode":-1,"message":"param role_id error: value must be greater than 0"}`、
 * `param limit error: ...`，V36-5 取证多次复现）。
 * 它仍留在 [RETRYABLE_RETCODES] 里（偶发同码值得一试），但**不参与耗尽→throttled 的折算**，
 * 见 [THROTTLED_FALLBACK_RETCODES]。
 */
internal const val PARAM_ERROR_RETCODE: Int = -1

/**
 * 重试耗尽后**可**折算为 kind=throttled 的码集合 = [RETRYABLE_RETCODES] 扣掉 [PARAM_ERROR_RETCODE]。
 *
 * 理由：`-1` 是参数错误，重试同样无意义，但**不该被贴上「请求过于频繁」的标签** ⇒ 原样按 retcode
 * 路径上抛，让上层给出真实指引（否则「参数写错」会被误报成「限流」，用户看到的指引完全错位）。
 * 用集合差而非在判断处硬编码：往 [RETRYABLE_RETCODES] 里新增真限流码时不必再改这里。
 */
internal val THROTTLED_FALLBACK_RETCODES: Set<Int> = RETRYABLE_RETCODES - PARAM_ERROR_RETCODE


/**
 * 请求级账户归属标记（V37-I）：私有数据请求带上**目标账户 uid**，Cookie 注入拦截器据此取该账户凭据；
 * 无标记 = 旧行为（激活账户）。用 tag 传递而不扩公开签名，凭据解析仍集中在拦截器一处。
 */
internal class CookieUidTag(val uid: String)

/**
 * 公开数据请求标记（V57，卡牌广场 `event/cardsquare` 路径下的各端点）：带此 tag 的请求由 Cookie 注入拦截器放行——
 * **不读凭据、不写 Cookie**。与 [CookieUidTag] 同样走 Request.tag，不扩公开签名，凭据解析仍集中在拦截器一处。
 * 为什么公开数据不带 Cookie：
 * ① 隐私最小化——目录 / 牌池 / 分享码编解码是与账户无关的公开数据，匿名即可访问（2026-12-05 实测：
 *    不带 Cookie、不需要 DS 与任何 x-rpc-* 头），没有理由把登录凭据发给它；
 * ② 避免鉴权码 / 1034 干扰——带 Cookie 的请求会被服务端按登录态纳入风控判定（1034 人机验证、
 *    10001 未登录），公开数据走匿名通道可以避开这类与数据本身无关的失败；
 * ③ 未登录的用户也要能用组牌器。
 */
internal class PublicDataTag

class MihoyoClient(
    http: OkHttpClient,
    private val json: Json,
    private val credentials: CredentialSource,
) {
    /** 构造期装好 Cookie 注入拦截器：凭据明文不出网络层，业务调用方不可见。
     *  带 [CookieUidTag] 的请求按 tag 里的 uid 取**该账户自己**的 Cookie（多账户），其余回落激活账户。 */
    private val client: OkHttpClient = http.newBuilder()
        .addInterceptor(cookieInterceptor())
        .build()

    /** 抽成 internal（V37-I）：JVM 单测可用假 Chain 直接驱动「按 tag 里的 uid 取 cookie」这条判据。
     *  V57：带 [PublicDataTag] 的请求走公开通道——🔴 既不调用 credentials.cookieHeader，也不写 Cookie 头；
     *  诊断日志照旧打出（cookieLen 记 0），排障时一眼能认出是匿名请求。 */
    internal fun cookieInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val builder = request.newBuilder()
        val publicData = request.tag(PublicDataTag::class.java) != null
        val uid = if (publicData) null else request.tag(CookieUidTag::class.java)?.uid
        val header = if (publicData) null else credentials.cookieHeader(uid)
        diagLog("→ ${request.url.encodedPath} uid=${uid ?: "-"} cookieLen=${header?.length ?: 0}")
        if (publicData) {
            // 防御：即使上游（调用方自带的拦截器）已经写了 Cookie，也在这里剥掉——公开请求永不外发凭据
            builder.removeHeader("Cookie")
        } else if (!header.isNullOrEmpty()) {
            builder.header("Cookie", header)
        }
        chain.proceed(builder.build())
    }

    /** 详情查询全局节流：对齐 Web 版 playerDetail 的 createThrottle(1000) 单实例语义（public-inline 可见 → @PublishedApi internal） */
    @PublishedApi
    internal val detailThrottle = Throttle(THROTTLE_DELAY_MS)

    /**
     * GET 米哈游接口并返回解析后的 data。
     * retcode == 0 且 data != null → data；命中可重试错误（限流/繁忙码、network、throttled）
     * 按 [retryDelayMsFor] 指数退避 + 抖动最多重试 [MAX_RETRY_ATTEMPTS] 次（流量防抖）；
     * 鉴权码 / CAPTCHA / 其余业务码 → 立即可判错误，不再重发；
     * 重试耗尽后**限流类**（[THROTTLED_FALLBACK_RETCODES]）上抛 kind=throttled 并保留 retcode，
     * 参数错误码（[PARAM_ERROR_RETCODE]）不折算、原样按 retcode 上抛；CAPTCHA 透传 retcode
     * 供 i18n 出专属文案；网络/解析失败 → kind=network。
     */
    suspend inline fun <reified T> get(
        url: String,
        serializer: KSerializer<T> = serializer(),
        tag: String = "",
        uid: String? = null,
    ): T {
        // 节流只拦首次请求：命中限流码后的自动重试不重复计时
        if (tag == TAG_DETAIL && !detailThrottle()) {
            throw ApiError(API_ERROR_KIND_THROTTLED, "请求过于频繁，请稍后重试")
        }
        val (retcode, message, data) = requestWithBackoff(url, serializer, uid)
        if (retcode != 0 || data == null) {
            val code = retcode ?: 0
            throw ApiError(
                API_ERROR_KIND_RETCODE,
                message?.takeIf { it.isNotEmpty() }
                    ?: if (CAPTCHA_REQUIRED_RETCODES.contains(code)) {
                        CAPTCHA_REQUIRED_MESSAGE
                    } else {
                        "接口返回 retcode=$code"
                    },
                code,
            )
        }
        return data
    }

    /**
     * GET 公开数据接口（V57，卡牌广场 `common_conf` / `roles`）。
     * 🔴 永不带 Cookie（理由见 [PublicDataTag]）；信封解析与退避重试复用 [get] 那一套
     * （[requestWithBackoff]），错误口径与 [get] 完全一致（见 [publicDataOrThrow]）。
     * [get] 的签名与行为不动：公开通道是并列的新入口，不改任何既有调用方。
     */
    suspend inline fun <reified T> getPublic(
        url: String,
        serializer: KSerializer<T> = serializer(),
    ): T = getPublicData(url, serializer)

    /**
     * POST 公开数据接口（V57，卡牌广场 `actions` / `decode_card_code` / `encode_card_code`）。
     * 请求体为 JSON、永不带 Cookie；重试与错误口径同 [getPublic]。
     */
    suspend inline fun <reified T> postPublic(
        url: String,
        body: JsonObject,
        serializer: KSerializer<T> = serializer(),
    ): T = postPublicData(url, body, serializer)

    /**
     * 公开数据 GET / POST 的真身（V57，非 inline）。
     * 🔴 逻辑必须放在普通泛型函数里：传输适配器（`MihoyoCardsquareTransport`）的接口方法类型参数不是 reified，
     * 调不了上面的 inline 入口（`Cannot use 'T' as reified type parameter`）。inline 入口只做转发。
     */
    suspend fun <T> getPublicData(url: String, serializer: KSerializer<T>): T {
        val (retcode, message, data) = requestWithBackoff(url, serializer, null, null, true)
        return publicDataOrThrow(retcode, message, data)
    }

    suspend fun <T> postPublicData(url: String, body: JsonObject, serializer: KSerializer<T>): T {
        val (retcode, message, data) = requestWithBackoff(url, serializer, null, publicJsonBody(body), true)
        return publicDataOrThrow(retcode, message, data)
    }

    /**
     * 公开数据请求体（V57）。请求体由仓库按接口契约逐字段拼成 [JsonObject]（含显式 null 与字段顺序），
     * 这里直接 [JsonObject.toString]，不经过注入的 [Json] 实例：JsonElement 树本身就是最终形态
     * （`encodeDefaults / explicitNulls` 那类配置只作用于 @Serializable 类的属性，对它没有意义），
     * 走实例只会多一层无关配置（如 prettyPrint）的干扰。媒体类型为 `application/json`（不带 charset）。
     */
    internal fun publicJsonBody(body: JsonObject): RequestBody =
        body.toString().toByteArray(Charsets.UTF_8).toRequestBody(PUBLIC_JSON_MEDIA_TYPE)

    /**
     * 公开数据信封判定（V57）：口径照抄 [get] —— `retcode != 0 || data == null` 即抛
     * kind=retcode 的 [ApiError]，message 为空时按 retcode 兜底（1034 用专属文案）。
     * ⚠ 与 [get] 的唯一有意差异：`retcode == 0` 但 data 缺失时，服务端 message 是**成功文案**
     * （实测 `"OK"`），透传出去用户看到的就是「导入失败：OK」⇒ 这种情况不认 message，按 retcode 兜底
     * （`get()` 本体不动，由 MihoyoClientPublicTest 钉死本分支）。
     * 单独抽成 internal 助手而不再抄一遍到两个入口里：公开 GET / POST 共用同一段文字，
     * 日后改口径只改一处。[get] 本体保持不动。
     */
    internal fun <T> publicDataOrThrow(retcode: Int, message: String?, data: T?): T {
        if (retcode != 0 || data == null) {
            throw ApiError(
                API_ERROR_KIND_RETCODE,
                message?.takeIf { it.isNotEmpty() && retcode != 0 }
                    ?: if (CAPTCHA_REQUIRED_RETCODES.contains(retcode)) {
                        CAPTCHA_REQUIRED_MESSAGE
                    } else {
                        "接口返回 retcode=$retcode"
                    },
                retcode,
            )
        }
        return data
    }

    /**
     * 退避重试循环：首次请求 + 最多 [MAX_RETRY_ATTEMPTS] 次重试（共 [MAX_RETRY_ATTEMPTS] + 1 发）。
     * 三种「再试」的入口都归一到 [isRetryableError]：
     * ① 响应信封的可重试 retcode；② 传输/解析抛出的 kind=network；③ 本地节流 kind=throttled。
     * 不可重试错误（鉴权 / CAPTCHA / 其它业务码）当轮即出循环，由调用方按 retcode 抛错。
     * 耗尽出循环时：[THROTTLED_FALLBACK_RETCODES] 里的限流码折算 kind=throttled，其余可重试码
     * （参数错误 -1）原样返回信封，交 [get] 按 retcode + 服务端原文抛错。
     * 用 while + break 而非 repeat：`return@repeat` 只是结束本次 lambda，不会跳出循环。
     */
    @PublishedApi
    internal suspend fun <T> requestWithBackoff(
        url: String,
        serializer: KSerializer<T>,
        uid: String? = null,
        body: RequestBody? = null,
        publicData: Boolean = false,
    ): Triple<Int, String?, T?> {
        var lastPair: Triple<Int, String?, T?>? = null
        var lastTransientError: ApiError? = null
        var index = 0
        while (index <= MAX_RETRY_ATTEMPTS) {
            val outcome: Result<Triple<Int, String?, T?>> =
                try {
                    // V57：请求体与公开标记原样透传；既有调用方不传 ⇒ 仍是 GET + 带 Cookie 的旧路径
                    Result.success(requestEnvelope(url, serializer, uid, body, publicData))
                } catch (e: ApiError) {
                    Result.failure(e)
                }
            val failure = outcome.exceptionOrNull() as ApiError?
            if (failure == null) {
                lastPair = outcome.getOrNull()
                lastTransientError = null
            } else if (isRetryableError(failure)) {
                // 只保留「还能救」的错误做兜底；鉴权 / CAPTCHA / 其它业务码当轮即出循环
                lastTransientError = failure
            } else {
                lastPair = null
            }
            val retryableNow =
                if (failure != null) isRetryableError(failure) else RETRYABLE_RETCODES.contains(lastPair!!.first)
            if (!retryableNow) break
            index++
            if (index > MAX_RETRY_ATTEMPTS) break
            delay(retryDelayMsFor(index, Random.nextLong(0L, RETRY_JITTER_SPAN_MS + 1)))
        }
        val pair = lastPair
        if (pair != null) {
            val code = pair.first
            // 可重试码耗尽 → 折算 kind=throttled（限流语义），并保留 retcode 供上层判据。
            // 🔴 用 THROTTLED_FALLBACK_RETCODES 而非 RETRYABLE_RETCODES：-1（参数错误）不在其中，
            // 走下面的 return pair 由 get() 按原 retcode + 服务端原文上抛，避免「参数写错」被误报成「请求过于频繁」。
            if (THROTTLED_FALLBACK_RETCODES.contains(code)) {
                throw ApiError(
                    API_ERROR_KIND_THROTTLED,
                    throttledFallbackMessage(pair.second, code, MAX_RETRY_ATTEMPTS),
                    code,
                )
            }
            return pair
        }
        throw lastTransientError!!
    }

    @PublishedApi
    internal suspend fun <T> requestEnvelope(
        url: String,
        serializer: KSerializer<T>,
        uid: String? = null,
        body: RequestBody? = null,
        publicData: Boolean = false,
    ): Triple<Int, String?, T?> {
        // V57：响应正文局部变量改名为 raw——参数 body 现在专指请求体（RequestBody）
        val raw = execute(url, uid, body, publicData)
        val root = try {
            json.parseToJsonElement(raw)
        } catch (e: SerializationException) {
            throw ApiError(API_ERROR_KIND_NETWORK, "响应不是有效的 JSON", cause = e)
        }
        if (root !is JsonObject) {
            throw ApiError(API_ERROR_KIND_NETWORK, "响应不是有效的 JSON")
        }
        val retcode = (root["retcode"] as? JsonPrimitive)?.intOrNull ?: 0
        val message = (root["message"] as? JsonPrimitive)?.contentOrNull
        // 🔴 data 解码失败 = 收到了 JSON 但结构与契约不符：归因 kind=network 并带上原异常，
        // 不再记 null 让上层按 retcode 报「服务出错了」（误导用户与日志）。data 缺失仍走 retcode 分支。
        val data: T? = root["data"]?.let { element ->
            if (element is JsonPrimitive && element.content == "null" && element.isString.not()) {
                null
            } else {
                try {
                    json.decodeFromJsonElement(serializer, element)
                } catch (e: SerializationException) {
                    throw ApiError(API_ERROR_KIND_NETWORK, "响应数据解析失败", cause = e)
                }
            }
        }
        return Triple(retcode, message, data)
    }

    /**
     * OkHttp 异步调用挂起化（Dispatchers.IO）。
     * HTTP 非 2xx 与 IO 失败均归 network（米哈游业务失败以 retcode 表达，HTTP 通常仍为 200）。
     * V57：[body] / [publicData] 两个默认参数只服务于公开数据 POST 与免 Cookie 通道（[postPublic]）；
     * 既有调用方都不传 ⇒ 发出的请求与改动前完全相同（GET、无公开标记）。
     */
    private suspend fun execute(
        url: String,
        uid: String?,
        body: RequestBody? = null,
        publicData: Boolean = false,
    ): String =
        withContext(Dispatchers.IO) {
            val parsed = url.toHttpUrl()
            // 🔍 临时诊断：解析结果决定 OkHttp 会依次尝试哪些 IP（连不上时是首要嫌疑）
            runCatching {
                val addrs = runCatching { InetAddress.getAllByName(parsed.host) }
                    .getOrNull()
                    ?.joinToString(",") { it.hostAddress ?: "?" }
                    ?: "解析失败"
                diagLog("dns ${parsed.host} -> $addrs")
            }
            val builder = Request.Builder()
                .url(parsed)
            // V57：有请求体走 POST，否则 GET（既有调用方都不传 body ⇒ 仍是 GET，行为不变）。
            // Content-Type 显式写进请求头：请求体的媒体类型本来要等 OkHttp 发包前（BridgeInterceptor）
            // 才落到头上，提前写明后应用层拦截器 / 诊断能直接看到请求体类型（取值与 body.contentType() 相同）。
            if (body != null) {
                builder.post(body)
                body.contentType()?.let { builder.header("Content-Type", it.toString()) }
            } else {
                builder.get()
            }
            // uid 只以 tag 形态随请求走，Cookie 由拦截器按 tag 解析（明文本方法不可见）
            if (uid != null) builder.tag(CookieUidTag::class.java, CookieUidTag(uid))
            // V57：公开数据打 PublicDataTag ⇒ Cookie 拦截器据此跳过凭据读取与 Cookie 注入
            if (publicData) builder.tag(PublicDataTag::class.java, PublicDataTag())
            val response = suspendingCall(builder.build())
            response.use { resp ->
                if (!resp.isSuccessful) {
                    diagLog("✗ HTTP ${resp.code} ${url.substringBefore('?')}")
                    throw ApiError(API_ERROR_KIND_NETWORK, "网络请求失败（HTTP ${resp.code}）")
                }
                try {
                    val body = resp.body?.string() ?: throw ApiError(API_ERROR_KIND_NETWORK, "响应不是有效的 JSON")
                    diagLog("← HTTP ${resp.code} len=${body.length} ${url.substringBefore('?')}")
                    body
                } catch (e: IOException) {
                    diagLog("✗ 读 body 失败 ${url.substringBefore('?')} :: ${e.javaClass.name}: ${e.message}")
                    throw ApiError(API_ERROR_KIND_NETWORK, "响应不是有效的 JSON", cause = e)
                }
            }
        }

    private suspend fun suspendingCall(request: Request): Response =
        suspendCancellableCoroutine { continuation ->
            client.newCall(request).enqueue(
                object : Callback {
                    override fun onResponse(call: Call, response: Response) {
                        continuation.resume(response)
                    }

                    override fun onFailure(call: Call, e: IOException) {
                        val chainMsg = generateSequence<Throwable>(e) { it.cause }
                            .joinToString(" <- ") { "${it.javaClass.name}: ${it.message}" }
                        diagLog("✗ ${call.request().url} :: $chainMsg")
                        continuation.resumeWith(
                            Result.failure(ApiError(API_ERROR_KIND_NETWORK, "网络请求失败", cause = e))
                        )
                    }
                }
            )
        }

    companion object {
        /** 触发详情节流的 tag：卡牌卡面详情（cardDetailUrl） */
        const val TAG_DETAIL: String = "detail"

        /**
         * @deprecated 一次性重试时代的固定间隔。退避重试请用 [RETRY_BASE_DELAY_MS] +
         * [retryDelayMsFor]；保留常量（勿删）——外部仍有引用，如 GigiRepository 构造参数默认值。
         */
        @Deprecated("改用 RETRY_BASE_DELAY_MS + retryDelayMsFor(attempt, jitter)：一次性重试已升级为指数退避")
        const val RETRY_DELAY_MS: Long = 700L

        /** 重试间隔之上的随机抖动上界（0..300ms）：避免多个并发请求同刻重发再次互撞 */
        const val RETRY_JITTER_SPAN_MS: Long = 300L

        // 退避重试总预算（流量防抖，非无限重试）：最坏总等待 ≈ (700+300) + (1400+300) + (2800+300) ≈ 5.8s；
        // 次数封顶 [MAX_RETRY_ATTEMPTS]，耗尽即上抛错误，由上层显示失败占位图、交用户手动刷新。
        /** 指数退避基准：第 1 次重试等 700ms，其后按 [RETRY_BACKOFF_FACTOR] 逐次翻倍 */
        const val RETRY_BASE_DELAY_MS: Long = 700L

        /** 退避倍率：第 n 次重试的基准等待 = 基准 × factor^(n-1) */
        const val RETRY_BACKOFF_FACTOR: Long = 2L

        /** 最多重试次数（不含首次请求，共 MAX_RETRY_ATTEMPTS + 1 发） */
        const val MAX_RETRY_ATTEMPTS: Int = 3

        const val THROTTLE_DELAY_MS: Long = 1000L

        /** 1034 兜底文案（服务端 message 为空串时用，语义对齐 i18n error_captcha_required） */
        const val CAPTCHA_REQUIRED_MESSAGE: String = "米游社要求完成人机验证，请在米游社 App 中验证后重试"

        /** 公开数据 POST 的请求体媒体类型（V57）：`application/json`，不带 charset 参数 */
        private val PUBLIC_JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
