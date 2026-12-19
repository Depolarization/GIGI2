// 玩家信息页的合并模型（GIGI2 #2，2026-12-18）。
//
// 为什么要有这一层：页面同时打两个接口（A: other_home_page / B: gcg/basicInfo），
// 两者的隐私属性**不互通**——A 可被 is_shield 屏蔽、B 可被 10102 整源拒绝，
// 且 B 还有 is_hide_covers / is_hide_replays 两个子块开关。若在 UI 里用
// 「成功/失败」二元判断，必然把「被玩家隐藏」误画成「没有这项数据」。
//
// 因此这里把两源归约成：
//   Block       一个分区/子块的四态（数据 / 加载 / 被隐藏 / 确实没有 / 失败）
//   SourceState 一个数据源的加载状态（B 独有 Private / NotFound）
//   PlayerProfile 去重后的身份 + 七个分区 + 页面级 Overall
// 全部是纯函数与不可变数据，不依赖 Compose ⇒ 可用 JVM 单测锁住 §5 的可见性矩阵。

package com.gigi.tcg.domain

import com.gigi.tcg.data.model.EntryExperience
import com.gigi.tcg.data.model.GcgBasicInfoData
import com.gigi.tcg.data.model.GcgCover
import com.gigi.tcg.data.model.GcgHonorCharacter
import com.gigi.tcg.data.model.GcgMatch
import com.gigi.tcg.data.model.OtherHomePageData
import com.gigi.tcg.data.model.RoleInfo

/**
 * 分区四态。
 *
 * 🔴 [Hidden] 与 [Absent] 必须分开：前者是「有这项，但玩家设了隐私」，要出锁定/提示；
 * 后者是「源正常但确实没有」，出该分区的空文案。合成一个就再也分不出来了。
 */
sealed interface Block<out T> {
    data object Loading : Block<Nothing>
    data class Data<T>(val value: T) : Block<T>

    /** 玩家隐私：可见但被隐藏 */
    data object Hidden : Block<Nothing>

    /** 源正常但没有这项数据（含空数组） */
    data object Absent : Block<Nothing>

    /**
     * 该源没给出这块数据（网络/限流/其它业务码失败），且**不向用户解释**：
     * 2026-12-18 用户口径——玩家信息页不展示任何网络错误，失败在后台静默；
     * UI 遇到 Unavailable 直接不画这个分区，而不是画「无数据」或错误条。
     * 没有任何例外（原「1034/5003 风控验证码提示条」已删除：5003 是 record 域缺 DS/设备头被网关拒答，
     * 补齐签名后即正常；限流等其它失败同样只是信息不可达，一律静默）。
     */
    data object Unavailable : Block<Nothing>
}

/**
 * 单个数据源的加载状态。
 *
 * [Private] 只可能来自 B（A 的屏蔽从 `Ready.pageInfo.is_shield` 派生，否则会丢掉屏蔽态仍然下发的昵称与头像）。
 * [NotFound] 两个源都可能：B 的 1008 与 A（other_home_page）的 1008 都是「角色不存在」，
 * 只认其中一边会把「两边都说没有」误判成 Error（真机 999999999 实测）。
 */
sealed interface SourceState<out T> {
    data object Loading : SourceState<Nothing>
    data class Ready<T>(val data: T) : SourceState<T>

    /** B：retcode 10102，玩家未公开七圣召唤资料 */
    data object Private : SourceState<Nothing>

    /** A/B：retcode 1008，角色不存在 */
    data object NotFound : SourceState<Nothing>

    data class Failed(
        val message: String,
        val canRetry: Boolean,
        val retcode: Int? = null,
    ) : SourceState<Nothing>

    /** Ready 的 data；其余状态为 null（含 Failed ⇒ 不能把失败当「没数据」） */
    val dataOrNull: T?
        get() = (this as? Ready)?.data
}

/** 页面级总体状态（判定顺序不可换，见 [buildPlayerProfile]） */
enum class ProfileOverall {
    Loading,
    Full,
    Partial,
    AllHidden,
    Empty,
    NotFound,
}

/** 概览 · 积分（A 源） */
data class PlayerScores(
    val ladder: Int,
    val peak: Int,
)

/** 概览 · 收集（B 源）。[total] 为 null 时只显示分子、不画进度条 */
data class PlayerCollection(
    val level: Int?,
    val avatarGained: Int?,
    val avatarTotal: Int?,
    val actionGained: Int?,
    val actionTotal: Int?,
) {
    val hasAny: Boolean
        get() = level != null || avatarGained != null || avatarTotal != null ||
            actionGained != null || actionTotal != null
}

/**
 * 圣冠之试（B 源）。
 *
 * 🔴 刻意**不带** `challenge_basic.nickname` / `uid`：它们与身份头重复，
 * 建模进来迟早会被某个 UI 顺手再画一遍。去重靠结构，不靠自觉。
 */
data class PlayerChallenge(
    val scheduleName: String?,
    val winCnt: Int?,
    val medalUrl: String?,
    val hasData: Boolean,
    val honors: List<GcgHonorCharacter>,
)

/**
 * 玩家信息页的完整视图数据（由 [buildPlayerProfile] 从两个源派生）。
 *
 * 身份字段只保留一份：[nickname] 取 A 优先、B 兜底（challenge_basic 的副本不参与）；
 * [avatarUrl] 只存接口来源，入口列表头像的兜底在 UI 层做（与旧弹窗同一契约，不进缓存）。
 */
data class PlayerProfile(
    val uid: String,
    val nickname: String?,
    val avatarUrl: String?,
    val ladderScore: Int?,
    val isSelf: Boolean,
    val scores: Block<PlayerScores>,
    val collection: Block<PlayerCollection>,
    val roles: Block<List<RoleInfo>>,
    val covers: Block<List<GcgCover>>,
    val challenge: Block<PlayerChallenge>,
    val replays: Block<List<GcgMatch>>,
    val entries: Block<List<EntryExperience>>,
    val overall: ProfileOverall,
) {
    /** 七个分区，顺序与页面一致（测试与 Overall 判定共用一处口径） */
    val allBlocks: List<Block<*>>
        get() = listOf(scores, collection, roles, covers, challenge, replays, entries)
}

/**
 * 两源 → 页面模型。纯函数：同一输入必得同一输出，单测直接喂构造好的 [SourceState]。
 *
 * @param viewerUid 当前登录账号（Cookie 归属），用于判「本人」；null = 未登录
 */
fun buildPlayerProfile(
    uid: String,
    viewerUid: String?,
    home: SourceState<OtherHomePageData>,
    gcg: SourceState<GcgBasicInfoData>,
): PlayerProfile {
    val pageInfo = home.dataOrNull?.pageInfo
    val basic = gcg.dataOrNull

    val scores = home.toBlock { data ->
        val info = data.pageInfo ?: return@toBlock Block.Absent
        if (info.isShield == true) return@toBlock Block.Hidden
        val ladder = info.ladderScore
        val peak = info.peakScore
        // 两个分都缺 ⇒ 视为「没有积分数据」，不硬编码成 0/0（0 分是真实存在的分数）
        if (ladder == null && peak == null) Block.Absent
        else Block.Data(PlayerScores(ladder = ladder ?: 0, peak = peak ?: 0))
    }

    // A 源被屏蔽（is_shield=true）：整份主页资料不可见。严格口径下，概览卡的 B 侧收集 KPI
    // 一并不展示（与 B 源 10102 把 collection 判 Hidden 同一闸门），不在受限页透出任何可查看指标；
    // 加载 / 不可达 / 确实无数据的原有四态保持不变，只把「可展示的数据」降级为隐私隐藏。
    val homeShielded = pageInfo?.isShield == true
    val collection = gcg.toBlock { data ->
        val value = PlayerCollection(
            level = data.level,
            avatarGained = data.avatarCardNumGained,
            avatarTotal = data.avatarCardNumTotal,
            actionGained = data.actionCardNumGained,
            actionTotal = data.actionCardNumTotal,
        )
        if (value.hasAny) Block.Data(value) else Block.Absent
    }.let { block -> if (homeShielded && block is Block.Data) Block.Hidden else block }

    val roles = home.toBlock { data ->
        val info = data.pageInfo ?: return@toBlock Block.Absent
        if (info.isShield == true) return@toBlock Block.Hidden
        val list = info.roles.orEmpty()
        if (list.isEmpty()) Block.Absent else Block.Data(list)
    }

    val covers = gcg.toBlock { data ->
        // 子块级隐藏：B 整体 Ready，只有这一项被玩家关掉
        if (data.isHideCovers == true) Block.Hidden
        else {
            val list = data.covers.orEmpty()
            if (list.isEmpty()) Block.Absent else Block.Data(list)
        }
    }

    val challenge = gcg.toBlock { data ->
        val basic = data.challengeBasic ?: return@toBlock Block.Absent
        Block.Data(
            PlayerChallenge(
                scheduleName = basic.schedule?.name,
                winCnt = basic.winCnt,
                medalUrl = basic.medal,
                hasData = basic.hasData == true,
                honors = data.hornorCharacter.orEmpty(),
            ),
        )
    }

    val replays = gcg.toBlock { data ->
        if (data.isHideReplays == true) Block.Hidden
        else {
            val list = data.replays.orEmpty()
            if (list.isEmpty()) Block.Absent else Block.Data(list)
        }
    }

    val entries = home.toBlock { data ->
        val info = data.pageInfo ?: return@toBlock Block.Absent
        if (info.isShield == true) return@toBlock Block.Hidden
        val list = info.entryExperience.orEmpty()
        if (list.isEmpty()) Block.Absent else Block.Data(list)
    }

    val nickname = pageInfo?.nickname?.takeIf { it.isNotBlank() }
        ?: basic?.nickname?.takeIf { it.isNotBlank() }
    // 屏蔽态不下发 tier：旧弹窗的屏蔽分支也不画段位
    val ladderScore = pageInfo?.takeIf { it.isShield != true }?.ladderScore

    val profile = PlayerProfile(
        uid = uid,
        nickname = nickname,
        avatarUrl = pageInfo?.avatarUrl?.takeIf { it.isNotBlank() },
        ladderScore = ladderScore,
        isSelf = viewerUid != null && viewerUid == uid,
        scores = scores,
        collection = collection,
        roles = roles,
        covers = covers,
        challenge = challenge,
        replays = replays,
        entries = entries,
        overall = ProfileOverall.Loading, // 占位，下面按规则重算
    )
    val overall = resolveOverall(home, gcg, profile.allBlocks)
    return profile.copy(overall = overall)
}

/**
 * 页面级总体判定。顺序不可换：
 * 1) A 明确无 pageInfo + B 1008 ⇒ NotFound（A 正常但仍无此人）；
 * 2) 已有 Data ⇒ 无 Loading/Hidden/Unavailable 才是 Full，否则 Partial（先到先渲染）；
 * 3) 无 Data 且有 Loading ⇒ Loading（另一源可能带数据来）；
 * 4) B 1008 且 A 不是 Ready ⇒ NotFound：1008 原文是「用户信息不匹配」，比 A 的 -100/-1/不可解析都硬；
 *    但 A 若已拿到数据（含屏蔽态昵称），说明角色存在 ⇒ 交给 2/5 判 Partial/AllHidden；
 * 5) A 1008 ⇒ NotFound；
 * 6) 有 Hidden ⇒ AllHidden；
 * 7) 否则 Empty（两源都没有可展示项；失败也走这里，页面不解释原因）。
 */
private fun resolveOverall(
    home: SourceState<OtherHomePageData>,
    gcg: SourceState<GcgBasicInfoData>,
    blocks: List<Block<*>>,
): ProfileOverall {
    val anyData = blocks.any { it is Block.Data }
    val anyLoading = blocks.any { it is Block.Loading }
    val anyHidden = blocks.any { it is Block.Hidden }
    val anyUnavailable = blocks.any { it is Block.Unavailable }

    return when {
        home is SourceState.Ready && home.dataOrNull?.pageInfo == null &&
            gcg is SourceState.NotFound -> ProfileOverall.NotFound
        anyData -> if (anyLoading || anyHidden || anyUnavailable) {
            ProfileOverall.Partial
        } else if (home is SourceState.Ready && home.dataOrNull?.pageInfo == null) {
            // A 没有主页资料（≠ 屏蔽）：B 再完整也只是「部分」——页面少了一整块来源，
            // 这与 §5.3「A pageInfo null + B 正常 ⇒ 部分」一致，不能报 Full。
            ProfileOverall.Partial
        } else {
            ProfileOverall.Full
        }
        anyLoading -> ProfileOverall.Loading
        gcg is SourceState.NotFound && home !is SourceState.Ready -> ProfileOverall.NotFound
        home is SourceState.NotFound -> ProfileOverall.NotFound
        anyHidden -> ProfileOverall.AllHidden
        else -> ProfileOverall.Empty
    }
}

/**
 * 源状态 → 分区四态。A/B 共用：
 * - [SourceState.Private] 只可能来自 B（10102）⇒ Hidden；
 * - [SourceState.NotFound]（A/B 的 1008）⇒ Absent（该源没有这个人，不代表另一源也没有）；
 * - [SourceState.Failed]（网络/限流/其它业务码）⇒ Unavailable：该源分区不渲染、不提示（信息不可达）；
 * - 其余由 [derive] 按各自语义细化。
 */
private fun <T, R> SourceState<T>.toBlock(derive: (T) -> Block<R>): Block<R> = when (this) {
    is SourceState.Loading -> Block.Loading
    is SourceState.Private -> Block.Hidden
    is SourceState.NotFound -> Block.Absent
    is SourceState.Failed -> Block.Unavailable
    is SourceState.Ready -> derive(data)
}

// 2026-12-19 晚用户裁定：最近对局服务端脏数据（重复条目 / opposite==self 掩码）**如实展示，无需清洗**。
// 上一轮的 normalizeGcgMatches（去重 + 掩码置空）已整体撤销；replays 原样映射、渲染层按原样读取。