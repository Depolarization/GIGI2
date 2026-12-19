// 卡组导出取图的纯策略层（Android / 桌面同口径复用）：候选 URL 顺序、并发上限、重试次数与退避。
// 不含 Android / Coil 依赖，可在 jvmSharedTest 里直接单测。
package com.gigi.tcg.ui.export

import com.gigi.tcg.domain.deck.originalImageUrl

/** 导出取图的有界并发上限（防御性加固）：33 路全并发会压连接池 / DNS。真机复现的占位根因是导出快照
 *  卡牌目录尚未解析进 deck、卡面 URL 为空（未观测到 Coil 并发/HTTP 失败）；本上限仅用于规避潜在的同 host 连接数超限。 */
const val DECK_IMAGE_FETCH_MAX_CONCURRENCY = 5

/** 单张卡图总尝试次数（防御性加固）：1 次首发 + 2 次退避重试。仅对超时 / 5xx / 429 / 连接错误重试；4xx 不重试。 */
const val DECK_IMAGE_FETCH_MAX_ATTEMPTS = 3

/** 重试退避基数（毫秒）：第 n 次失败等待 [DECK_IMAGE_FETCH_BACKOFF_BASE_MS] * 2^(n-1)，封顶 [DECK_IMAGE_FETCH_BACKOFF_MAX_MS]。 */
const val DECK_IMAGE_FETCH_BACKOFF_BASE_MS = 300L

/** 退避等待上限（毫秒），避免突发退避拖长导出。 */
const val DECK_IMAGE_FETCH_BACKOFF_MAX_MS = 2000L

/** HTTP 失败是否可重试 */
enum class DeckImageHttpRetry {
    /** 可重试：超时 / 连接错误 / 5xx / 429 限流 */
    Retryable,

    /** 不可重试：其余 4xx（URL 错、鉴权失败、对象不存在等） */
    NonRetryable,
}

/**
 * 按 HTTP 状态码判定重试分类。
 * - 429（限流）与 5xx（服务端临时错误）→ [DeckImageHttpRetry.Retryable]；
 * - 其余 4xx（400/401/403/404/…）→ [DeckImageHttpRetry.NonRetryable]；
 * - 状态码缺失 / 非标准段（网络层异常由平台侧另行判定）→ 按可重试处理。
 */
fun classifyDeckImageHttpCode(httpCode: Int?): DeckImageHttpRetry = when {
    httpCode == null -> DeckImageHttpRetry.Retryable
    httpCode == 429 -> DeckImageHttpRetry.Retryable
    httpCode in 500..599 -> DeckImageHttpRetry.Retryable
    httpCode in 400..499 -> DeckImageHttpRetry.NonRetryable
    else -> DeckImageHttpRetry.Retryable
}

/**
 * 第 [attempt]（1-based，已失败的那次）之后的退避等待：base * 2^(attempt-1)，封顶 [DECK_IMAGE_FETCH_BACKOFF_MAX_MS]。
 * 输入非法（<=0）按首次退避处理。
 */
fun deckImageBackoffMillis(attempt: Int): Long {
    val safeAttempt = attempt.coerceAtLeast(1)
    return (DECK_IMAGE_FETCH_BACKOFF_BASE_MS shl (safeAttempt - 1)).coerceAtMost(DECK_IMAGE_FETCH_BACKOFF_MAX_MS)
}

/**
 * 单张卡图的候选 URL 顺序：
 *   1. 原图直链（剥离 `x-oss-process` / `x-resource-process` 缩放参数，报告 §5.2）；
 *   2. 原始缩略串（接口下发、带缩放参数）——原图在部分节点 / 限流下失败时回退到此，而不是直接占位。
 * 空 / 空白 → 空列表；两个候选相同（原图本身无缩放参数）时去重保留首项。顺序用 LinkedHashSet 保序。
 */
fun deckImageUrlCandidates(rawUrl: String?): List<String> {
    val raw = rawUrl?.trim().orEmpty()
    if (raw.isEmpty()) return emptyList()
    val original = originalImageUrl(raw).orEmpty()
    val seen = LinkedHashSet<String>()
    if (original.isNotBlank()) seen += original
    if (raw.isNotBlank()) seen += raw
    return seen.toList()
}
