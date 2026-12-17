// 主界面导航骨架（V-navigation-v2）：Scaffold + TopAppBar + NavigationBar（宽屏 ≥840dp 换 NavigationRail）。
// 底栏 5 个任务域：首页 / 排行 / 统计 / 图鉴 / 记录；账户页不占底栏，由顶栏右上角账户图标进入。
// 顶栏 actions 只剩账户图标；「关于/登出/组牌器/玩家查询」都下沉到账户页（2026-12-15 二轮）。
// 全局弹窗（PlayerQuery/PlayerDetail/CardCover/About）与 ToastController 统一挂载在本层，各页共享。
// 服务器/账户切换：key(server, sessionUid) 整体重建导航图（含各页 ViewModel），对齐 web App.tsx
// key={server.id} 重挂载语义，旧数据态不带入新会话；TabMemory 记住最近 Tab，重建后停留原页。
// 账户页是唯一的非 Tab 一级页：ShellMemory 记住它，切账户重建后由新图 push 回栈顶，不把用户弹回首页。
// 顶栏标题：一级 tab 用 TAB_TITLES 的完整标题；子页/全屏页按**完整 route** 命中 SHELL_TITLES，
// 出二级标题并显示返回箭头（V36/2：二级页是独立页面，页面内不再自绘标题行）。
// V37-F：卡组详情是独立路由（my/deck/{deck_index}?deck_name=…），返回逐级弹出，页内不自绘标题栏。
//
// 🔴 V39-C：`NavHost(startDestination=…)` 必须在**一张图的生命周期内恒定**，只有换账号/换服
// （key 变）才允许换新起点。实证：navigation-compose 2.9.8 的 NavHostKt 里图是
// `remember(navController, startDestination, route) { NavGraphBuilder(...).build() }`
// —— 记忆键**不含 builder**。所以此前每点一次底部导航都把 startRoute 写进 NavHost，
// 等于每次换 tab 都重建整张 NavGraph ⇒ setGraph ⇒ 全部 NavBackStackEntry 连同各自
// ViewModelStore 销毁重建 ⇒「我的资产」数字每次切页重填、统计页每次转菊花
// （数据层 TtlCache 其实是命中的，坏的不是缓存）。
// 现在 startRoute 只作「最近 tab」记录（TabMemory，不进重组），
// 图起点由 key() 作用域内的一次 remember 快照 ⇒ 换 tab 不重建图，换账号/换服仍重建。
// 后人若图省事把 NavHost 的 startDestination 改回实时变量，等于把这个 bug 原样放回。

package com.gigi.tcg.ui.navigation

import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.StringResource
import androidx.savedstate.read

import com.gigi.tcg.di.GigiContainer
import com.gigi.tcg.ui.export.DeckExportFeedback
import com.gigi.tcg.ui.platform.LocalPlatform
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import kotlin.math.roundToInt
import com.gigi.tcg.shared.generated.Res
import com.gigi.tcg.shared.generated.nav_home
import com.gigi.tcg.shared.generated.nav_rank
import com.gigi.tcg.shared.generated.nav_rank_short
import com.gigi.tcg.shared.generated.nav_card_stats
import com.gigi.tcg.shared.generated.nav_stats_short
import com.gigi.tcg.shared.generated.nav_card_wiki
import com.gigi.tcg.shared.generated.nav_wiki_short
import com.gigi.tcg.shared.generated.nav_records
import com.gigi.tcg.shared.generated.nav_my
import com.gigi.tcg.shared.generated.my_deck_entry
import com.gigi.tcg.shared.generated.my_cardback_entry
import com.gigi.tcg.shared.generated.deckbuilder_entry
import com.gigi.tcg.shared.generated.my_challenge_deck_title
import com.gigi.tcg.shared.generated.card_detail_title
import com.gigi.tcg.shared.generated.my_deck_detail_title
import com.gigi.tcg.shared.generated.action_back
import com.gigi.tcg.shared.generated.query_title
import com.gigi.tcg.shared.generated.action_view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import androidx.navigation.compose.rememberNavController
import com.gigi.tcg.ui.components.LocalToast
import com.gigi.tcg.ui.components.LocalToastAction
import com.gigi.tcg.ui.components.ToastController
import com.gigi.tcg.ui.components.ToastHost
import com.gigi.tcg.ui.dialogs.about.AboutDialog
import com.gigi.tcg.ui.dialogs.playerdetail.PlayerDetailDialog
import com.gigi.tcg.ui.dialogs.playerdetail.PlayerDetailTarget
import com.gigi.tcg.ui.screens.playerquery.PlayerQueryHistory
import com.gigi.tcg.ui.screens.playerquery.PlayerQueryRoute
import com.gigi.tcg.ui.screens.cardstats.CardStatsRoute
import com.gigi.tcg.ui.screens.carddetail.CardDetailScreen
import com.gigi.tcg.ui.screens.cardwiki.CardWikiRoute
import com.gigi.tcg.ui.screens.deckbuilder.DeckBuilderRoute
import com.gigi.tcg.ui.screens.home.HomeRoute
import com.gigi.tcg.ui.screens.my.MyCardBacksPage
import com.gigi.tcg.ui.screens.my.ChallengeDeckRoute
import com.gigi.tcg.ui.screens.my.MyDeckDetailPage
import com.gigi.tcg.ui.screens.my.MyDecksPage
import com.gigi.tcg.ui.screens.my.MyRoute
import com.gigi.tcg.ui.screens.records.RecordsRoute
import com.gigi.tcg.ui.screens.rank.RankRoute

private const val ROUTE_HOME = "home"
private const val ROUTE_RANK = "rank"
private const val ROUTE_CARD_STATS = "cardstats"
private const val ROUTE_CARD_WIKI = "cardwiki"

// 底栏 5 个任务域（V-navigation-v2）：首页 / 排行 / 统计 / 图鉴 / 记录。
// 「记录」承接胜冠之试与收藏对局；账户页不再占底栏，改由顶栏右上角账号图标进入。
private const val ROUTE_RECORDS = "records"
private const val ROUTE_PROFILE = "profile"
// 组牌工作区：独立全屏路由，不属于任何 Tab 的 graph。
// 入口（2026-12-15 起唯一）：我的 → 资产 → 组牌器；手机 FAB 与桌面 Rail 顶部按钮都已删除。
private const val ROUTE_DECK_WORKSPACE = "deckbuilder"

// 玩家查询（2026-12-15）：从「我的 → 更多功能」进入的独立页，页内是常驻输入框 + 最近查询列表。
// 原本是一个只有输入框的 AlertDialog，没有历史、也不适合放长列表，故提成页面。
private const val ROUTE_PLAYER_QUERY = "playerquery"

// 「我的」账户页的资产二级页（挂在 my/ 下，但归属「账户页」而不是底栏 Tab；
// 子页一律隐藏主导航，返回逐级回退）。
private const val ROUTE_MY_DECK = "my/deck"
private const val ROUTE_MY_CARDBACK = "my/cardback"

// 胜冠卡组只读态（V72）：从胜冠主面板的参赛卡组进入，参数只带旬 id + 该旬 deck_list 下标。
private const val ROUTE_MY_CHALLENGE_DECK =
    "my/challenge/deck/{schedule_id}/{deck_index}?schedule_name={schedule_name}"
private const val ARG_CHALLENGE_SCHEDULE_ID = "schedule_id"
private const val ARG_CHALLENGE_DECK_INDEX = "deck_index"
private const val ARG_CHALLENGE_SCHEDULE_NAME = "schedule_name"

// 牌组详情（V37-F）：卡组列表点进去的三级页。deck_index 是**列表下标**而不是牌组 id
// （实测 id 可重复，见 my/stableItemKey 的服务端事实），deck_name 只喂顶栏动态标题、不参与取数。
private const val ROUTE_MY_DECK_DETAIL = "my/deck/{deck_index}?deck_name={deck_name}"
private const val ARG_DECK_INDEX = "deck_index"
private const val ARG_DECK_NAME = "deck_name"

// 卡牌详情：跨域参考层，不再挂在 cardwiki 命名空间下（V-navigation-v2）。
// 以全屏页承载时不显示底栏/Rail，因此不存在「看一张牌把 Tab 抢到图鉴」的问题。
// initial_tab：-1 = 读本次启动记忆；0 = 强制标准；1 = 图鉴自巧筛选优先自巧页。
private const val ROUTE_CARD_DETAIL = "shared/card/{content_id}?initial_tab={initial_tab}"
private const val ARG_CONTENT_ID = "content_id"
private const val ARG_INITIAL_TAB = "initial_tab"

// 与 [ROUTE_CARD_DETAIL] 同一形状，占位符填实际值。
private fun cardDetailRoute(contentId: Long, initialTab: Int = -1): String =
    if (initialTab < 0) "shared/card/$contentId" else "shared/card/$contentId?initial_tab=$initialTab"

// 与 [ROUTE_MY_DECK_DETAIL] 同一形状，占位符填实际值；牌组名必须 URL 编码（可含 / ? # & 空格）
private fun deckDetailRoute(index: Int, deckName: String): String =
    "my/deck/$index?deck_name=${encodeRouteParam(deckName)}"

private fun challengeDeckRoute(scheduleId: Int, deckIndex: Int, scheduleName: String): String =
    "my/challenge/deck/$scheduleId/$deckIndex?schedule_name=${encodeRouteParam(scheduleName)}"

// P1-4c：原 `android.net.Uri.encode` 换成同等语义的百分号编码（保留 unreserved 字符，空格/中文 →
// %XX，UTF-8 逐字节），导航参数与深链形状不变 —— 跨平台不再依赖 android.*。
private val ROUTE_PARAM_SAFE =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~".toSet()
private const val HEX_DIGITS = "0123456789ABCDEF"

private fun encodeRouteParam(value: String): String {
    val out = StringBuilder(value.length)
    for (byte in value.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val ch = code.toChar()
        if (code < 0x80 && ch in ROUTE_PARAM_SAFE) {
            out.append(ch)
        } else {
            out.append('%').append(HEX_DIGITS[code shr 4]).append(HEX_DIGITS[code and 0x0F])
        }
    }
    return out.toString()
}

private data class GigiDestination(
    val route: String,
    val labelRes: StringResource,
    val icon: ImageVector,
)

private val destinations = listOf(
    GigiDestination(ROUTE_HOME, Res.string.nav_home, Icons.Outlined.Home),
    GigiDestination(ROUTE_RANK, Res.string.nav_rank_short, Icons.Outlined.EmojiEvents),
    GigiDestination(ROUTE_CARD_STATS, Res.string.nav_stats_short, Icons.Outlined.BarChart),
    GigiDestination(ROUTE_CARD_WIKI, Res.string.nav_wiki_short, Icons.Outlined.Style),
    GigiDestination(ROUTE_RECORDS, Res.string.nav_records, Icons.Outlined.History),
)

// 底栏只放 2 字短标签；一级页主标题仍用完整名称，靠这张表把 route → 完整标题映射回来。
private val TAB_TITLES = mapOf(
    ROUTE_HOME to Res.string.nav_home,
    ROUTE_RANK to Res.string.nav_rank,
    ROUTE_CARD_STATS to Res.string.nav_card_stats,
    ROUTE_CARD_WIKI to Res.string.nav_card_wiki,
    ROUTE_RECORDS to Res.string.nav_records,
)

private val RAIL_BREAKPOINT = 840.dp

// P1-4d 布局修复：M3 NavigationRail 在本工程的 CMP 1.8.2 / material3 组合下**没有**自带固定宽度，
// 放进 Row 会吃掉整行（实测 rail=2216x1187、navHost=0x1187，于是竖排导航出现在窗口正中、正文不可见）。
// 因此由宿主显式钉宽（Rail 标准宽度 80dp），NavHost 的 weight(1f) 才拿得到剩余宽度。
private val RAIL_WIDTH = 80.dp

// 手机底栏上方的 Extended FAB 于 2026-12-15 删除（组牌器入口收敛到「我的 → 资产」）：
// 它原本要给内容区留 76dp 避让（M3 ExtendedFAB 56dp + 16dp 外边距 + 4dp 呼吸），
// 且「记录」页因为自带常驻底 dock 还得单独把它藏掉 —— 这正说明它不是当前屏幕的动作。
// 现在手机与桌面都不再有悬浮按钮，NavHost 也不再需要底部避让。

/**
 * V39-C：「最近一次停留的一级 tab」的纯记录盒 —— **故意**不用 mutableStateOf。
 * 它唯一的用途是：换账号/换服触发 key() 重建时给新图当起点（保留 V35 的「重建后停在原页」语义）。
 * 用 State 的话，每次换 tab 写入都会带着整棵壳重组并把新值喂进 NavHost，
 * 而 navigation-compose 的图 `remember(navController, startDestination, route)` 一旦
 * startDestination 变就重建整张 NavGraph ⇒ 各页 ViewModel 归零（正是本轮要修的病灶）。
 * 普通 class 的写入不进快照比较 ⇒ 换 tab 只记账、不重组、不动图。
 */
private class TabMemory(var route: String = ROUTE_HOME)

/**
 * 顶部「非 Tab 一级页」的位置记录（目前只有账户页）。
 *
 * 账户页不占底栏，但切账户会触发 `key(server to sessionUid)` 重建导航树；
 * [TabMemory] 只会回到最近的 Tab 根页，于是「在账户页里切换账号」会把用户
 * 无声弹回首页/其它 Tab —— 而账户页正是执行切换的地方，体验上像切换失败。
 *
 * 这里只记录**账户页**这个位置：重建后消费一次，由新图把它 push 回栈顶；
 * Tab 根页仍由 [TabMemory] 负责，两者互不污染。只用普通类（不进重组），
 * 与 [TabMemory] 同一口径。
 */
private class ShellMemory(var topRoute: String? = null) {
    fun consumeProfileRestore(): Boolean {
        val restore = topRoute == ROUTE_PROFILE
        topRoute = null
        return restore
    }
}

/**
 * 子页/全屏页 → 顶栏标题。命中本表 ⇒ 顶栏出返回箭头，页面自身不画标题行。
 * 只有真正需要「主壳给标题 + 返回」的路由才进表；底栏 5 个 Tab 的标题来自 [TAB_TITLES]。
 */
private val SHELL_TITLES = mapOf(
    ROUTE_MY_DECK to Res.string.my_deck_entry,
    ROUTE_MY_CARDBACK to Res.string.my_cardback_entry,
    ROUTE_MY_CHALLENGE_DECK to Res.string.my_challenge_deck_title,
    ROUTE_PROFILE to Res.string.nav_my,
    ROUTE_DECK_WORKSPACE to Res.string.deckbuilder_entry,
    ROUTE_CARD_DETAIL to Res.string.card_detail_title,
    ROUTE_PLAYER_QUERY to Res.string.query_title,
)

// P1-4c：`LocalActivityContext`（Activity Context 通道）随迁移删除 —— 全仓下游零消费，
// 「查看相册」改走 `LocalPlatform.openInGallery`（Android 实现内部自取 context）。

/**
 * 每个 NavHost 目的地的最外层不透明底板。
 *
 * NavHost 切页时会短暂同时持有旧目的地；如果新页面根是透明的，旧页会从卡池/筛选区的空白处
 * 透出来，看起来像「旧页半透明残影 1–3 秒」。所有目的地统一铺主题 background，把旧页挡在下面。
 */
@Composable
private fun OpaqueScreen(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GigiNavHost(container: GigiContainer) {
    val platform = LocalPlatform.current
    // 「查看」这类非组合回调里的文案必须先取好（stringResource 只能在组合期读）
    val viewActionLabel = stringResource(Res.string.action_view)
    val server by container.currentServer.collectAsStateWithLifecycle()
    val sessionUid by container.sessionUid.collectAsStateWithLifecycle()

    // 详情目标带一份「入口头像」：列表页（排行榜 / 对局）点进来时能给出头像，
    // 详情接口无权访问（is_shield）时不至于只剩占位（V26）。无入口头像的入口传 null。
    var detailTarget by remember { mutableStateOf<PlayerDetailTarget?>(null) }
    // 最近查询记录：整棵壳一个实例（偏好读写都在它里面，跨页面共享同一份 StateFlow）
    val queryHistory = remember(container) { PlayerQueryHistory(container.uiPrefs, container.json) }
    var aboutOpen by remember { mutableStateOf(false) }
    // 玩家信息弹窗挂在 NavHost 外（拿不到 navController）⇒ 点角色时先写请求，由 NavHost 内的
    // LaunchedEffect 消费并导航；导航后立刻清空，同一角色可反复点。
    var cardDetailRequest by remember { mutableStateOf<Long?>(null) }
    val toastController = remember { ToastController() }
    val tabMemory = remember { TabMemory() }
    val shellMemory = remember { ShellMemory() }

    // 卡组导出结果的反馈：与统计页导出同一条「成功带『查看』→ openInGallery」链路（V36 已修它的 NEW_TASK 崩溃）。
    // uris 为空（失败 / ≤API 28 拿不到 MediaStore uri）时只出纯文本，action 不挂。
    // V39-H：时长改 Short —— 卡组页的「复制 → 立刻保存」是连续动作，长 Snackbar 会挡住下一条提示。
    val showExportResult: DeckExportFeedback = { message, uris ->
        val first = uris.firstOrNull()
        if (first == null) {
            toastController.show(message)
        } else {
            toastController.showWithAction(
                message,
                viewActionLabel,
                SnackbarDuration.Short,
            ) {
                platform.openInGallery(first)
            }
        }
    }

    LaunchedEffect(sessionUid) {
        detailTarget = null
        aboutOpen = false
    }

    // V39-C：切账户/切服务器的 toast_server_switched snackbar 按用户要求删除
    // （顶栏/「我的」页已即时反映当前服务器与账户，弹窗是冗余打扰），
    // 连带删掉三份 strings 里的该键与 announcedServer 去重状态。

    CompositionLocalProvider(
        LocalToast provides { toastController.show(it) },
        // V38-D：LocalToastAction 在 GigiToast 里早已声明（含 no-op 默认值），但全仓无人 provide、
        // 也无人消费 ⇒ 这里接上同一个 ToastController。卡背下载成功要用「已保存到相册 + 查看」，
        // 与上方 showExportResult / 统计页导出共用 openInGallery 那条链路，页面侧不再自写 startActivity。
        LocalToastAction provides { text, label, duration, action ->
            toastController.showWithAction(text, label, duration, action)
        },
    ) {
        // ⚠️ N2（**已知产品取舍，本轮只记录不改行为**，已登记待用户裁决）：key 含 sessionUid ⇒
        // 切账号会整棵导航树重建，之前停在账户页会被弹回 Tab 根页。
        // 好处是各页 ViewModel 随账号一起作废、不带上一账户状态；代价是导航位置丢失。
        // V-navigation-v2 已用 ShellMemory 只恢复「账户页」这一层（资产二级页仍需先回账户页再切账号）；
        // 彻底保住任意层级需把 key 收窄到 server，并给各页 ViewModel 加账号归属判定 —— 影响所有 tab。
        // V39-C 复核：**换账号/换服仍重建**（key 变 ⇒ 下方 remember 重算起点），
        // 但**换 tab 不再重建**（起点恒定于本张图创建时那次快照）。
        key(server to sessionUid) {
            // 🔴 V39-C 任务 A：本张图的起点 —— 在 key() 作用域内只快照一次。
            // key 不变（= 同一账号 + 同一服务器）期间，换 tab 只写 tabMemory.route，
            // 这里的 remember 不会重算 ⇒ 喂给 NavHost 的 startDestination 恒定
            // ⇒ navigation-compose 的 `remember(navController, startDestination, route)`
            // 三个键全不变 ⇒ NavGraph 不重建 ⇒ 各页 ViewModel 保住。
            // key 变（换账号/换服）时整个 key() 作用域重建，本 remember 重算，
            // 读到 tabMemory 里记录的最新 tab ⇒ 仍停在原页（V35 语义原样保留）。
            val graphStartDestination = remember { tabMemory.route }
            val navController = rememberNavController()
            // 组牌器卡池加载 / 图片导入的加载态：显示在主壳顶栏右侧，替代原来的账户图标
            var deckWorkspaceLoading by remember { mutableStateOf(false) }
            // 玩家弹窗点角色 → 卡牌详情（弹窗在 NavHost 外，只能靠上面那个请求状态穿进来）
            LaunchedEffect(cardDetailRequest) {
                cardDetailRequest?.let { contentId ->
                    cardDetailRequest = null
                    navController.navigate(cardDetailRoute(contentId))
                }
            }
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = backStackEntry?.destination?.route
            LaunchedEffect(currentRoute) {
                if (currentRoute != ROUTE_DECK_WORKSPACE) deckWorkspaceLoading = false
            }
            // 换账号/换服导致本图重建时，若重建前停在账户页，重建后把它推回栈顶：
            // 新图仍以 Tab 根页为 startDestination（保证 navigateToTab 的 popUpTo 语义不坏），
            // 再压一层账户页，返回箭头即可回到该 Tab。消费一次后清空，避免每次重组都跳转。
            val restoreProfile = remember { shellMemory.consumeProfileRestore() }
            LaunchedEffect(restoreProfile) {
                if (restoreProfile) {
                    navController.navigate(ROUTE_PROFILE) { launchSingleTop = true }
                }
            }
            // 底栏/Rail 的选中态：只有 5 个任务域的**根路由**才算 tab。
            // 旧实现用 substringBefore('/') 归属父 tab，导致「图鉴里看一张牌 → 详情页仍扛着图鉴选中态」，
            // 且子页与 tab 共享一层导航（V-navigation-v2 的直接动因）。
            // 现在子页一律全屏、隐藏主导航 ⇒ tabRoute 为 null 时不出底栏/Rail/FAB。
            val tabRoute = currentRoute?.takeIf { route -> destinations.any { it.route == route } }
            // currentRoute 在 NavHost 首次挂图前为 null：此时按「有导航」渲染，避免首帧底栏/Rail 闪一下。
            val showNav = currentRoute == null || tabRoute != null
            // 二级标题按**完整 route** 命中：命中即出二级标题 + 返回箭头，页面不自绘标题行。
            // V39-G2：详情页顶栏主标题改成固定「卡组详情」，牌组名下沉到页内小标题
            // （MyDecksPage 动作行），deckDetailTitle 的「标题来源」语义退役，只留「是否牌组详情页」判定。
            // 牌组名仍随路由传入（导航参数不动，页内取数与深链兼容）。
            val isDeckDetailPage = currentRoute == ROUTE_MY_DECK_DETAIL
            val subpageTitleRes = when {
                isDeckDetailPage -> Res.string.my_deck_detail_title
                else -> SHELL_TITLES[currentRoute]
            }

            // V39-F5：返回按钮判据独立于标题来源，防止详情页被误关掉返回入口；
            // V39-G2 详情页标题虽已并入 subpageTitleRes，仍显式带上 ROUTE_MY_DECK_DETAIL，
            // 保证未来标题链再怎么改，三级详情页的返回箭头都不丢。
            val showBackButton = subpageTitleRes != null || currentRoute == ROUTE_MY_DECK_DETAIL

            // 持续记录当前 tab：账户切换 / 服务器切换触发下方 key() 重建后，startDestination
            // 用最近记录的一级路由 ⇒ 停留在原页（V35 前该记录由顶栏账户菜单写入，菜单迁入
            // 「我的」页后改由导航变化驱动，语义不变）。
            // 🔴 V39-C：这里写的只是**记录**（TabMemory，非 State），不再直接或实时喂给 NavHost；
            // 图起点是上面那个只算一次的 remember 快照。
            // ShellMemory 另记「账户页」这个非 Tab 一级页，供切账户重建后原路返回。
            LaunchedEffect(currentRoute, tabRoute) {
                if (tabRoute != null) {
                    tabMemory.route = tabRoute
                }
                if (currentRoute == ROUTE_PROFILE || tabRoute != null) {
                    shellMemory.topRoute = currentRoute
                }
            }

            BoxWithConstraints {
                val useRail = maxWidth >= RAIL_BREAKPOINT
                val desktop = LocalPlatform.current.isDesktop
                // 再次点击当前 tab：弹回该 tab 的根页，而不是把上次停留的二级页恢复出来。
                val onTabClick: (String) -> Unit = { route ->
                    if (tabRoute == route) {
                        navController.popBackStack(route, inclusive = false)
                    } else {
                        navController.navigateToTab(route)
                    }
                }

                Scaffold(
                    topBar = {
                        // V-navigation-v2：顶栏不展示个人 ID；账户/服务器切换与登出都收在账户页，
                        // 顶栏只保留「查询」与「账户」两个语义图标，避免把账户菜单挂成第三个导航层。
                        TopAppBar(
                            title = {
                                val tabLabel = tabRoute?.let { route -> TAB_TITLES[route] }
                                    ?.let { res -> stringResource(res) }
                                Text(
                                    // V39-G2：主标题不再消费牌组名（deckDetailTitle 已退役），
                                    // 详情页与二级页统一走 subpageTitleRes 的资源表。
                                    subpageTitleRes?.let { stringResource(it) } ?: tabLabel ?: "GIGI",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            // 二级页的返回入口在主壳顶栏（页面内自绘标题行 + 返回会与它叠成双标题）
                            navigationIcon = {
                                if (showBackButton) {
                                    IconButton(onClick = { navController.navigateUp() }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                            contentDescription = stringResource(Res.string.action_back),
                                        )
                                    }
                                }
                            },
                            actions = {
                                // 2026-12-15 二轮：顶栏不再常驻玩家查询入口（改从「我的 → 更多功能」进），
                                // 顶栏只剩账户图标；「关于」已下沉到账户页。
                                // 若账户页已在返回栈里（例如从账户页进了卡组/卡背），先回退到它，
                                // 不再叠第二张账户页；否则正常 push。
                                // 2026-12-16 七轮：玩家查询页（从「我的」push）里账户图标与返回箭头同义（都回账户页），
                                // 该页不显示账户图标，顶栏只留左侧返回箭头。
                                // 卡牌详情页同样隐藏账户图标（右上角只保留返回/标题，不出现账户入口）。
                                // 组牌器：右侧不显示账户图标，这个位置留给圆形加载进度条（卡池加载 / 图片导入），
                                // 出现与消失走透明度动画；无加载时保留 48dp 槽位避免布局抖动。
                                if (currentRoute == ROUTE_DECK_WORKSPACE) {
                                    val loadingAlpha by animateFloatAsState(
                                        targetValue = if (deckWorkspaceLoading) 1f else 0f,
                                        animationSpec = tween(durationMillis = 220),
                                        label = "deckWorkspaceTopBarLoading",
                                    )
                                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                        if (deckWorkspaceLoading || loadingAlpha > 0f) {
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .alpha(loadingAlpha),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    }
                                } else if (currentRoute != ROUTE_PLAYER_QUERY && currentRoute != ROUTE_CARD_DETAIL) {
                                    IconButton(
                                        onClick = {
                                            if (!navController.popBackStack(ROUTE_PROFILE, inclusive = false)) {
                                                navController.navigate(ROUTE_PROFILE) { launchSingleTop = true }
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Outlined.AccountCircle, contentDescription = stringResource(Res.string.nav_my))
                                    }
                                }
                            },
                        )
                    },
                    bottomBar = {
                        // 子页/全屏工作区不出底栏（V-navigation-v2：子页是独立页面，不再借父 tab 的壳）
                        if (!useRail && showNav) {
                            NavigationBar {
                                destinations.forEach { dest ->
                                    NavigationBarItem(
                                        selected = tabRoute == dest.route,
                                        onClick = { onTabClick(dest.route) },
                                        icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                                        label = {
                                            Text(
                                                stringResource(dest.labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        alwaysShowLabel = true,
                                        modifier = Modifier.semantics {
                                            role = Role.Tab
                                            this.selected = tabRoute == dest.route
                                        },
                                    )
                                }
                            }
                        }
                    },
                    // 2026-12-15：手机的组牌 FAB 已删除（入口收敛到「我的 → 资产 → 组牌器」），
// 所以这里不再有 floatingActionButton 槽位，NavHost 也不需要底部避让。
                    snackbarHost = { ToastHost(toastController) },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .padding(innerPadding)
                            .fillMaxSize(),
                    ) {
                        if (useRail && showNav) {
                            NavigationRail(
                                modifier = Modifier
                                    .width(RAIL_WIDTH)
                                    .fillMaxHeight(),
                            ) {
                                // 2026-12-16 三轮：Rail 顶部那枚装饰性 Style 图标删除。
                                // 它不带标签、不可点、也不指向任何目标，视觉上像第 0 个导航项
                                //（用户截图里就悬在「首页」上方），容易被当成"多出来的入口"。
                                // 桌面侧组牌入口也一并留空：现在只从「我的 → 更多功能 → 组牌器」进入。
                                destinations.forEach { dest ->
                                    NavigationRailItem(
                                        selected = tabRoute == dest.route,
                                        onClick = { onTabClick(dest.route) },
                                        icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                                        label = {
                                            Text(
                                                stringResource(dest.labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.semantics {
                                            role = Role.Tab
                                            this.selected = tabRoute == dest.route
                                        },
                                    )
                                }
                            }
                            // P1-4d 布局根因 #2：M3 HorizontalDivider 内部自带 `fillMaxWidth()`，
                            // 放进 Row 会吃掉「Rail 之后的所有剩余宽度」，weight(1f) 的 NavHost 只剩 0 宽。
                            // 竖线必须用 VerticalDivider（内部是 fillMaxHeight + 固定厚度）。
                            VerticalDivider(
                                modifier = Modifier.fillMaxHeight(),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        NavHost(
                            navController = navController,
                            startDestination = graphStartDestination,
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            enterTransition = {
                                if (desktop) EnterTransition.None else fadeIn(tween(300))
                            },
                            exitTransition = {
                                if (desktop) ExitTransition.None else fadeOut(tween(300))
                            },
                            popEnterTransition = {
                                if (desktop) EnterTransition.None else fadeIn(tween(300))
                            },
                            popExitTransition = {
                                if (desktop) ExitTransition.None else fadeOut(tween(300))
                            },
                        ) {
                            composable(ROUTE_HOME) {
                                OpaqueScreen {
                                    HomeRoute(
                                        container = container,
                                        onOpenPlayerDetail = { uid, avatarUrl ->
                                            detailTarget = PlayerDetailTarget(uid, avatarUrl)
                                        },
                                    )
                                }
                            }
                            composable(ROUTE_RANK) {
                                OpaqueScreen {
                                    RankRoute(
                                        container = container,
                                        onOpenPlayerDetail = { uid, avatarUrl ->
                                            detailTarget = PlayerDetailTarget(uid, avatarUrl)
                                        },
                                    )
                                }
                            }
                            composable(ROUTE_CARD_STATS) {
                                OpaqueScreen {
                                    CardStatsRoute(
                                        container = container,
                                        onShowToast = { toastController.show(it) },
                                        // 统计列表行 / 玩家信息里的角色 → 卡牌详情（读本次启动记忆，冷启动标准页）
                                        onOpenCard = { navController.navigate(cardDetailRoute(it)) },
                                        // 导出结果带「查看」action：点开系统相册定位刚落盘的那张图。
                                        // uris 为空（全失败 / API 24-28 拿不到 MediaStore uri）时
                                        // 不挂 action，只出纯文本提示。
                                        // P1-4c：导出器由宿主注入（LocalStatsExporter），结果同一条 toast 链路
                                        onShowExportResult = showExportResult,
                                    )
                                }
                            }
                            composable(ROUTE_CARD_WIKI) {
                                OpaqueScreen {
                                    CardWikiRoute(
                                        container = container,
                                        onOpenCard = { contentId, autoMode ->
                                            // 图鉴自巧筛选强制自巧页；非自巧强制标准页（覆盖上次记忆）
                                            navController.navigate(
                                                cardDetailRoute(contentId, if (autoMode) 1 else 0),
                                            )
                                        },
                                        onShowToast = { toastController.show(it) },
                                    )
                                }
                            }
                            // 卡牌详情（V3）：全屏二级页；返回箭头与标题由主壳提供
                            composable(
                                route = ROUTE_CARD_DETAIL,
                                arguments = listOf(
                                    navArgument(ARG_CONTENT_ID) {
                                        type = NavType.LongType
                                        defaultValue = -1L
                                    },
                                    // -1 = 未指定（读本次启动记忆；无记忆→标准）；0/1 = 强制标准 / 优先自巧
                                    navArgument(ARG_INITIAL_TAB) {
                                        type = NavType.IntType
                                        defaultValue = -1
                                    },
                                ),
                            ) { entry ->
                                OpaqueScreen {
                                    CardDetailScreen(
                                        container = container,
                                        contentId = entry.arguments?.read { getLong(ARG_CONTENT_ID) } ?: -1L,
                                        initialPage = entry.arguments?.read { getInt(ARG_INITIAL_TAB) } ?: -1,
                                    )
                                }
                            }
                            // 「记录」任务域（底栏第 5 位）：胜冠之试（默认）+ 收藏对局。
                            // 两个子页在本页内用 TabRow 切换，各自动画/滚动状态留在自己页面内；
                            // 不再作为「我的」的二级导航，账户页因此收窄成账户 + 资产 + 设置。
                            composable(ROUTE_RECORDS) {
                                OpaqueScreen {
                                    RecordsRoute(
                                        container = container,
                                        onOpenCard = { contentId -> navController.navigate(cardDetailRoute(contentId)) },
                                        onOpenDeck = { scheduleId, deckIndex, scheduleName ->
                                            navController.navigate(
                                                challengeDeckRoute(scheduleId, deckIndex, scheduleName),
                                            )
                                        },
                                    )
                                }
                            }
                            // 账户页（由顶栏右上角账号图标进入，不占底栏）：账户、卡背、设置。
                            // 卡组与胜冠/收藏已分别归「组牌工作区」与「记录」任务域。
                            composable(ROUTE_PROFILE) {
                                OpaqueScreen {
                                    MyRoute(
                                        container = container,
                                        onOpenDeck = { navController.navigate(ROUTE_MY_DECK) },
                                        onOpenCardBack = { navController.navigate(ROUTE_MY_CARDBACK) },
                                        onOpenDeckWorkspace = {
                                            navController.navigate(ROUTE_DECK_WORKSPACE) { launchSingleTop = true }
                                        },
                                        onOpenPlayerQuery = {
                                            navController.navigate(ROUTE_PLAYER_QUERY) { launchSingleTop = true }
                                        },
                                        onOpenAbout = { aboutOpen = true },
                                    )
                                }
                            }
                            // 玩家查询（2026-12-15）：独立页；查询命中后仍用同一个 PlayerDetailTarget 弹详情。
                            composable(ROUTE_PLAYER_QUERY) {
                                OpaqueScreen {
                                    PlayerQueryRoute(
                                        container = container,
                                        history = queryHistory,
                                        onQueryPlayer = { uid ->
                                            // 手输 UID：没有列表入口可给头像，兜底传 null（沿用占位）；
                                            // fromQuery=true 才会在查询成功后写「最近查询」。
                                            detailTarget = PlayerDetailTarget(uid, fromQuery = true)
                                        },
                                    )
                                }
                            }
                            composable(ROUTE_MY_DECK) {
                                OpaqueScreen {
                                    MyDecksPage(container = container, onOpenDeckDetail = { index, deckName ->
                                        navController.navigate(deckDetailRoute(index, deckName))
                                    })
                                }
                            }
                            composable(
                                route = ROUTE_MY_DECK_DETAIL,
                                arguments = listOf(
                                    navArgument(ARG_DECK_INDEX) {
                                        type = NavType.IntType
                                        defaultValue = -1
                                    },
                                    // V39-G2：顶栏主标题改固定「卡组详情」后此参数不再被顶栏消费，
                                    // 但保留以维持路由形状与深链兼容（牌组名可为空串 ⇒ 可空参数）
                                    navArgument(ARG_DECK_NAME) {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    },
                                ),
                            ) { entry ->
                                OpaqueScreen {
                                    MyDeckDetailPage(
                                        container = container,
                                        deckIndex = entry.arguments?.read { getInt(ARG_DECK_INDEX) } ?: -1,
                                        // 点卡面上抛图鉴 contentId ⇒ 普通 push 到卡牌详情；
                                        // 卡组详情留在返回栈（含滚动位置），只有用户返回时才逐级退出。
                                        onOpenCard = { contentId ->
                                            navController.navigate(cardDetailRoute(contentId))
                                        },
                                        onShowExportResult = showExportResult,
                                    )
                                }
                            }
                            composable(ROUTE_MY_CARDBACK) {
                                OpaqueScreen { MyCardBacksPage(container = container) }
                            }
                            // 组牌工作区（V-navigation-v2）：独立全屏路由，不属于任何 Tab 的 graph。
                            // 入口：桌面 Rail 顶部「组牌」按钮 / 手机底栏上方 Extended FAB。
                            // 点卡面详情上抛图鉴 contentId ⇒ 普通 push 到卡牌详情，组牌器连同草稿留在返回栈
                            // （草稿在 ViewModel + 本地草稿存储里，返回不丢）。
                            // V59：导出卡组图复用主壳的 showExportResult（Snackbar + 「查看」→ 相册）。
                            composable(ROUTE_DECK_WORKSPACE) {
                                OpaqueScreen {
                                    DeckBuilderRoute(
                                        container = container,
                                        onOpenCard = { contentId ->
                                            // 组牌器进详情：冷启动首开标准页，之后按本次启动最后停留页；
                                            // 详情页内部读 CardDetailTabMemory，这里不预写页号。
                                            navController.navigate(cardDetailRoute(contentId))
                                        },
                                        onShowExportResult = showExportResult,
                                        onTopBarLoadingChange = { deckWorkspaceLoading = it },
                                    )
                                }
                            }
                            // 胜冠卡组只读态（V72）：不传整副牌，只按旬 id + 下标从 record 定位。
                            composable(
                                route = ROUTE_MY_CHALLENGE_DECK,
                                arguments = listOf(
                                    navArgument(ARG_CHALLENGE_SCHEDULE_ID) { type = NavType.IntType },
                                    navArgument(ARG_CHALLENGE_DECK_INDEX) { type = NavType.IntType },
                                    navArgument(ARG_CHALLENGE_SCHEDULE_NAME) {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    },
                                ),
                            ) { entry ->
                                OpaqueScreen {
                                    ChallengeDeckRoute(
                                        container = container,
                                        scheduleId = entry.arguments?.read { getInt(ARG_CHALLENGE_SCHEDULE_ID) } ?: -1,
                                        deckIndex = entry.arguments?.read { getInt(ARG_CHALLENGE_DECK_INDEX) } ?: -1,
                                        scheduleName = entry.arguments?.read { getString(ARG_CHALLENGE_SCHEDULE_NAME) },
                                        onOpenCard = { contentId ->
                                            navController.navigate(cardDetailRoute(contentId))
                                        },
                                        onShowExportResult = showExportResult,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerDetailDialog(
            container = container,
            target = detailTarget,
            onClose = { detailTarget = null },
            onOpenCard = { contentId -> cardDetailRequest = contentId },
            // 只有「玩家查询」页发起的查询成功才落库：查无此人 / 网络失败 / 屏蔽分支都不会走到这里。
            // 2026-12-16：卡面改复刻首页对手材料卡 ⇒ 头像/昵称之外还要落段位与天梯/巅峰分，
            // 全部取这一次查询的 page_info 快照（屏蔽分支 pageInfo 有值但无分数，记 0 即可）。
            onContentLoaded = { content ->
                val target = detailTarget
                if (target != null && target.fromQuery) {
                    val pageInfo = content.data.pageInfo
                    queryHistory.record(
                        uid = content.uid,
                        nickname = pageInfo?.nickname,
                        avatarUrl = pageInfo?.avatarUrl ?: target.avatarUrl,
                        ladderScore = pageInfo?.ladderScore ?: 0,
                        peakScore = pageInfo?.peakScore ?: 0,
                    )
                }
            },
        )
        if (aboutOpen) {
            AboutDialog(container = container, onClose = { aboutOpen = false })
        }
        // 登出确认对话框已随账户管理迁入「我的」页（MyRoute），本层不再持有相关状态。
    }
}

// §4.2 状态保持：切 tab 保存/恢复各自 back stack，页面筛选与滚动状态不丢
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
