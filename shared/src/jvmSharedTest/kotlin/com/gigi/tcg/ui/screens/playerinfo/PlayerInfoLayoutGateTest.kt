// 玩家信息页（GIGI2 #2，2026-12-18）的版式与隐私表达闸门（纯 JVM，无 Compose UI 测试）。
//
// 锁的是「玩家能看见/不能看见什么」这一类会被"顺手优化"改坏的结构：
//   ① 页面骨架 = 可刷新 → 720dp 内容列 → LazyColumn（不能退回整页滚动或弹窗）；
//   ② 身份头对齐 Arco ProfileCard（56dp 头像 / 昵称 titleMedium 单行 / UID bodySmall / 36dp 段位徽章）；
//   ③ covers 不可点（没有到 Wiki contentId 的映射，点了只能报错）；
//   ④ 子块隐藏走行级锁定条（PrivateRow），不是整页空态；
//   ⑤ 玩家信息页不得自绘骨架/灰块占位（ShimmerBox/身份骨架/分区骨架/展示格骨架/KpiShimmer 均禁用）；
//   ⑥ 页面级加载复用共享 LoadingView；先到先渲染，任一源可用即正常渲染可用区块。
package com.gigi.tcg.ui.screens.playerinfo

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerInfoLayoutGateTest {

    private fun source(path: String): String {
        val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/$path")
        assertTrue("源码文件不存在: ${file.absolutePath}", file.exists())
        return file.readText()
    }

    /** 剥掉 `//` 与块注释：本文件的注释大量引用被废弃的旧写法，闸门只看代码 */
    private fun code(path: String): String = source(path)
        .replace(Regex("(?s)/\\*.*?\\*/"), " ")
        .replace(Regex("(?m)//[^\n]*"), " ")

    private val route: String by lazy { code("ui/screens/playerinfo/PlayerInfoRoute.kt") }
    private val cards: String by lazy { code("ui/screens/playerinfo/PlayerInfoCards.kt") }
    private val skeleton: String by lazy { code("ui/screens/playerinfo/PlayerInfoSkeleton.kt") }
    /** 标题栏最右的 ⋮ 菜单（2026-12-18 从身份头卡片迁出，归壳层 TopAppBar actions） */
    private val menu: String by lazy { code("ui/screens/playerinfo/PlayerTopBarMenu.kt") }
    private val nav: String by lazy { code("ui/navigation/GigiNavHost.kt") }

    /** Compose 三语文案（闸门只读源码文本，不依赖构建期生成的 Res） */
    private fun localizedStrings(dir: String): String =
        File("src/commonMain/composeResources/$dir/strings.xml").readText()

    /** 截出某函数正文，到下一个顶格的 @Composable / private fun / internal fun 前 */
    private fun block(src: String, signature: String): String {
        val start = src.indexOf(signature)
        assertTrue("找不到 $signature", start >= 0)
        val rest = src.substring(start + signature.length)
        val next = Regex("\\n(@Composable|private fun|internal fun|fun )").find(rest)
        return if (next == null) rest else rest.substring(0, next.range.first)
    }

    @Test
    fun `page skeleton is refreshable lazy column inside a 720dp content frame`() {
        assertTrue("桌面要有内容列上限（与账户页 680 同族，720 给牌面/双阵容留余量）",
            route.contains("private val PLAYER_CONTENT_MAX_WIDTH = 720.dp"))
        assertTrue(route.contains("DesktopContentFrame(maxWidth = PLAYER_CONTENT_MAX_WIDTH)"))
        assertTrue("页面根必须是 LazyColumn（分区多、条目高度不一）", route.contains("LazyColumn("))
        assertTrue(route.contains("contentPadding = PaddingValues(16.dp)"))
        assertTrue(route.contains("Arrangement.spacedBy(PLAYER_SECTION_GAP)"))
        assertTrue("手机下拉刷新（桌面自动退化为按钮）", route.contains("PullToRefreshHost("))
        assertTrue("桌面在身份头右上给刷新入口", cards.contains("DesktopRefreshAction("))
    }

    @Test
    fun `identity header shows avatar nickname uid and tier block under the badge`() {
        // 2026-12-18 晚用户整改：段位名称文本移到概览卡；身份卡最右只留段位徽章图。
        // 2026-12-18 深夜二次对齐 Arco 首页 ProfileCard：56dp 头像 / titleMedium 昵称 / bodySmall UID / 36dp 徽章。
        // 2026-12-18 深夜对照原神赛事官网个人主页：官网段位 = 徽章图标 + 段位名 + 独立星形图标（不是 ★ 字符），
        // 因此段位移回身份卡，挂在徽章图标下方（徽章 36 + 2 + 16 = 54dp ≤ 头像 56dp，卡高不变）。
        val identity = block(cards, "fun PlayerIdentityCard(")
        assertTrue("头像 56dp（Arco ProfileCard 同档）",
            cards.contains("private val PLAYER_AVATAR_SIZE = 56.dp"))
        assertTrue("昵称单行省略（长昵称不吞 UID；Arco ProfileCard 同构）", identity.contains("maxLines = 1"))
        assertTrue("昵称 titleMedium 16/24（Arco ProfileCard 同档）",
            identity.contains("style = MaterialTheme.typography.titleMedium,"))
        assertTrue("UID bodySmall 12/16 + tnum",
            identity.contains("MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = \"tnum\")"))
        val uidPrefixLine = "name=\"player_identity_uid\">UID %1\$s</string>"
        assertTrue("UID 数字前仿照 Arco 加「UID 」前缀（含数字前一个半角空格，三语同文）",
            identity.contains("stringResource(Res.string.player_identity_uid, profile.uid)") &&
                !identity.contains("text = profile.uid,") &&
                localizedStrings("values").contains(uidPrefixLine) &&
                localizedStrings("values-en").contains(uidPrefixLine) &&
                localizedStrings("values-zh-rTW").contains(uidPrefixLine))
        assertTrue("段位徽章高 36dp、宽 42.5dp（Arco ProfileBadgeSize 同档 + 原图 248:210 等比）",
            cards.contains("private val TIER_BADGE_WIDTH = 42.5.dp") &&
                cards.contains("private val TIER_BADGE_HEIGHT = 36.dp"))
        assertFalse("昵称 → UID 不再插 4dp 间距（两行行盒直接相接，Arco 同构）",
            identity.contains("Spacer(Modifier.height(4.dp))"))
        assertTrue("身份卡最右挂段位块（徽章 + 图标下方的段位名与星级）",
            identity.contains("TierBadge(score = profile.ladderScore)"))
        val tierBlock = block(cards, "private fun TierBadge(")
        assertTrue("徽章下方挂段位名（三语 tierName，不再拼进概览数值）",
            tierBlock.contains("text = tierName(tier)"))
        assertTrue("段位名按档位取色（随主题，不硬编码）", tierBlock.contains("color = tierColor(tier.tier)"))
        assertTrue("星级 = 官网星形图标（44×42，10dp/颗，最多 5 颗）逐颗渲染，不是 ★ 字符",
            tierBlock.contains("Res.drawable.tier_star") &&
                tierBlock.contains("repeat(tier.stars)") &&
                cards.contains("private val TIER_STAR_SIZE = 10.dp"))
        assertFalse("★ 字符不再进入身份卡段位块", tierBlock.contains("★"))
        assertTrue("无段位（空段位名）整块不渲染，不留空占位",
            tierBlock.contains("takeIf { it.tier.isNotEmpty() }"))
        assertTrue("徽章按四档取官方图", cards.contains("Res.drawable.tier_badge_brass") &&
            cards.contains("Res.drawable.tier_badge_silver") &&
            cards.contains("Res.drawable.tier_badge_gold") &&
            cards.contains("Res.drawable.tier_badge_phantom"))
        assertTrue("文本列吃满剩余宽度（菜单在顶栏，卡片内只留徽章与桌面刷新）",
            identity.contains("Column(Modifier.weight(1f))"))
        assertFalse("旧的右侧 44dp 预留随菜单迁出作废", identity.contains("padding(end = 44.dp)"))
        assertTrue("头像兜底走 resolveAvatarUrl（入口列表头像）",
            identity.contains("resolveAvatarUrl(profile.avatarUrl, entryAvatar)"))
        assertTrue("复制 UID 是页面动作（不关闭任何东西，只 toast）", menu.contains("platform.copyToClipboard(uid)"))
        assertTrue("本人要有胶囊标识（和查询页历史里的本人记录同语义）", cards.contains("SelfBadge()"))
        assertFalse("旧的三行节奏 2dp/8dp 随段位移出作废",
            identity.contains("Spacer(Modifier.height(2.dp))") || identity.contains("Spacer(Modifier.height(8.dp))"))
    }

    @Test
    fun `overview card lays out five metrics with player level alone on the bottom row`() {
        val overview = block(cards, "fun PlayerOverviewCard(")
        val order = listOf(
            "score_ladder", "score_peak",
            "stats_char_collected", "stats_action_collected",
            "stats_player_level",
        )
        var last = -1
        order.forEach { key ->
            val idx = overview.indexOf("Res.string.$key")
            assertTrue("概览卡必须包含指标 $key", idx >= 0)
            assertTrue("概览卡指标顺序错位：$key 应在上一项之后", idx > last)
            last = idx
        }
        assertFalse("段位指标已移到身份卡，概览不再引用 player_metric_tier",
            overview.contains("player_metric_tier"))
        assertEquals("五个指标都走同一个 KpiMetric（字号一致）", 5,
            Regex("""KpiMetric\(""").findAll(overview).count())
        assertTrue("牌手等级独占末行、只占左列（右列 Spacer 留空，保持两列网格对齐）",
            overview.contains("Spacer(Modifier.weight(1f))"))
        assertFalse("收集指标不再画进度条", cards.contains("LinearProgressIndicator"))
        assertTrue("数值统一 headlineMedium + tnum + 超宽自适应",
            cards.contains("headlineMedium.copy(fontFeatureSettings = \"tnum\")") &&
                cards.contains("fittedKpiFontSizeSp("))
        assertTrue("两列等宽 + 12dp 列间距，第一列文本与标题同左缘（无额外内缩 padding）",
            cards.contains("horizontalArrangement = Arrangement.spacedBy(KPI_COLUMN_GAP)"))
        assertTrue("每格上下 16dp（Arco KpiTile lg）：标题→首标签 28dp、行间 44dp、末行→卡底 32dp",
            cards.contains("private val KPI_CELL_VERTICAL_PADDING = 16.dp") &&
                block(cards, "internal fun KpiMetric(")
                    .contains("modifier.padding(vertical = KPI_CELL_VERTICAL_PADDING)"))
        assertFalse("KpiMetric 内不得再加水平 padding 把第一列推离标题左缘",
            Regex("""KpiMetric\([^)]*padding\(""").containsMatchIn(overview))
    }

    @Test
    fun `empty data cards are hidden instead of showing empty placeholders`() {
        listOf("detail_roles_empty", "detail_history_empty", "player_empty_replays", "my_challenge_no_data").forEach {
            assertFalse("无数据卡片直接隐藏，不得引用空态文案 $it", cards.contains("Res.string.$it"))
        }
        assertFalse("HintText 空态组件已废弃", cards.contains("HintText("))
        // 空态判断在 Route 层：无内容就不发射 Lazy item
        assertTrue(route.contains("showcaseVisible"))
        assertTrue(route.contains("challengeVisible"))
        assertTrue(route.contains("replaysVisible"))
        assertTrue(route.contains("entriesVisible"))
        // 2026-12-19 统一口径：两源都不可用/无数据的 Empty 也出单一共享空视图（EmptyState），
        // 不再整页留空；AllHidden/Empty/NotFound 三类页面级空态都走共享 EmptyState 包装。
        assertTrue("Empty 空态复用共享 EmptyState（player_empty_all_*）", route.contains("player_empty_all_title"))
        assertTrue("三类页面级空态都经 StatusCard 包装共享 EmptyState", route.contains("EmptyState("))
    }

    @Test
    fun `login wall no longer renders the GIGI brand title`() {
        val login = code("ui/login/LoginScreen.kt")
        assertFalse("登录墙顶部不再显示 GIGI · 七圣召唤赛事工具", login.contains("login_title"))
    }

    @Test
    fun `copy actions live in the title bar overflow menu at the far right`() {
        // 2026-12-18 用户整改：⋮ 菜单在标题栏最右（TopAppBar actions），不在身份头卡片里
        val identity = block(cards, "fun PlayerIdentityCard(")
        assertFalse("身份头不再挂复制图标", identity.contains("ContentCopy"))
        assertFalse("身份头不再挂 ⋮ 菜单", identity.contains("MoreVert") || identity.contains("DropdownMenu"))
        assertTrue("标题栏菜单用 ⋮", menu.contains("Icons.Filled.MoreVert"))
        assertTrue(menu.contains("DropdownMenu(expanded = menuOpen"))
        assertTrue("菜单项：复制ID（昵称）", menu.contains("Res.string.player_menu_copy_id"))
        assertTrue("菜单项：复制UID", menu.contains("Res.string.action_copy_uid"))
        assertTrue("昵称未解析时复制ID置灰", menu.contains("enabled = !nickname.isNullOrBlank()"))
        assertTrue("桌面刷新留在身份头（手机不渲染）",
            cards.contains("DesktopRefreshAction(refreshing = refreshing, onClick = onRefresh)"))
        assertTrue("⋮ 菜单由壳层 TopAppBar actions 在玩家页渲染",
            nav.contains("PlayerTopBarMenu(") && nav.contains("currentRoute == ROUTE_PLAYER_INFO"))
        assertTrue("昵称由页面回填到壳层状态", route.contains("onNicknameChanged(profile.nickname)"))
    }

    @Test
    fun `network failures are silent and never rendered as errors`() {
        // 2026-12-18 用户口径：页面不展示任何网络错误，失败在后台静默。
        assertFalse("不得有错误横幅", route.contains("SourceNotice"))
        assertFalse("不得有错误卡片", route.contains("ErrorState"))
        assertFalse("不得有刷新失败提示位", route.contains("refreshError"))
        assertFalse("不得有重试按钮", route.contains("viewModel::retry"))
        assertFalse("不得引用「暂时无法获取」文案", route.contains("player_gcg_unavailable"))
        assertTrue("分区级静默态由 Block.Unavailable 表达", source("domain/PlayerProfile.kt").contains("data object Unavailable"))
        val vm = code("ui/screens/playerinfo/PlayerInfoViewModel.kt")
        assertFalse("ViewModel 不再存错误文案", vm.contains("refreshError"))
        assertFalse("没有单源重试入口", vm.contains("retryHome") || vm.contains("retryGcg") || vm.contains("retryAll"))
    }

    @Test
    fun `record domain requests are signed with UIGF device headers and no captcha notice exists`() {
        // 2026-12-18 晚纠偏：5003 不是风控验证码/人机验证（根因是 record 域缺 UIGF 要求的设备指纹+DS2）。
        // ① 应用内彻底移除验证提示条/专属常量/文案；② record 域请求由 RecordSigner 统一签名。
        val apiError = code("data/api/ApiError.kt")
        assertFalse("人机验证常量已移除", apiError.contains("CAPTCHA_REQUIRED_RETCODES"))
        assertFalse("页面无验证提示条", route.contains("isCaptchaBlocked"))
        assertFalse("页面无验证文案", route.contains("error_captcha_required"))
        assertTrue("页面保留隐私横幅 NoticeBanner", route.contains("NoticeBanner("))
        val profile = code("domain/PlayerProfile.kt")
        assertFalse("isCaptchaBlocked 已移除", profile.contains("isCaptchaBlocked"))
        // basicInfo 仍过降频闸门（纯本地退避、不提示）
        val repo = source("data/repo/GigiRepository.kt")
        assertTrue("basicInfo 过降频闸门", repo.contains("basicInfoCall(viewerUid, uid)") && repo.contains("basicInfoCall(uid, uid)"))
        // 2026-12-19 事故修复：冷却键必须按 (viewer,target) 区分，查他人被 5003 拒答不得牵连自身牌手等级。
        assertTrue("冷却键含 (viewer,target)", repo.contains("val cooldownKey = \"\$viewer|\$target\""))
        assertTrue("冷却读写用 cooldownKey", repo.contains("basicInfoCooldown[cooldownKey]"))
        assertTrue("网关拒答后进入本地冷却", repo.contains("BASIC_INFO_COOLDOWN_MS"))
        assertTrue("两次 basicInfo 之间最小间隔", repo.contains("BASIC_INFO_MIN_INTERVAL_MS"))
        // 签名器（UIGF-org 文档常量与流程）
        val signer = source("data/api/RecordSigner.kt")
        assertTrue("设备 ID 头", signer.contains("x-rpc-device_id"))
        assertTrue("设备指纹头", signer.contains("x-rpc-device_fp"))
        assertTrue("4X salt", signer.contains("xV8v4Qu54lUKrEYFZkJhB8cuOh9Asafs"))
        assertTrue("客户端类型 5", signer.contains("CLIENT_TYPE: String = \"5\""))
        assertTrue("App 版本", signer.contains("APP_VERSION: String = \"2.71.1\""))
        assertTrue("getFp 端点", signer.contains("public-data-api.mihoyo.com/device-fp/api/getFp"))
        assertTrue("DS2 公式", signer.contains("salt=\$salt&t=\$t&r=\$r&b=\$body&q=\$query"))
        val client = source("data/api/MihoyoClient.kt")
        assertTrue("record 域注入设备头", client.contains("RecordAuth.recordHeaders("))
        assertTrue("先取指纹再发请求", client.contains("recordSigner.ensureFingerprint(baseHttp, json)"))
        assertTrue("只对 record 前缀签名", client.contains("rawParsed.encodedPath.startsWith(ServerApi.RECORD_PATH_PREFIX)"))
    }

    @Test
    fun `showcase merges roles and covers into one card titled showcase characters`() {
        // 2026-12-18 用户整改：展示牌面 = 展示角色的牌面，合并为一张「展示角色」卡（卡面/手牌名/熟练度）
        val showcase = block(cards, "fun PlayerShowcaseCard(")
        assertTrue("卡片唯一标题 = 展示角色", showcase.contains("Res.string.detail_roles_section"))
        assertFalse("不再有子标题", showcase.contains("SubHeader("))
        assertFalse("不再引用旧的展示/展示牌面标题",
            showcase.contains("player_section_covers") || showcase.contains("player_section_showcase"))
        assertTrue("roles + covers 交给纯函数合并（covers 只作同名卡面来源）",
            showcase.contains("mergeShowcaseCards(roleList, coverList, catalog)"))
        assertTrue("展示角色只在 A 源 roles 有数据时渲染（加载中/无数据/不可达整卡隐藏，不画骨架）",
            showcase.contains("if (roles !is Block.Data) return"))
        val tile = block(cards, "private fun ShowcaseTile(")
        assertTrue("卡面", tile.contains("AppImage("))
        assertTrue("手牌名", tile.contains("card.name ?: stringResource(Res.string.common_unknown)"))
        assertTrue("熟练度", tile.contains("Res.string.detail_proficiency"))
        assertTrue("Tile 带 onClick 的 Surface（水波纹/点击语义）", tile.contains("Surface("))
        assertTrue(tile.contains("onClick = { onRoleClick(card.name) }"))
        assertTrue("空名不可点", tile.contains("enabled = !card.name.isNullOrBlank()"))
    }

    @Test
    fun `replays reuse the shared datetime formatter and semantic result colors`() {
        val replays = block(cards, "fun PlayerReplaysCard(") + block(cards, "private fun ReplayRow(")
        assertTrue("时间格式必须复用「我的」页同一函数，不另写一套",
            replays.contains("formatGcgDateTime(match.matchTime)"))
        assertTrue("胜负用语义色（win/lose），不硬编码", replays.contains("semantic.win") && replays.contains("semantic.lose"))
        assertFalse("不得出现硬编码 RGB", replays.contains("Color(0x"))
        assertTrue("对齐收藏对局三段式：两侧等宽列 + 中间列 weight",
            replays.contains("val sideWidthDp = max(") && replays.contains("Modifier.width(sideWidthDp.dp)"))
        assertTrue("两侧阵容簇复用同一 32dp/8dp 叠压组件", replays.contains("ReplayLineup(match.self?.linups)") &&
            replays.contains("ReplayLineup(match.opposite?.linups)"))
    }

    @Test
    fun `hidden sub blocks use row level lock instead of page level empty state`() {
        // 隐私是两层的：B 源被拒 → 页面横幅；源内 is_hide_replays → 只锁这一条。
        // 2026-12-18 晚：covers 已不再展示，is_hide_covers 无需锁定条；仅 replays 保留。
        assertTrue("行级锁定条必须存在", cards.contains("fun PrivateRow()"))
        assertTrue("replays 隐藏走 PrivateRow",
            block(cards, "fun PlayerReplaysCard(").contains("block is Block.Hidden") &&
                block(cards, "fun PlayerReplaysCard(").contains("PrivateRow()"))
        assertTrue("B 源被拒的横幅文案独立于 Overall", route.contains("Res.string.player_basic_hidden_notice"))
        assertTrue("A 源屏蔽也要横幅（否则只剩空页面）", route.contains("Res.string.player_shielded_notice"))
        // Overall 的「没内容」各有出口，不能一律「查无此人」；Error 分支已按静默口径移除
        listOf("ProfileOverall.AllHidden", "ProfileOverall.Empty", "ProfileOverall.NotFound").forEach {
            assertTrue("缺分支 $it", route.contains(it))
        }
        assertFalse("不得再有 Error 分支（失败静默）", route.contains("ProfileOverall.Error"))
    }

    @Test
    fun `loading reuses shared LoadingView and no self-drawn skeleton placeholder`() {
        // 禁止自绘骨架占位：玩家信息页源码不得再出现这些骨架符号
        listOf(
            "ShimmerBox(",
            "PlayerIdentitySkeleton(",
            "PlayerSectionSkeleton(",
            "ShowcaseGridSkeleton(",
            "KpiShimmer(",
        ).forEach {
            assertFalse("玩家信息页不得再画自绘骨架占位 $it",
                route.contains(it) || cards.contains(it) || skeleton.contains(it))
        }
        // 页面级加载复用共享 LoadingView
        assertTrue("页面级加载复用共享 LoadingView", route.contains("LoadingView("))
        assertTrue("加载文案走既有 state_detail_loading", route.contains("state_detail_loading"))
        assertTrue("刷新不清空旧内容（force 重载只置 refreshing）", route.contains("viewModel.load(force = true)"))
        // 身份头加载不画骨架卡：两源均 Loading 且身份未解析时不发射身份卡，交给页面 LoadingView
        assertTrue("身份头有加载门控", route.contains("identityLoading"))
        assertFalse("身份头不再用 AnimatedContent 切骨架/内容", route.contains("AnimatedContent("))
    }

    @Test
    fun `sub source notice is suppressed in page level empty states to avoid double empty view`() {
        // 页面级空态（AllHidden/Empty/NotFound）自身已出统一空视图，子源隐私横幅不再叠加
        assertTrue("子源横幅只在 Full/Partial 出现", route.contains("val showSubNotice = profile.overall == ProfileOverall.Full ||"))
        assertTrue("Partial 仍保留 B 未公开横幅", route.contains("Res.string.player_basic_hidden_notice"))
        assertTrue("Partial 仍保留 A 屏蔽横幅", route.contains("Res.string.player_shielded_notice"))
    }

    @Test
    fun `old dialog is gone and page is the only entry`() {
        listOf(
            "ui/dialogs/playerdetail/PlayerDetailDialog.kt",
            "ui/dialogs/playerdetail/PlayerDetailViewModel.kt",
            "ui/dialogs/playerdetail/PlayerDetailContainerFactory.kt",
        ).forEach { path ->
            val file = File("src/jvmSharedMain/kotlin/com/gigi/tcg/$path")
            assertTrue("旧弹窗必须删除，但仍在: ${file.path}", !file.exists())
        }
    }
}