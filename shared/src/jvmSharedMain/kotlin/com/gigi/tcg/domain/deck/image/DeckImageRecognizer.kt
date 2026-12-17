// 卡组图识别器：版式候选 → 槽位特征 → 官方特征最近邻 → 置信判定。
// 官方特征索引由 DeckImageImporter 从 cardsquare roles/actions 运行时构建。

package com.gigi.tcg.domain.deck.image

import com.gigi.tcg.data.model.CardsquareActionCard
import com.gigi.tcg.data.model.CardsquareRole
import com.gigi.tcg.domain.deck.DECK_ACTION_LIMIT
import com.gigi.tcg.domain.deck.DECK_ROLE_LIMIT
import com.gigi.tcg.domain.deck.maxCopiesOf

/** 特征索引中的一张卡（原始目录对象用于上层转 DeckCard） */
class IndexedCard(
    val id: Int,
    val name: String?,
    val maxCount: Int,
    val feature: FloatArray,
    val role: CardsquareRole? = null,
    val action: CardsquareActionCard? = null,
) {
    val isRole: Boolean get() = role != null
}

/** 官方目录特征索引（roles / actions 分开检索：角色池 149、行动牌池 493） */
class DeckFeatureIndex(
    val roles: List<IndexedCard>,
    val actions: List<IndexedCard>,
) {
    val isEmpty: Boolean get() = roles.isEmpty() && actions.isEmpty()
}

/** 单槽位识别命中 */
data class SlotMatch(
    val indexed: IndexedCard,
    val distance: Float,
    val secondDistance: Float,
    val lowConfidence: Boolean,
)

/** 识别一轮的原始结果（未做 importDeck 校验） */
data class RecognitionRun(
    val layout: DetectedLayout,
    val roles: List<SlotMatch>,
    val actions: List<SlotMatch>,
    val lowConfidenceCount: Int,
    val unresolvedCount: Int,
) {
    fun toSuccess(): DeckImageRecognitionResult.Success {
        fun SlotMatch.toRecognized(isRole: Boolean) = RecognizedCard(
            id = indexed.id,
            name = indexed.name,
            maxCount = indexed.maxCount,
            isRole = isRole,
            lowConfidence = lowConfidence,
            distance = distance,
            margin = (secondDistance - distance).coerceAtLeast(0f),
            role = indexed.role,
            action = indexed.action,
        )
        val lowNames = (roles.filter { it.lowConfidence } + actions.filter { it.lowConfidence })
            .map { it.indexed.name ?: "#${it.indexed.id}" }
            .distinct()
        return DeckImageRecognitionResult.Success(
            roles = roles.map { it.toRecognized(true) },
            actions = actions.map { it.toRecognized(false) },
            lowConfidenceNames = lowNames,
            layout = layout.kind,
        )
    }
}

// ---- 阈值（按 MVP 归一化特征实测标定：同卡 0.15~0.45，余量 0.13+；见报告 §2.4/2.5） ----
private const val LOW_CONFIDENCE_MAX_DISTANCE = 0.58f
private const val LOW_CONFIDENCE_MIN_MARGIN = 0.06f
private const val UNRESOLVED_MAX_DISTANCE = 0.98f
private const val UNRESOLVED_MIN_MARGIN = 0.015f

/** GIGI 导出图虚线占位空槽：采样后近乎纯色（通道标准差低于此值即视为空槽） */
private const val EMPTY_SLOT_MAX_STD = 14f

/**
 * 识别整张图片。会按版式候选逐一尝试并选分数最高者：
 * 宽高比接近 GIGI 750×1336 时先试固定槽位；固定版式有未识别 / 低置信槽位时再试外部版式检测。
 */
fun recognizeDeckImage(image: PixelImage, index: DeckFeatureIndex): RecognitionRun? {
    val candidates = ArrayList<DetectedLayout>(2)
    if (looksLikeGigiDeckImage(image)) candidates += gigiFixedLayout(image)
    val external = runCatching { detectExternalLayout(image) }.getOrNull()
    if (external != null) candidates += external
    if (candidates.isEmpty()) return null

    var best: RecognitionRun? = null
    var bestScore = Int.MIN_VALUE
    for (layout in candidates) {
        val run = recognizeWithLayout(image, index, layout)
        val score = run.roles.size * 100 + run.actions.size * 100 - run.lowConfidenceCount * 10 - run.unresolvedCount
        if (score > bestScore) {
            bestScore = score
            best = run
        }
        // GIGI 固定版式全高置信命中时不再跑外部检测，省一次噪声（外部样式图不满足宽高比，不会进这里）
        if (layout.kind == DeckLayoutKind.GigiFixed &&
            run.roles.size == DECK_ROLE_LIMIT &&
            run.actions.size == DECK_ACTION_LIMIT &&
            run.lowConfidenceCount == 0
        ) {
            return run
        }
    }
    return best
}

fun recognizeWithLayout(image: PixelImage, index: DeckFeatureIndex, layout: DetectedLayout): RecognitionRun {
    val roleMatches = layout.roleSlots.mapNotNull { matchSlot(image, it, index.roles) }
    val actionMatches = layout.actionSlots.mapNotNull { matchSlot(image, it, index.actions) }
    val lowCount = roleMatches.count { it.lowConfidence } + actionMatches.count { it.lowConfidence }
    val unresolved = (DECK_ROLE_LIMIT - roleMatches.size).coerceAtLeast(0) +
        (DECK_ACTION_LIMIT - actionMatches.size).coerceAtLeast(0)
    return RecognitionRun(
        layout = layout,
        roles = roleMatches,
        actions = actionMatches,
        lowConfidenceCount = lowCount,
        unresolvedCount = unresolved,
    )
}

fun matchSlot(image: PixelImage, rect: ImageRect, candidates: List<IndexedCard>): SlotMatch? {
    if (!rect.isValid || candidates.isEmpty()) return null
    val raw = resampleSlotRgb(image, rect, SLOT_INSET_RATIO)
    // GIGI 未满编导出图的虚线占位槽：平坦纯色，不参与匹配
    if (rgbStandardDeviation(raw) < EMPTY_SLOT_MAX_STD) return null
    val feature = normalizeFeature(raw)
    var bestD = Float.MAX_VALUE
    var secondD = Float.MAX_VALUE
    var best: IndexedCard? = null
    for (candidate in candidates) {
        val d = featureL1Distance(feature, candidate.feature)
        if (d < bestD) {
            secondD = bestD
            bestD = d
            best = candidate
        } else if (d < secondD) {
            secondD = d
        }
    }
    val top = best ?: return null
    val margin = (secondD - bestD).coerceAtLeast(0f)
    val unresolved = bestD > UNRESOLVED_MAX_DISTANCE || margin < UNRESOLVED_MIN_MARGIN
    if (unresolved) return null
    val low = bestD > LOW_CONFIDENCE_MAX_DISTANCE || margin < LOW_CONFIDENCE_MIN_MARGIN
    return SlotMatch(
        indexed = top,
        distance = bestD,
        secondDistance = secondD,
        lowConfidence = low,
    )
}

/** 上层构造 ImportCard 用的上限（走全工程唯一 maxCopiesOf 口径） */
fun RecognizedCard.importMaxCount(): Int = maxCopiesOf(maxCount)