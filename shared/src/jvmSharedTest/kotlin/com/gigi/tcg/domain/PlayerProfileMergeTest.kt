// 玩家信息页的合并/可见性单测（GIGI2 #2）。
// 覆盖计划 §5.3 的 A×B 矩阵与 §9.1 的 13 条派生规则——这一步是纯函数，
// 页面 UI 的每个分支都建立在这些判定上，改判定必须先改这里。

package com.gigi.tcg.domain

import com.gigi.tcg.data.model.EntryExperience
import com.gigi.tcg.data.model.GcgBasicInfoData
import com.gigi.tcg.data.model.GcgChallengeBasic
import com.gigi.tcg.data.model.GcgCover
import com.gigi.tcg.data.model.GcgMatch
import com.gigi.tcg.data.model.GcgSchedule
import com.gigi.tcg.data.model.OtherHomePageData
import com.gigi.tcg.data.model.PageInfo
import com.gigi.tcg.data.model.RoleInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerProfileMergeTest {

    // ---- 构造器：默认值 = 一个「两源都正常」的玩家，按用例覆盖单点 ----

    private fun home(
        pageInfo: PageInfo? = PageInfo(
            nickname = "木木夕",
            avatarUrl = "https://x/avatar.png",
            ladderScore = 5000,
            peakScore = 4800,
            isShield = false,
            roles = listOf(RoleInfo(name = "刻晴", proficiency = 10)),
            entryExperience = listOf(
                EntryExperience(competitionName = "星辰联赛", competitionResult = "胜", score = 120),
            ),
        ),
    ): SourceState<OtherHomePageData> = SourceState.Ready(OtherHomePageData(pageInfo = pageInfo))

    private fun gcg(
        nickname: String? = "木木夕",
        level: Int? = 10,
        challenge: GcgChallengeBasic? = GcgChallengeBasic(
            schedule = GcgSchedule(id = 92, name = "26年12月下"),
            winCnt = 0,
            hasData = false,
        ),
        covers: List<GcgCover>? = listOf(GcgCover(id = 1103, image = "https://x/cover.png")),
        replays: List<GcgMatch>? = listOf(GcgMatch(gameId = "10", isWin = true, matchType = "胜冠之试")),
        hideCovers: Boolean? = false,
        hideReplays: Boolean? = false,
    ): SourceState<GcgBasicInfoData> = SourceState.Ready(
        GcgBasicInfoData(
            nickname = nickname,
            level = level,
            avatarCardNumGained = 149,
            avatarCardNumTotal = 149,
            actionCardNumGained = 953,
            actionCardNumTotal = 960,
            covers = covers,
            replays = replays,
            challengeBasic = challenge,
            isHideCovers = hideCovers,
            isHideReplays = hideReplays,
        ),
    )

    private fun build(
        home: SourceState<OtherHomePageData> = home(),
        gcg: SourceState<GcgBasicInfoData> = gcg(),
    ) = buildPlayerProfile(uid = TARGET, viewerUid = VIEWER, home = home, gcg = gcg)

    // ---- §9.1-1 全部可见 ----

    @Test
    fun `both sources healthy is FULL and every block carries data`() {
        val p = build()
        assertEquals(ProfileOverall.Full, p.overall)
        assertIs<Block.Data<*>>(p.scores)
        assertIs<Block.Data<*>>(p.collection)
        assertIs<Block.Data<*>>(p.roles)
        assertIs<Block.Data<*>>(p.covers)
        assertIs<Block.Data<*>>(p.challenge)
        assertIs<Block.Data<*>>(p.replays)
        assertIs<Block.Data<*>>(p.entries)
        assertFalse(p.isSelf)
    }

    // ---- §9.1-2 A 屏蔽 + B 正常（2026-12-19 严格口径：概览 KPI 一并不展示） ----

    @Test
    fun `shielded home hides A blocks and suppresses B overview KPIs`() {
        val p = build(home = home(pageInfo = PageInfo(nickname = "木木夕", avatarUrl = null, isShield = true)))
        assertEquals(ProfileOverall.Partial, p.overall)
        assertIs<Block.Hidden>(p.scores)
        assertIs<Block.Hidden>(p.roles)
        assertIs<Block.Hidden>(p.entries)
        // A 屏蔽：概览卡的 B 侧收集 KPI（角色/行动收集、牌手等级）同样归隐私隐藏，不在受限页透出
        assertIs<Block.Hidden>(p.collection)
        // 本次只收紧隐私闸门：B 的展示牌面 / 对局子块派生逻辑保持不动
        assertIs<Block.Data<*>>(p.covers)
        assertIs<Block.Data<*>>(p.replays)
        assertEquals("木木夕", p.nickname)
        assertNull(p.ladderScore, "屏蔽态不画段位")
    }

    // ---- §9.1-3 A 正常 + B 10102 ----

    @Test
    fun `private gcg hides only B blocks`() {
        val p = build(gcg = SourceState.Private)
        assertEquals(ProfileOverall.Partial, p.overall)
        assertIs<Block.Hidden>(p.collection)
        assertIs<Block.Hidden>(p.covers)
        assertIs<Block.Hidden>(p.challenge)
        assertIs<Block.Hidden>(p.replays)
        assertIs<Block.Data<*>>(p.scores)
    }

    // ---- §9.1-4 A 无 pageInfo + B 正常 ----

    @Test
    fun `empty home falls back to gcg identity and marks A blocks absent`() {
        val p = build(home = home(pageInfo = null), gcg = gcg(nickname = "木木夕"))
        assertEquals(ProfileOverall.Partial, p.overall)
        assertEquals("木木夕", p.nickname)
        assertNull(p.avatarUrl)
        assertIs<Block.Absent>(p.scores)
        assertIs<Block.Absent>(p.roles)
        assertIs<Block.Absent>(p.entries)
    }

    // ---- §9.1-5 A 无 pageInfo + B 1008 ----

    @Test
    fun `empty home plus missing role is NOT_FOUND`() {
        val p = build(home = home(pageInfo = null), gcg = SourceState.NotFound)
        assertEquals(ProfileOverall.NotFound, p.overall)
    }

    // 2026-12-18 真机回归（999999999）：A 也回 1008 时必须与 B 的 1008 合并成「未查询到玩家」，
    // 旧判定只看两源 Failed ⇒ 页面出「网络出小差了」并把 1008 当成网络故障。
    @Test
    fun `home not found plus gcg not found is NOT_FOUND`() {
        val p = build(home = SourceState.NotFound, gcg = SourceState.NotFound)
        assertEquals(ProfileOverall.NotFound, p.overall)
    }

    /** A 已 1008 但 B 还在路上：先维持加载态，不能闪一下「未查询到玩家」再被 B 的数据打脸 */
    @Test
    fun `home not found waits for gcg instead of flashing not found`() {
        val p = build(home = SourceState.NotFound, gcg = SourceState.Loading)
        assertEquals(ProfileOverall.Loading, p.overall)
    }

    /**
 * A 带真实 retcode（如 -100 未登录/参数错误）失败、B 明确 1008 时，仍以 B 为准判 NotFound：
 * 1008 的原文是「用户信息不匹配」，A 的失败无法推翻它（失败本身不再进 Overall，只在区块层静默）。
 */
@Test
fun `home failed with auth retcode plus gcg not found is NOT_FOUND`() {
    val p = build(
        home = SourceState.Failed(message = "请先登录", canRetry = false, retcode = 10001),
        gcg = SourceState.NotFound,
    )
    assertEquals(ProfileOverall.NotFound, p.overall)
}

    // ---- §9.1-6 A 屏蔽 + B 10102 ----

    @Test
    fun `shielded home plus private gcg is ALL_HIDDEN not not-found`() {
        val p = build(
            home = home(pageInfo = PageInfo(nickname = "木木夕", isShield = true)),
            gcg = SourceState.Private,
        )
        assertEquals(ProfileOverall.AllHidden, p.overall)
        assertEquals("木木夕", p.nickname, "屏蔽态仍下发的昵称必须保留")
        // 全受限 ⇒ 七个分区无一暴露可查看指标
        p.allBlocks.forEach { assertIs<Block.Hidden>(it) }
    }

    // ---- §9.1-7 两源都失败：静默 ----

    /**
     * 2026-12-18 口径反转：页面不展示任何网络错误。两源都失败 ⇒ 没有任何可渲染分区，
     * 每个 Block 都是 Unavailable（UI 据此什么都不画，而非画错误卡/「暂无数据」）。
     */
    @Test
    fun `both sources failed is EMPTY with unavailable blocks`() {
        val p = build(
            home = SourceState.Failed(message = "网络错误", canRetry = true),
            gcg = SourceState.Failed(message = "网络错误", canRetry = true),
        )
        assertEquals(ProfileOverall.Empty, p.overall)
        p.allBlocks.forEach { assertIs<Block.Unavailable>(it) }
    }

    /**
 * 2026-12-18 反转（真机 999999999）：原规则「A 失败 + B 1008 ⇒ Error」会把「角色不存在」误报成网络错误。
 * B 能明确回 1008 说明网络是通的，A 的无 retcode 失败只是同一原因的另一种表现 ⇒ NotFound。
 * 见下一条：A 带真实 retcode 时仍必须 Error。
 */
@Test
fun `home failed plus missing role is NOT_FOUND`() {
    val p = build(
        home = SourceState.Failed(message = "网络错误", canRetry = true),
        gcg = SourceState.NotFound,
    )
    assertEquals(ProfileOverall.NotFound, p.overall)
}

    // ---- §9.1-8 子块级隐藏互不影响 ----

    @Test
    fun `hide covers does not hide replays`() {
        val p = build(gcg = gcg(hideCovers = true, hideReplays = false))
        assertEquals(ProfileOverall.Partial, p.overall)
        assertIs<Block.Hidden>(p.covers)
        assertIs<Block.Data<*>>(p.replays)
    }

    // ---- §9.1-9 本期无战绩仍是 Data（UI 画「该旬暂无战绩」） ----

    @Test
    fun `challenge without data is DATA carrying hasData false`() {
        val p = build(gcg = gcg(challenge = GcgChallengeBasic(winCnt = 0, hasData = false)))
        val data = assertIs<Block.Data<PlayerChallenge>>(p.challenge).value
        assertFalse(data.hasData)
        assertTrue(data.honors.isEmpty())
    }

    // ---- §9.1-10 去重：challenge_basic 的昵称/UID 不得进入公开模型 ----

    @Test
    fun `challenge model carries no nickname or uid copy`() {
        val fields = PlayerChallenge::class.java.declaredFields.map { it.name }
        assertFalse("nickname" in fields)
        assertFalse("uid" in fields)
        // 身份头只认 Profile 上的那一份
        val p = build()
        assertEquals("木木夕", p.nickname)
    }

    // ---- §9.1-11 两源都正常但没有任何可展示项 ----

    @Test
    fun `both sources ready without content is EMPTY`() {
        val p = build(
            home = home(pageInfo = null),
            gcg = SourceState.Ready(
                GcgBasicInfoData(nickname = "木木夕", level = null, covers = emptyList(), replays = emptyList()),
            ),
        )
        assertEquals(ProfileOverall.Empty, p.overall)
    }

    // ---- §9.1-12 A 屏蔽 + B 1008 ----

    @Test
    fun `shielded home plus missing role keeps A nickname`() {
        val p = build(
            home = home(pageInfo = PageInfo(nickname = "木木夕", isShield = true)),
            gcg = SourceState.NotFound,
        )
        assertEquals(ProfileOverall.AllHidden, p.overall)
        assertEquals("木木夕", p.nickname)
        assertIs<Block.Absent>(p.covers)
    }

    // ---- §9.1-13 A 先到、B 仍在转 ----

    @Test
    fun `A arrived while B is still loading is PARTIAL with B skeletons`() {
        val p = build(gcg = SourceState.Loading)
        assertEquals(ProfileOverall.Partial, p.overall)
        assertIs<Block.Data<*>>(p.scores)
        assertIs<Block.Loading>(p.collection)
        assertIs<Block.Loading>(p.covers)
    }

    @Test
    fun `nothing arrived yet is LOADING but identity falls back to uid only`() {
        val p = build(home = SourceState.Loading, gcg = SourceState.Loading)
        assertEquals(ProfileOverall.Loading, p.overall)
        assertNull(p.nickname)
        assertIs<Block.Loading>(p.scores)
    }

    // ---- 静默不可达（2026-12-18 晚纠偏）：任何失败（含 5003/1034/限流/网络）都不提示 ----

    @Test
    fun `any source failure stays silent Unavailable and never renders a notice`() {
        // 5003 分区本身是 Unavailable（不画 B 的分区）；A 源仍正常 ⇒ 页面仍为 Partial，不整页报错
        val p = build(gcg = SourceState.Failed("接口返回 retcode=5003", false, 5003))
        assertIs<Block.Unavailable>(p.covers)
        assertIs<Block.Data<*>>(p.scores)
        assertEquals(ProfileOverall.Partial, p.overall)
        // 网络/限流等其它失败同样 Unavailable，无任何例外
        val net = build(gcg = SourceState.Failed("网络请求失败", true, null))
        assertIs<Block.Unavailable>(net.covers)
        assertEquals(ProfileOverall.Partial, net.overall)
        val throttled = build(gcg = SourceState.Failed("请求过于频繁，请稍后重试", true, -500004))
        assertIs<Block.Unavailable>(throttled.covers)
        assertEquals(ProfileOverall.Partial, throttled.overall)
    }

    // ---- 2026-12-19 空态统一：任一源可用 ⇒ 不整页空态 ----

    @Test
    fun `home failed while gcg ready is PARTIAL and keeps B data`() {
        val p = build(
            home = SourceState.Failed(message = "网络错误", canRetry = true),
            gcg = gcg(),
        )
        assertEquals(ProfileOverall.Partial, p.overall)
        assertIs<Block.Unavailable>(p.scores)
        assertIs<Block.Data<*>>(p.collection)
    }

    /**
     * 真机目标 UID 255488776：A 源 is_shield=true、roles=[]；B 源 basicInfo Ready，
     * covers/replays 空且 is_hide_covers/is_hide_replays=true，challenge hasData=false。
     * 严格口径：概览 KPI（A 分数 + B 收集）全部隐私隐藏，受限页不透出任何可查看指标；
     * 子块按四态隐藏/空，页面不出整页概览卡。
     */
    @Test
    fun `target 255488776 shielded home with ready basicInfo exposes no overview metric`() {
        val p = build(
            home = home(pageInfo = PageInfo(
                nickname = "旅行者",
                avatarUrl = "",
                isShield = true,
                roles = emptyList(),
                entryExperience = emptyList(),
            )),
            gcg = gcg(
                nickname = "旅行者",
                covers = emptyList(),
                replays = emptyList(),
                hideCovers = true,
                hideReplays = true,
                challenge = GcgChallengeBasic(
                    schedule = GcgSchedule(id = 92, name = "26年12月下"),
                    winCnt = 0,
                    hasData = false,
                ),
            ),
        )
        assertIs<Block.Hidden>(p.scores)
        assertIs<Block.Hidden>(p.collection)
        assertIs<Block.Hidden>(p.roles)
        assertIs<Block.Hidden>(p.entries)
        assertEquals("旅行者", p.nickname)
    }

    // ---- 身份判「本人」 ----

    @Test
    fun `is self only when viewer matches target`() {
        assertTrue(buildPlayerProfile(TARGET, TARGET, home(), gcg()).isSelf)
        assertFalse(buildPlayerProfile(TARGET, null, home(), gcg()).isSelf)
    }

    private companion object {
        const val TARGET = "183375975"
        const val VIEWER = "157777921"
    }
}