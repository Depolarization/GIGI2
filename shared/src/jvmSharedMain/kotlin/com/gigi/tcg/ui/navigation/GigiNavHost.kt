// 主界面导航骨架（设计 §4.1/§4.2/§4.5）：Scaffold + TopAppBar + NavigationBar（宽屏 ≥840dp 换 NavigationRail）。
// 顶栏 actions：玩家查询 / 服务器切换（Menu 单选）/ 关于 / 退出登录（LocalLogout）。
// 全局弹窗（PlayerQuery/PlayerDetail/CardCover/About）与 ToastController 统一挂载在本层，四页面共享。
// 服务器切换：key(server) 整体重建导航图（含各页 ViewModel），对齐 web App.tsx key={server.id} 重挂载语义，
// 旧服务器数据态不带入新服务器；tabMemory 记住当前 tab，重建后停留原页。
// 顶栏标题：一级 tab 按一级段（substringBefore('/')），「我的」的四个二级页按**完整 route**
// 出二级标题并显示返回箭头（V36/2：二级页是独立页面，页面内不再自绘标题行）。
// V37-F：卡组详情也升成独立路由（my/deck/{deck_index}?deck_name=…）——此前它是页内状态，
// 主壳出不了牌组名，页内才自绘一行「返回 + 标题」叠成双标题栏。现在牌组名走导航参数进顶栏，
// 返回同样归主壳（详情 → 卡组列表 → 我的页 逐级弹出），页内只留两个 trailing icon 动作。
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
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
import com.gigi.tcg.shared.generated.nav_card_stats
import com.gigi.tcg.shared.generated.nav_card_wiki
import com.gigi.tcg.shared.generated.nav_my
import com.gigi.tcg.shared.generated.my_deck_entry
import com.gigi.tcg.shared.generated.my_cardback_entry
import com.gigi.tcg.shared.generated.my_favorites_entry
import com.gigi.tcg.shared.generated.my_challenge_entry
import com.gigi.tcg.shared.generated.deckbuilder_entry
import com.gigi.tcg.shared.generated.my_challenge_deck_title
import com.gigi.tcg.shared.generated.card_detail_title
import com.gigi.tcg.shared.generated.my_deck_detail_title
import com.gigi.tcg.shared.generated.action_back
import com.gigi.tcg.shared.generated.query_title
import com.gigi.tcg.shared.generated.cd_about
import com.gigi.tcg.shared.generated.action_view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Style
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
import com.gigi.tcg.ui.dialogs.playerdetail.PlayerQueryDialog
import com.gigi.tcg.ui.screens.cardstats.CardStatsRoute
import com.gigi.tcg.ui.screens.carddetail.CardDetailScreen
import com.gigi.tcg.ui.screens.cardwiki.CardWikiRoute
import com.gigi.tcg.ui.screens.deckbuilder.DeckBuilderRoute
import com.gigi.tcg.ui.screens.home.HomeRoute
import com.gigi.tcg.ui.screens.my.MyCardBacksPage
import com.gigi.tcg.ui.screens.my.MyChallengePage
import com.gigi.tcg.ui.screens.my.ChallengeDeckRoute
import com.gigi.tcg.ui.screens.my.MyDeckDetailPage
import com.gigi.tcg.ui.screens.my.MyDecksPage
import com.gigi.tcg.ui.screens.my.MyFavoritesPage
import com.gigi.tcg.ui.screens.my.MyRoute
import com.gigi.tcg.ui.screens.rank.RankRoute

private const val ROUTE_HOME = "home"
private const val ROUTE_RANK = "rank"
private const val ROUTE_CARD_STATS = "cardstats"
private const val ROUTE_CARD_WIKI = "cardwiki"
private const val ROUTE_MY = "my"

// 「我的」页的四个二级页（P2 真实数据页，设计 §3.3）：挂在 my/ 下 ⇒
// 底部导航/Rail 的选中态按一级段（substringBefore('/')）归属到「我的」，
// 但顶栏标题与返回箭头按**完整 route** 出二级标题（V36/2：二级页是独立页面，标题栏归主壳）。
private const val ROUTE_MY_DECK = "my/deck"
private const val ROUTE_MY_CARDBACK = "my/cardback"
private const val ROUTE_MY_FAVORITES = "my/favorites"
private const val ROUTE_MY_CHALLENGE = "my/challenge"

// 组牌器（V57）：「我的」的第五个二级页。挂在 my/ 下 ⇒ 底部导航归属「我的」；
// 顶栏标题与返回箭头由下方 MY_SUBPAGE_TITLES 给出，页面自身不画标题行。
private const val ROUTE_MY_DECK_BUILDER = "my/deckbuilder"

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

// 卡牌详情（V3）：从图鉴点进来的全屏页。与「我的」二级页同一套壳层机制 ——
// 挂在 cardwiki/ 下 ⇒ 底部导航仍高亮「卡牌图鉴」，顶栏由主壳给固定标题「卡牌详情」+ 返回箭头，
// 页面自身不再自绘标题栏（报告 §4 的 callout）。
private const val ROUTE_CARD_DETAIL = "cardwiki/detail/{content_id}?initial_tab={initial_tab}"
private const val ARG_CONTENT_ID = "content_id"
private const val ARG_INITIAL_TAB = "initial_tab"

// 与 [ROUTE_CARD_DETAIL] 同一形状，占位符填实际值。
// initialTab < 0 ⇒ 不带查询参数（详情读本次启动记忆；无记忆落标准页）；
// 0 = 强制标准（图鉴非自巧筛选）；1 = 优先自行巧局（图鉴自巧筛选）。
private fun cardDetailRoute(contentId: Long, initialTab: Int = -1): String =
    if (initialTab < 0) "cardwiki/detail/$contentId" else "cardwiki/detail/$contentId?initial_tab=$initialTab"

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
    GigiDestination(ROUTE_RANK, Res.string.nav_rank, Icons.Outlined.EmojiEvents),
    GigiDestination(ROUTE_CARD_STATS, Res.string.nav_card_stats, Icons.Outlined.BarChart),
    GigiDestination(ROUTE_CARD_WIKI, Res.string.nav_card_wiki, Icons.Outlined.Style),
    GigiDestination(ROUTE_MY, Res.string.nav_my, Icons.Outlined.Person),
)

private val RAIL_BREAKPOINT = 840.dp

// P1-4d 布局修复：M3 NavigationRail 在本工程的 CMP 1.8.2 / material3 组合下**没有**自带固定宽度，
// 放进 Row 会吃掉整行（实测 rail=2216x1187、navHost=0x1187，于是竖排导航出现在窗口正中、正文不可见）。
// 因此由宿主显式钉宽（Rail 标准宽度 80dp），NavHost 的 weight(1f) 才拿得到剩余宽度。
private val RAIL_WIDTH = 80.dp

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
 * 「我的」二级页 → 顶栏标题。命中本表 ⇒ 顶栏按**完整 route** 出二级标题 + 返回箭头，
 * 页面自身不再自绘标题行（V36/2 用户拍板：二级页是独立页面，标题栏归主壳，避免双标题）。
 * 标题复用一级页入口行已有的 string（my_deck_entry 等），不新增文案键。
 */
private val MY_SUBPAGE_TITLES = mapOf(
    ROUTE_MY_DECK to Res.string.my_deck_entry,
    ROUTE_MY_CARDBACK to Res.string.my_cardback_entry,
    ROUTE_MY_FAVORITES to Res.string.my_favorites_entry,
    ROUTE_MY_CHALLENGE to Res.string.my_challenge_entry,
    ROUTE_MY_DECK_BUILDER to Res.string.deckbuilder_entry,
    ROUTE_MY_CHALLENGE_DECK to Res.string.my_challenge_deck_title,
    ROUTE_CARD_DETAIL to Res.string.card_detail_title,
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

    var queryOpen by remember { mutableStateOf(false) }
    // 详情目标带一份「入口头像」：列表页（排行榜 / 对局）点进来时能给出头像，
    // 详情接口无权访问（is_shield）时不至于只剩占位（V26）。无入口头像的入口传 null。
    var detailTarget by remember { mutableStateOf<PlayerDetailTarget?>(null) }
    var aboutOpen by remember { mutableStateOf(false) }
    // 玩家信息弹窗挂在 NavHost 外（拿不到 navController）⇒ 点角色时先写请求，由 NavHost 内的
    // LaunchedEffect 消费并导航；导航后立刻清空，同一角色可反复点。
    var cardDetailRequest by remember { mutableStateOf<Long?>(null) }
    val toastController = remember { ToastController() }
    val tabMemory = remember { TabMemory() }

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
        queryOpen = false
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
        // 切账号会整棵导航树重建，停在「我的」二级页时切账户被无声弹回一级页。
        // 好处是各页 ViewModel 随账号一起作废、不带上一账户状态；代价是导航位置丢失。
        // 想保住位置需把 key 收窄到 server，并给各页 ViewModel 加账号归属判定 —— 影响所有 tab。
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
            // 玩家弹窗点角色 → 卡牌详情（弹窗在 NavHost 外，只能靠上面那个请求状态穿进来）
            LaunchedEffect(cardDetailRequest) {
                cardDetailRequest?.let { contentId ->
                    cardDetailRequest = null
                    navController.navigate(cardDetailRoute(contentId))
                }
            }
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = backStackEntry?.destination?.route
            // 一级段：底部导航/Rail 的选中态按一级段（substringBefore('/')）归属到所属 tab
            val baseRoute = currentRoute?.substringBefore('/')
            // 二级标题按**完整 route** 命中（V36/2）：命中即出二级标题 + 返回箭头，页面不自绘标题行。
            // V39-G2：用户要求详情页顶栏主标题改成固定「卡组详情」、牌组名下沉到页内小标题
            // （MyDecksPage 动作行），deckDetailTitle 的「标题来源」语义退役，只留「是否牌组详情页」判定。
            // 牌组名仍随路由传入（导航参数不动，页内取数与深链兼容）。
            val isDeckDetailPage = currentRoute == ROUTE_MY_DECK_DETAIL
            val subpageTitleRes = when {
                isDeckDetailPage -> Res.string.my_deck_detail_title
                else -> MY_SUBPAGE_TITLES[currentRoute]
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
            LaunchedEffect(baseRoute) {
                if (baseRoute != null && destinations.any { it.route == baseRoute }) {
                    tabMemory.route = baseRoute
                }
            }

            BoxWithConstraints {
                val useRail = maxWidth >= RAIL_BREAKPOINT
                // 桌面关掉 NavHost 默认的 700ms 交叉淡入：软件渲染下旧页会以半透明残影停留 1–3s。
                // 平板/手机仍保留短淡入，避免影响移动端观感。
                val desktop = LocalPlatform.current.isDesktop
                // 再次点击当前 tab：弹回该 tab 的根页，而不是把上次停留的二级页恢复出来。
                val onTabClick: (String) -> Unit = { route ->
                    if (baseRoute == route) {
                        navController.popBackStack(route, inclusive = false)
                    } else {
                        navController.navigateToTab(route)
                    }
                }

                Scaffold(
                    topBar = {
                        // V35：顶栏不再展示个人 ID（账户按钮与菜单已迁入「我的」页 —— 用户拍板：
                        // 有了「我的」页后底部导航一步可达，顶栏再挂账户名是冗余；
                        // 账户管理（列表/切换/添加/登出）见 MyRoute 分区①）。
                        TopAppBar(
                            title = {
                                val tabLabel = destinations.firstOrNull { dest -> dest.route == baseRoute }
                                    ?.let { dest -> stringResource(dest.labelRes) }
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
                                IconButton(onClick = { queryOpen = true }) {
                                    Icon(Icons.Outlined.PersonSearch, contentDescription = stringResource(Res.string.query_title))
                                }
                                IconButton(onClick = { aboutOpen = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = stringResource(Res.string.cd_about))
                                }
                            },
                        )
                    },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar {
                                destinations.forEach { dest ->
                                    NavigationBarItem(
                                        selected = baseRoute == dest.route,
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
                                            this.selected = baseRoute == dest.route
                                        },
                                    )
                                }
                            }
                        }
                    },
                    snackbarHost = { ToastHost(toastController) },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .padding(innerPadding)
                            .fillMaxSize(),
                    ) {
                        if (useRail) {
                            NavigationRail(
                                modifier = Modifier
                                    .width(RAIL_WIDTH)
                                    .fillMaxHeight(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp, bottom = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Style,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                destinations.forEach { dest ->
                                    NavigationRailItem(
                                        selected = baseRoute == dest.route,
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
                                            this.selected = baseRoute == dest.route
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
                            modifier = Modifier.fillMaxSize().weight(1f),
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
                            // 「我的」页：四分区 + 账号管理；二级页为真实数据页（P2），列表→详情在页内切换。
                            // 二级页直接 navigate（不经 navigateToTab）：不进 tab 的 saveState 体系，
                            // 返回键逐级回退；底部导航选中态靠 baseRoute 保持「我的」高亮。
                            composable(ROUTE_MY) {
                                OpaqueScreen {
                                    MyRoute(
                                        container = container,
                                        onOpenDeck = { navController.navigate(ROUTE_MY_DECK) },
                                        onOpenCardBack = { navController.navigate(ROUTE_MY_CARDBACK) },
                                        onOpenFavorites = { navController.navigate(ROUTE_MY_FAVORITES) },
                                        onOpenChallenge = { navController.navigate(ROUTE_MY_CHALLENGE) },
                                        onOpenDeckBuilder = { navController.navigate(ROUTE_MY_DECK_BUILDER) },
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
                            composable(ROUTE_MY_FAVORITES) {
                                OpaqueScreen { MyFavoritesPage(container = container) }
                            }
                            composable(ROUTE_MY_CHALLENGE) {
                                OpaqueScreen {
                                    MyChallengePage(
                                        container = container,
                                        // 荣誉角色卡面点击 → 卡牌详情；按其他入口口径读本次启动记忆，冷启动标准页
                                        onOpenCard = { contentId ->
                                            navController.navigate(cardDetailRoute(contentId))
                                        },
                                        // 参赛卡组整卡点击 → 只读组牌器；参数带旬 id / 名称 + deck_list 下标
                                        onOpenDeck = { scheduleId, deckIndex, scheduleName ->
                                            navController.navigate(
                                                challengeDeckRoute(scheduleId, deckIndex, scheduleName),
                                            )
                                        },
                                    )
                                }
                            }
                            // 组牌器（V57）：点卡面详情上抛图鉴 contentId ⇒ 普通 push 到卡牌详情，
                            // 组牌器连同草稿留在返回栈（草稿在 ViewModel + 本地草稿存储里，返回不丢）。
                            // V59：导出卡组图复用主壳的 showExportResult（Snackbar + 「查看」→ 相册）。
                            composable(ROUTE_MY_DECK_BUILDER) {
                                OpaqueScreen {
                                    DeckBuilderRoute(
                                        container = container,
                                        onOpenCard = { contentId ->
                                            // 组牌器进详情：冷启动首开标准页，之后按本次启动最后停留页；
                                            // 详情页内部读 CardDetailTabMemory，这里不预写页号。
                                            navController.navigate(cardDetailRoute(contentId))
                                        },
                                        onShowExportResult = showExportResult,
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

        if (queryOpen) {
            PlayerQueryDialog(
                onSubmit = { uid ->
                    queryOpen = false
                    // 手输 UID：没有列表入口可给头像，兜底传 null（沿用占位）
                    detailTarget = PlayerDetailTarget(uid)
                },
                onClose = { queryOpen = false },
            )
        }
        PlayerDetailDialog(
            container = container,
            target = detailTarget,
            onClose = { detailTarget = null },
            onOpenCard = { contentId -> cardDetailRequest = contentId },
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
