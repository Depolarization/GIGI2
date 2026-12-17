// V37-E 胜冠之试 dock：翻页语义 + 标题跟随 + M3 高度换算 + 结构性回归锁。
//
// 钉死的实测事实（真机 Redmi Note 7，.task/v36r-ui-challenge.xml）：`schedule_list` **倒序**下发，
// 自上而下是 `26年9月下` → `26年9月上` → `26年8月下`。于是「上一旬」（更早）在列表里是
// **下一项**（index+1）—— 这是本功能最容易反向的一处，用下面的用例锁死。
//
// 源码锁一律先剥注释再匹配（codeOnly()）：页面头部注释里写着"不调 expand()/不用 ModalBottomSheet"，
// 拿原文匹配会自己把自己判失败。
package com.gigi.tcg.ui.screens.my

import com.gigi.tcg.data.model.GcgSchedule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyChallengeDockTest {

    /** 实测形态：倒序，index 越大时间越早 */
    private val schedules = listOf(
        GcgSchedule(id = 301, name = "26年9月下"),
        GcgSchedule(id = 300, name = "26年9月上"),
        GcgSchedule(id = 299, name = "26年8月下"),
    )

    // ─────────── 选中下标钳制 ───────────

    @Test
    fun `null selection defaults to the newest period`() {
        // 默认选中第一项 = 最新旬
        assertEquals(0, clampScheduleIndex(null, 9))
    }

    @Test
    fun `empty schedule list selects nothing`() {
        assertNull(clampScheduleIndex(null, 0))
        assertNull(clampScheduleIndex(0, 0))
        assertNull(clampScheduleIndex(3, -1))
    }

    @Test
    fun `dirty index is pulled back into range instead of crashing`() {
        // 列表重新装载后旬数变少（9 → 3）：越界下标收回最后一项，不能 IndexOutOfBoundsException
        assertEquals(2, clampScheduleIndex(8, 3))
        assertEquals(0, clampScheduleIndex(-5, 3))
        assertEquals(1, clampScheduleIndex(1, 3))
    }

    // ─────────── 翻页边界（🔴 倒序方向锁） ───────────

    @Test
    fun `newest period can go previous but not next`() {
        // index=0 是最新一旬：没有"更新的" ⇒ 下一旬禁用；更早的还在列表下面 ⇒ 上一旬可用
        assertTrue(canGoPreviousSchedule(index = 0, count = 9))
        assertFalse(canGoNextSchedule(index = 0, count = 9))
    }

    @Test
    fun `oldest period can go next but not previous`() {
        assertFalse(canGoPreviousSchedule(index = 8, count = 9))
        assertTrue(canGoNextSchedule(index = 8, count = 9))
    }

    @Test
    fun `middle period can go both ways`() {
        assertTrue(canGoPreviousSchedule(index = 4, count = 9))
        assertTrue(canGoNextSchedule(index = 4, count = 9))
    }

    @Test
    fun `single period list disables both arrows`() {
        assertFalse(canGoPreviousSchedule(index = 0, count = 1))
        assertFalse(canGoNextSchedule(index = 0, count = 1))
        assertNull(previousScheduleIndex(0, 1))
        assertNull(nextScheduleIndex(0, 1))
    }

    @Test
    fun `empty list disables both arrows and yields no index`() {
        assertFalse(canGoPreviousSchedule(index = 0, count = 0))
        assertFalse(canGoNextSchedule(index = 0, count = 0))
        assertNull(previousScheduleIndex(0, 0))
        assertNull(nextScheduleIndex(0, 0))
    }

    @Test
    fun `previous means older so it steps forward in the reversed list`() {
        // 🔴 方向锁：从 `26年9月下` 点「上一旬」得到 `26年9月上`（更早），不是列表上方的那一项
        val fromNewest = previousScheduleIndex(index = 0, count = schedules.size)
        assertEquals(1, fromNewest)
        assertEquals("26年9月上", scheduleTitleAt(fromNewest!!, schedules, fallback = "胜冠之试"))

        // 点「下一旬」= 更新的一旬 = 往列表上方走（index−1）
        assertEquals(0, nextScheduleIndex(index = 1, count = schedules.size))
        assertEquals("26年9月下", scheduleTitleAt(0, schedules, fallback = "胜冠之试"))
    }

    @Test
    fun `arrows stop at both ends of the reversed list`() {
        assertNull(previousScheduleIndex(index = 2, count = schedules.size))
        assertNull(nextScheduleIndex(index = 0, count = schedules.size))
    }

    @Test
    fun `walking previous to the end covers the whole list in chronological order`() {
        // 从最新一直点「上一旬」：访问顺序必须等于时间倒序（下标递增），中途不回头
        val visited = mutableListOf<String>()
        var index: Int? = 0
        while (index != null) {
            visited += scheduleTitleAt(index, schedules, fallback = "胜冠之试")
            index = previousScheduleIndex(index, schedules.size)
        }
        assertEquals(listOf("26年9月下", "26年9月上", "26年8月下"), visited)
    }

    // ─────────── 标题跟随选中项 ───────────

    @Test
    fun `title follows the selected index`() {
        val titles = schedules.indices.map { scheduleTitleAt(it, schedules, fallback = "胜冠之试") }
        assertEquals(listOf("26年9月下", "26年9月上", "26年8月下"), titles)
        assertEquals(3, titles.distinct().size)
    }

    @Test
    fun `blank or missing name falls back instead of drawing an empty title`() {
        // 实测服务端 name 可能缺失/空串（deck.name 就有空串形态），标题不能画成空白
        val withHoles = listOf(GcgSchedule(id = 1, name = null), GcgSchedule(id = 2, name = "   "))
        assertEquals("胜冠之试", scheduleTitleAt(0, withHoles, fallback = "胜冠之试"))
        assertEquals("胜冠之试", scheduleTitleAt(1, withHoles, fallback = "胜冠之试"))
        assertEquals("胜冠之试", scheduleTitleAt(99, schedules, fallback = "胜冠之试"))
    }

    // ─────────── M3 高度换算（手机底部 dock 仍保留） ───────────

    @Test
    fun `peek height is handle plus title bar`() {
        // 48dp 手柄（22+4+22，material3 1.3.2 常量）+ 48dp 标题栏（M3 IconButton 最小触控目标）
        assertEquals(96f, DOCK_HANDLE_HEIGHT_DP + DOCK_TITLE_BAR_HEIGHT_DP, 0.001f)
        assertEquals(96f, dockPeekHeightDp().value, 0.001f)
    }

    @Test
    fun `expanded height is sixty percent of the container minus the handle`() {
        // 可用高 800dp ⇒ 整块 dock = 480dp（手柄 48 + 内容列 432）
        assertEquals(432f, dockExpandedContentHeightDp(800f).value, 0.001f)
        assertEquals(0.6f, (432f + DOCK_HANDLE_HEIGHT_DP) / 800f, 0.001f)
        // 换算的是容器高，不是写死的 dp：更高的容器里同一档位按比例长高
        assertTrue(dockExpandedContentHeightDp(1000f) > dockExpandedContentHeightDp(800f))
    }

    @Test
    fun `expanded height never collapses below the title bar`() {
        // 极矮容器（分屏/悬浮窗）：0.6×100 − 48 是负数，必须收回标题栏高度而不是 0
        assertEquals(48f, dockExpandedContentHeightDp(100f).value, 0.001f)
        assertEquals(48f, dockExpandedContentHeightDp(0f).value, 0.001f)
        assertTrue(dockExpandedContentHeightDp(60f).value >= DOCK_TITLE_BAR_HEIGHT_DP)
    }

    @Test
    fun `desktop left rail keeps a readable width on wide windows`() {
        // 640dp：240，右侧仍剩 400；1712dp：封顶 300
        assertEquals(240f, challengeRailWidthDp(640f).value, 0.001f)
        assertEquals(300f, challengeRailWidthDp(1712f).value, 0.001f)
        // 极窄窗口先保主内容：500dp 时最多 200
        assertTrue(challengeRailWidthDp(500f).value <= 200f + 0.001f)
    }

    // ─────────── 切旬请求合并 ───────────

    @Test
    fun `only an in-flight previous fetch delays the next one`() {
        // 连点翻页：上一旬还在途 ⇒ 等 300ms 合并；首次装载 ⇒ 零额外延迟
        assertEquals(300L, challengeRecordFetchDelayMs(previousFetchInFlight = true))
        assertEquals(0L, challengeRecordFetchDelayMs(previousFetchInFlight = false))
        assertEquals(300L, CHALLENGE_RECORD_COALESCE_MS)
    }

    // ─────────── 源码回归锁 ───────────

    private fun pageSource(): String = codeOnly(
        File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyChallengePage.kt").readText()
    )

    @Test
    fun `desktop uses a persistent left rail while mobile keeps the dock scaffold`() {
        val src = pageSource()
        assertTrue("桌面必须有左侧常驻旬栏", src.contains("ChallengeRail("))
        assertTrue("旬栏与右侧内容并列", src.contains("ChallengeScheduleList("))
        assertTrue("手机仍保留底部 dock", src.contains("BottomSheetScaffold("))
        assertFalse("不得用 ModalBottomSheet（模态：scrim 压住主体 + 返回手势先关抽屉）", src.contains("ModalBottomSheet("))
        assertTrue("dock peek 显式按 M3 常量算，不用库默认 56dp", src.contains("sheetPeekHeight = dockPeekHeightDp()"))
        assertTrue("dock 背景不叠第二层底色（主壳已给安全区）", src.contains("containerColor = Color.Transparent"))
    }

    @Test
    fun `desktop rail selection changes only the right body`() {
        val src = pageSource()
        assertTrue("桌面左栏分支存在", src.contains("if (desktop)"))
        assertTrue("选中旬只写 selectedIndex", src.contains("onSelect = { selectedIndex = it }"))
        assertTrue("右侧主内容随选中旬重绘", src.contains("ChallengeBody("))
        assertTrue("预取在桌面常开", src.contains("prefetchEnabled = true"))
    }

    @Test
    fun `switching periods never touches the sheet state`() {
        // 🔴 手机仍保持当前展开/收起档位，档位由用户手势独占；桌面根本不建 sheet 交互。
        val src = pageSource()
        val mutation = Regex("""\.(expand|partialExpand|animateTo|snapTo|settle|hide|show)\s*\(""")
        assertFalse("页面不得改变 sheet 档位", mutation.containsMatchIn(src))
        assertTrue("手机 dock 状态只在 scaffold 处建立一次", src.contains("rememberBottomSheetScaffoldState("))
        assertTrue("常驻 dock：默认 skipHiddenState=true，拖不没", src.contains("rememberStandardBottomSheetState("))
        // 选中态只写 selectedIndex；sheet 档位只允许读数（预取用），不得写
        assertTrue(src.contains("onSelect = { selectedIndex = it }"))
        assertTrue("允许读当前档位以触发手机 Sheet 预取", src.contains("dockState.bottomSheetState.currentValue"))
        assertFalse("不得调用 sheet 档位写方法", mutation.containsMatchIn(src))
    }

    @Test
    fun `body frame is fixed and resets scroll on period switch`() {
        val src = pageSource()
        assertTrue("主体外框由 dock peek 预留，尺寸恒定", src.contains("padding(bodyPadding)"))
        // 2026-12-16 七轮：M3 的 bodyPadding top 恒为 0，真机上 Hero 卡贴死 TabRow 下沿（0dp）；
        // 手机分支补 16dp 顶距，与桌面右栏 / 收藏对局对齐。
        assertTrue(
            "手机分支主内容必须补 16dp 顶距（防贴死页签下沿）",
            Regex("""padding\(bodyPadding\)[\s\S]{0,400}?\.padding\(top = 16\.dp\)""").containsMatchIn(src),
        )
        assertTrue("切旬必须把主体滚动复位到顶部", src.contains("scrollState.scrollTo(0)"))
        assertTrue("复位按旬 id 触发", src.contains("LaunchedEffect(scheduleId)"))
        assertTrue("主体内部自滚", src.contains("verticalScroll(scrollState)"))
    }

    @Test
    fun `body leads with summary then deck rail then honors`() {
        val body = pageSource().substringAfter("private fun ChallengeBody").substringBefore("private fun ChallengeSummaryHero")
        val summaryAt = body.indexOf("ChallengeSummaryHero(")
        val deckAt = body.indexOf("ChallengeDeckCard(")
        val honorAt = body.indexOf("HonorSection(")
        assertTrue("摘要 Hero 必须先出现", summaryAt >= 0)
        assertTrue("参赛卡组横轨在摘要之后", deckAt > summaryAt)
        assertTrue("荣誉网格在卡组之后", honorAt > deckAt)
        assertTrue("主面板不再画日期区间", !body.contains("formatGcgDate"))
        assertTrue("无战绩不再画重复的空态文案", !body.contains("my_challenge_no_data"))
        assertTrue("胜场/连胜走摘要", body.contains("challengeWinSummaryOf"))
    }

    @Test
    fun `summary hero only shows period outcome and schedule`() {
        val hero = pageSource()
            .substringAfter("private fun ChallengeSummaryHero")
            .substringBefore("private fun SectionHead")
        assertTrue("摘要眉题改为「本期战绩」", hero.contains("my_challenge_summary_period"))
        assertFalse("不再重复「最高胜场」", hero.contains("my_challenge_best_run"))
        assertFalse("两个计数胶囊收成一行普通文本", hero.contains("InfoChip("))
        assertFalse("顶部卡片不再重复卡组/荣誉数量", hero.contains("my_challenge_deck_count"))
        assertFalse("顶部卡片不再重复卡组/荣誉数量", hero.contains("my_challenge_honor_count_chip"))
        assertTrue("旬名只在右上角出现一次", hero.contains("text = scheduleName"))
    }

    @Test
    fun `dock title comes from the list item not the record`() {
        // 标题取 record 的 basic.schedule.name 要等回包 ⇒ 加载前后会闪一下
        val src = pageSource()
        val dock = src.substringAfter("private fun ChallengeDock").substringBefore("private fun DockTitleBar")
        assertTrue(dock.contains("scheduleTitleAt(selectedIndex, schedules, entryTitle)"))
        assertFalse("标题不得依赖 record", dock.contains("record"))
    }

    @Test
    fun `schedule list is lazy and rows are keyed`() {
        val src = pageSource()
        assertTrue("旬列表必须走 ChallengeScheduleList", src.contains("ChallengeScheduleList("))
        assertTrue("列表用 LazyColumn（不用 Column+verticalScroll 嵌套）", src.contains("LazyColumn("))
        assertTrue("Lazy key 必须复合唯一", src.contains("stableItemKey(item.id, index)"))
    }

    @Test
    fun `arrows are labelled for accessibility and disabled at the edges`() {
        val src = pageSource()
        assertTrue("上一旬有无障碍描述", src.contains("Res.string.my_challenge_prev_period"))
        assertTrue("下一旬有无障碍描述", src.contains("Res.string.my_challenge_next_period"))
        assertTrue("不可翻页时按钮 disabled", src.contains("enabled = canGoPrevious"))
        assertTrue("不可翻页时按钮 disabled", src.contains("enabled = canGoNext"))
        assertTrue("标题居中", src.contains("textAlign = TextAlign.Center"))
    }

    @Test
    fun `honor section hides when empty and opens card by name`() {
        val src = pageSource()
        assertTrue("荣誉数据从 record.honorCharacter 读取", src.contains("record?.honorCharacter.orEmpty()"))
        assertTrue("空数组不得画空标题", src.contains("if (honors.isNotEmpty())"))
        assertTrue("必须有角色荣誉小节", src.contains("Res.string.my_challenge_honor_title"))
        assertTrue("荣誉改为三列网格", src.contains("HonorTile("))
        assertTrue("选中后内联详情", src.contains("HonorDetail("))
        assertTrue("点详情按牌名走图鉴索引", src.contains("onOpenCardName(honors.getOrNull(selectedSafe)?.name)"))
        assertTrue("详情点击语义", src.contains("Res.string.my_challenge_detail_link"))
        assertTrue("N>3 用「展开详情」式按钮", src.contains("FilledTonalButton("))
        assertTrue("页面消费图鉴索引待办", src.contains("pendingCardContentId"))
        assertTrue("页面预装图鉴索引", src.contains("loadWikiCardIndex()"))
        assertTrue("进详情返回不得丢选中旬", src.contains("var selectedIndex by rememberSaveable"))
    }

    @Test
    fun `viewmodel coalesces period switches before hitting the api`() {
        val src = codeOnly(File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyViewModel.kt").readText())
        val body = src.substringAfter("fun loadChallengeRecord(").substringBefore("fun loadChallengeWinCounts(")
        assertTrue("读在途标记", body.contains("jobs[_challengeRecord]?.isActive == true"))
        assertTrue("在途时才延迟取数", body.contains("if (fetchDelayMs > 0) delay(fetchDelayMs)"))
        assertTrue("换旬仍必须先清 null", body.contains("_challengeRecord.value = null"))
        assertFalse("不得改成并发预取 9 旬", body.contains("forEach"))
    }

    @Test
    fun `sheet prefetch is capped and writes an independent map`() {
        val src = codeOnly(File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyViewModel.kt").readText())
        val body = src.substringAfter("fun loadChallengeWinCounts(").substringBefore("companion object")
        assertTrue("并发上限 2", src.contains("challengeWinSemaphore = Semaphore(2)"))
        assertTrue("只写独立摘要 map", body.contains("_challengeWinCounts.update"))
        assertFalse("不得污染当前单旬 record", body.contains("_challengeRecord.value ="))
    }

    @Test
    fun `avatar segment of the viewmodel stays untouched`() {
        // V37-E 只碰 challenge 段：V36-2b 的头像回填链必须原样在位（探针里另贴 diff 证明）
        // （V37-I 起「已有头像早退」从单行 return 改为带诊断日志的块——判据不变，只订正断言串）
        val src = File("../shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/screens/my/MyViewModel.kt").readText()
        assertTrue(src.contains("{ backfillAllAvatars() }"))
        assertTrue(src.contains("avatarJob?.cancel()"))
        assertTrue(src.contains("if (!account.avatar.isNullOrBlank()) {"))
    }

    /** 剥掉行注释与块注释（含 KDoc），源码锁只匹配真正的代码 */
    private fun codeOnly(src: String): String = src
        .replace(Regex("""(?s)/\*.*?\*/"""), " ")
        .replace(Regex("""(?m)//[^\n]*"""), " ")
}
