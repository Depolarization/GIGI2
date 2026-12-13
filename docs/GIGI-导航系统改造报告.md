# GIGI 导航系统改造报告：功能域、详情承载与测试矩阵

日期：2026-12-13  
状态：施工前审查与设计稿（2026-12-13）；施工回执与差异见文末附录 A（2026-12-14）  
基线：`main` / `8ffadcc fix(desktop): 移除我的刷新入口并修页面残影与 hover`  
范围：`shared/src/jvmSharedMain/.../ui/navigation/GigiNavHost.kt` 及首页、排行榜、统计、图鉴、我的、卡组详情、组牌器、胜冠之试相关页面。  
边界：正文定义目标导航模型、功能交互契约、测试矩阵和迁移顺序；实际落地以附录 A 为准，避免把施工前模型误当现状。

> **施工回执（2026-12-14）**：第 1–3 章的“现状/目标图”是施工前模型，已由 `feature/nav-records-profile-v2`（基线 `4ab1da0` + 自检修补）取代。最终模型为 5 底栏（首页/排行/统计/图鉴/记录）、记录页内嵌胜冠/收藏双 Tab、账户页由右上角账号图标进入、组牌器独立全屏。报告中的交互原则仍适用；具体差异、已完成项和未闭环项见附录 A。

---

## 0. 摘要

当前 GIGI 的导航问题，不是“嵌套图太深”，而是三件事叠加：

1. **13 个目的地全部平铺在同一个 `NavHost`**，没有真正的 `navigation { }` 嵌套图；所谓层级由 `"my/..."`、`"cardwiki/..."` 字符串前缀模拟。
2. **卡牌详情挂在 `cardwiki` 命名空间下**，却被首页、排行榜、统计、图鉴、我的卡组、组牌器、胜冠共同复用，导致 Tab 归属错乱。
3. **“我的”承担了过多语义**：它既是个人中心，又是卡组、组牌器、卡背、收藏、胜冠的容器；其中组牌器和胜冠本质上是功能页，不是“我的首页”的子页。

本次建议的核心不是“再加一层路由”，而是把导航拆成两个正交维度：

- **目的地轴**：用户当前在哪个任务域、哪个功能页；
- **承载轴**：卡牌详情/玩家详情以什么形态出现（全页、侧栏 Inspector、临时 Overlay）。

推荐的最终形态：

- 保留 5 个一级 Tab；
- 每个 Tab 一张 nested graph；
- `MyGraph` 明确承载个人资产、记录和工具；
- `CardDetail` 成为跨域的 **共享参考层**，不再属于卡牌图鉴；
- 组牌器里的卡牌详情默认是 **就地 Inspector/Overlay**，不是跳去图鉴 Tab；
- “去图鉴里浏览”是另一个显式动作，和“查看这张牌”分开；
- `PlayerDetail` 保持全局 Dialog，卡牌详情从角色胶囊进入；
- 桌面端的常驻 dock/侧栏是 **页面布局**，不是导航层级。

本轮不施工。下面给出可直接用于后续派单的交互矩阵和测试矩阵。

---

## 1. 现状审计

### 1.1 真实的图结构

`GigiNavHost.kt` 当前只有平级 `composable`，没有 `navigation` 嵌套：

| 类别 | 目的地 |
|---|---|
| 一级 Tab | `home`、`rank`、`cardstats`、`cardwiki`、`my` |
| 我的域内页 | `my/deck`、`my/deck/{deck_index}`、`my/cardback`、`my/favorites`、`my/challenge`、`my/deckbuilder`、`my/challenge/deck/{schedule_id}/{deck_index}` |
| 共享/图鉴详情 | `cardwiki/detail/{content_id}?initial_tab={initial_tab}` |

Tab 归属逻辑：

```kotlin
val baseRoute = currentRoute?.substringBefore('/')
```

即：路由字符串的第一段就是“所属 Tab”。标题和返回箭头则靠 `MY_SUBPAGE_TITLES` 这张 catch-all 表，里面甚至包含 `ROUTE_CARD_DETAIL`。

这带来一个关键事实：**当前没有真正的父子图，只有“平铺图 + 前缀命名”。** 所谓“组牌器嵌套在胜冠下面”“卡牌详情嵌套在图鉴下面”，在 NavGraph 结构上并不存在；它是路由前缀和页面跳转顺序造成的视觉/语义错觉。

### 1.2 当前卡牌详情的入口链

| 入口 | 当前动作 | 当前目标 | 实际结果 |
|---|---|---|---|
| 卡牌图鉴 | 点卡片 | `cardwiki/detail/{id}?initial_tab=0/1` | Tab 高亮图鉴；自巧筛选强制自巧页 |
| 卡牌统计 | 点角色行/行动行/玩家信息角色 | `cardwiki/detail/{id}` | Tab 从统计跳到图鉴 |
| 我的卡组详情 | 点角色牌/行动牌卡面 | `cardwiki/detail/{id}` | Tab 从我的跳到图鉴 |
| 组牌器卡池 | 长按/右键“查看详情” | `cardwiki/detail/{id}` | Tab 从我的跳到图鉴；组牌器留在返回栈 |
| 组牌器抽屉 | 长按/右键“查看详情” | `cardwiki/detail/{id}` | 同上 |
| 胜冠荣誉角色 | 点角色卡面 | `cardwiki/detail/{id}` | Tab 从我的跳到图鉴 |
| 胜冠参赛卡组 | 只读组牌器里点卡 | `cardwiki/detail/{id}` | Tab 从我的跳到图鉴 |
| 首页/排行榜 | 点玩家 → 玩家弹窗 → 角色胶囊 | 先关弹窗，再 `cardwiki/detail/{id}` | Tab 从首页/排行榜跳到图鉴 |
| 顶栏玩家查询 | 输入 UID → 玩家弹窗 → 角色胶囊 | 同上 | 从当前 Tab 跳到图鉴 |

当前所有入口共用同一个 `CardDetailTabMemory`（进程级单例）：非图鉴入口传 `initial_tab=-1`，详情页读“本次启动最后停留页”。这使图鉴的“自巧筛选”会泄漏到其他入口。

### 1.3 问题清单

| 优先级 | 问题 | 证据 | 影响 |
|---|---|---|---|
| **P0** | 卡牌详情抢走 Tab 归属 | `ROUTE_CARD_DETAIL = "cardwiki/detail/..."`；`baseRoute` 取第一段；`NavigationBarItem.selected = baseRoute == dest.route` | 从统计、我的、组牌器、胜冠进入详情，底栏/侧栏都错误高亮“卡牌图鉴” |
| **P0** | 卡牌详情的初始页与图鉴筛选绑定 | `CardWikiRoute` 传 `autoMode`；`CardDetailScreen.initialPage`；`CardDetailTabMemory` 全局单例 | 图鉴的“自巧筛选”泄漏到统计/组牌器；非图鉴入口的页签行为不可解释 |
| **P1** | 上一轮 `onTabClick` 只修了同 Tab 再点 | `if (baseRoute == route) popBackStack(...)` | 从共享详情点“我的”时 `baseRoute=cardwiki`，不会 pop，而会 `restoreState` 恢复 My 上次的组牌器，不是 My 根 |
| **P1** | `MY_SUBPAGE_TITLES` 语义失真 | 表里同时有 `my/deck`、`my/challenge`、`my/deckbuilder` 和 `cardwiki/detail` | 标题/返回靠一张 catch-all 表；新增共享页容易漏；名称叫 My，实际不是 My 的页也在里面 |
| **P1** | “我的”成为万能命名空间 | `MyRoute` 同时放账户、我的卡组、组牌器、卡背、收藏、胜冠 | “我的”做个人中心合理，但路由上把工具页当成 My 的子页，导致返回栈和 Tab 语义混乱 |
| **P1** | 组牌器的详情入口不可发现 | 卡池详情只在长按/右键菜单；手机没有常驻 info 入口 | 用户把“查卡详情辅助组牌”当常见操作，但当前是隐藏手势 |
| **P1** | 两个“查看牌组”入口/两套观感 | `my/deck/{index}` → `MyDeckDetailPage`；`my/challenge/deck/...` → `ChallengeDeckRoute` → 只读 `DeckBuilderRoute` | 同一个“看牌组”概念有两个入口、两种形态；胜冠卡组看起来像胜冠子页，实际是组牌器只读态 |
| **P2** | `tabMemory` 只记第一段 | `TabMemory(var route: String)`；`LaunchedEffect(baseRoute)` 写回 | 切账号/服务器重建后只回 Tab 根，二级页丢失；注释里也承认这是已知取舍 |
| **P2** | 字符串路由 + 手写参数编码 | `cardDetailRoute`、`deckDetailRoute`、`challengeDeckRoute` 手拼；`CardDetailEntryGateTest` 断言字符串 | 改路由容易破坏深链/测试；参数没有编译期保障 |

### 1.4 当前已经做对、应保留的部分

- **页面组件和导航回调分离**：`HomeRoute`、`RankRoute`、`CardWikiRoute`、`DeckBuilderRoute` 都是上抛 `onOpenCard`/`onOpenDeck`，页面本体不直接依赖 `NavController`。这是本次重构最大的有利条件。
- **`OpaqueScreen` 不透明底板**：解决桌面切页旧页透出的真实渲染问题，和导航模型无关，应继续保留。
- **`navigateToTab` 的 `saveState/restoreState`**：方向正确；换成 nested graph 后语义会更稳定。
- **`PlayerDetailDialog` 全局挂载**：玩家资料本来就是跨页面浮层，不需要变成路由；这也是“详情不一定是页面”的现成先例。
- **`CardBackDownloadSheet` 本地浮层**：卡背详情/下载是页面内临时层，不占路由；同样说明“详情承载”应该按功能决定。
- **胜冠桌面左旬栏、组牌器右侧牌组栏**：它们已经是页面布局状态，不是导航层级；后续不要把它们误建模成路由。

---

## 2. 设计原则

### 2.1 两个正交维度

后续所有导航决策，先问两个问题：

1. **目的地轴**：用户现在在哪个任务域/功能页？返回时应该回到哪里？
2. **承载轴**：这个详情是页面、侧栏 Inspector，还是临时 Overlay？

当前代码把这两个轴合并成了“详情也是某个 Tab 下的路由”，于是出现“看一张牌却把 Tab 切到图鉴”的怪现象。

### 2.2 四类 Surface

| Surface | 例子 | 是否进 NavHost | 是否改变 Tab | 返回语义 |
|---|---|---|---|---|
| **域级页面** | 首页、排行榜、统计、图鉴、我的 | 是 | 是（Tab 根） | 回上级/退出 |
| **功能页** | 我的卡组、卡组详情、组牌器、胜冠、参赛卡组 | 是 | 否（归属所属 Tab） | 回功能父页 |
| **参考层** | 卡牌详情、玩家详情 | 视承载而定 | 否（归属来源） | 关闭/返回来源 |
| **本地浮层** | 卡背下载、分享码、导入、清空确认、卡牌 Inspector | 否 | 否 | 关闭浮层 |

### 2.3 五条硬规则

1. **Tab 归属由元数据/图层级决定，不由路由第一段决定。** 不再用 `substringBefore('/')` 做业务判断。
2. **只有“返回、深链、Tab 状态恢复”需要区分的页面才进路由。** 页内 dock 选择、Inspector 开关、卡背下载 sheet 不进入路由。
3. **共享详情不拥有 Tab。** `CardDetail` 的 `ownerTab` 由来源决定；`CardWiki` 只是它的一个来源，不是宿主。
4. **同一份详情内容可以有多种承载。** 图鉴用全页，组牌器用 Inspector/Overlay，玩家资料用 Dialog；内容组件复用，导航契约按功能绑定。
5. **再次点击当前 Tab 回该 Tab 根。** 从任何深度（包括共享详情）都应成立，而不是只处理 `baseRoute == route`。

---

## 3. 目标导航层次

### 3.1 任务域划分

| 一级域 | Tab | 负责 | 不负责 |
|---|---|---|---|
| 首页 | 首页 | 近期对局、自己/对手入口 | 卡牌全集浏览 |
| 排行榜 | 排行榜 | 榜单、玩家入口 | 卡牌详情宿主 |
| 卡牌统计 | 统计 | 卡牌使用率/胜率 | 卡牌图鉴筛选 |
| 卡牌图鉴 | 图鉴 | 卡牌浏览、搜索、筛选 | 所有卡牌详情的归属 |
| 我的 | 我的 | 账户、个人资产、记录、工具 | 全局卡牌参考 |

跨域参考层：

- **CardDetail**：卡牌参考，可从任意域进入；不占一级 Tab。
- **PlayerDetail**：玩家资料，全局 Dialog；不占一级 Tab。

### 3.2 目标图

```text
RootNavHost
├─ MainGraph("main")
│  ├─ HomeGraph("home")
│  │  └─ Home
│  ├─ RankGraph("rank")
│  │  └─ Rank
│  ├─ CardStatsGraph("stats")
│  │  └─ CardStats
│  ├─ CardWikiGraph("wiki")
│  │  └─ CardWiki
│  └─ MyGraph("my")
│     ├─ MyHome("my/home")
│     ├─ MyDecks("my/decks")
│     ├─ MyDeckDetail("my/decks/{index}")
│     ├─ MyDeckBuilder("my/deckbuilder")
│     ├─ MyCardBacks("my/cardbacks")
│     ├─ MyFavorites("my/favorites")
│     ├─ MyChallenge("my/challenge")
│     └─ MyChallengeDeck("my/challenge/{scheduleId}/{deckIndex}")
└─ SharedGraph("shared")
   └─ CardDetail("shared/card/{contentId}?origin={origin}&section={section}")
```

说明：

- `PlayerDetail` 不进图，继续挂 Shell 层 Dialog。
- `CardDetail` 的 `Page` 形态进 `SharedGraph`；`Inspector/Overlay` 形态由功能页本地承载，不进图。
- `MyDeckDetail` 和 `MyChallengeDeck` 在 P1 可以先保留两个目的地；P2 再收敛为统一的 `DeckDetail(source=MY|CHALLENGE)` 契约，页面渲染器可以仍分两套。
- `MyChallenge` 内部的旬列表选择仍是页内状态，不新增“每个旬一个路由”。

### 3.3 目的地元数据

建议用一个单一元数据源替代 `MY_SUBPAGE_TITLES` 和 `baseRoute`：

```kotlin
enum class RootTab(val route: String) {
    Home("home"),
    Rank("rank"),
    Stats("stats"),
    Wiki("wiki"),
    My("my"),
}

enum class CardDetailMode {
    Page,       // 全页，进 SharedGraph
    Inspector,  // 桌面侧栏/面板内， 不进图
    Overlay,    // 手机全屏浮层/底部 sheet，不进图
}

data class AppDestination(
    val route: String,
    val rootTab: RootTab,
    val title: TitleSpec,
    val showBack: Boolean,
    val presentation: SurfaceKind,
)

data class CardDetailRequest(
    val contentId: Long,
    val origin: CardOrigin,
    val mode: CardDetailMode,
    val initialSection: CardSection?,
    val deckContext: DeckEditContext? = null,
)
```

`CardOrigin` 需要覆盖所有来源：`Home`、`Rank`、`Stats`、`Wiki`、`MyDecks`、`DeckBuilder`、`Challenge`、`PlayerDialog`。`origin` 只用于归属、返回和埋点，不参与卡牌数据请求。

### 3.4 Tab 与返回规则

| 场景 | 规则 |
|---|---|
| 普通功能页 | `rootTabOf(entry)` 来自图层级；底栏/Rail 高亮该 Tab |
| 共享 CardDetail | `rootTabOf(entry)` 读 `origin` 映射；图鉴只是其中一种 origin |
| 当前 Tab 再点 | `popBackStack(tabGraphRoute, inclusive = false)`，回 Tab 根 |
| 从共享详情点当前 Tab | 先弹共享详情，再回 Tab 根；不是 `restoreState` 恢复二级页 |
| 从共享详情点另一个 Tab | 弹共享详情，切目标 Tab；来源 Tab 的 back stack 保留 |
| 共享详情返回 | 回来源页面（如组牌器/卡组详情/统计），保留来源状态 |
| Tab 根返回 | 按平台退出/返回上一 Tab 的产品口径；不要回到另一个 Tab 的中间页 |

---

## 4. 功能交互矩阵

### 4.1 域级页面

| 功能 | 主任务 | 详情动作 | 承载方式 | Tab 归属 | 返回目标 | 必须保留的状态 |
|---|---|---|---|---|---|---|
| **首页** | 看近期对局、自己/对手 | 点自己/对手 → 玩家详情；角色胶囊 → 卡牌详情 | 玩家详情 Dialog；卡牌详情 Page | 首页 | 首页（弹窗先关） | 首页滚动、对局卡位置 |
| **排行榜** | 看榜单 | 点行 → 玩家详情；角色胶囊 → 卡牌详情 | Dialog；Page | 排行榜 | 排行榜 | 榜单 Tab、滚动 |
| **卡牌统计** | 看使用率/胜率 | 点行/玩家信息角色 → 卡牌详情 | Page | 统计 | 统计 | 统计 Tab、滚动、头部折叠 |
| **卡牌图鉴** | 浏览/搜索/筛选卡牌 | 点卡 → 卡牌详情 | Page | 图鉴 | 图鉴网格 | 分类、搜索、筛选、网格滚动 |
| **我的** | 账户/资产/记录入口 | 进入功能页，不直接开卡 | — | 我的 | 我的首页 | 摘要数据、滚动 |

### 4.2 我的功能页

| 功能 | 主任务 | 详情动作 | 承载方式 | Tab 归属 | 返回目标 | 必须保留的状态 |
|---|---|---|---|---|---|---|
| **我的卡组** | 管理牌组 | 列表 → 卡组详情 → 卡牌详情 | Page | 我的 | 卡组详情 | 列表滚动 |
| **卡组详情** | 查看/导出牌组 | 点角色/行动牌 → 卡牌详情 | Page | 我的 | 卡组详情 | 详情滚动、导出状态 |
| **组牌器** | 编辑牌组 | 点卡 → **卡牌参考**；另设“在图鉴中浏览” | 桌面 Inspector；手机 Overlay；Browse=切图鉴 Tab | 我的 | 组牌器原状态 | 草稿、撤销/重做、筛选、卡池/抽屉滚动、动作布局 |
| **胜冠之试** | 看旬战绩 | 旬切换页内；参赛卡组 → 只读组牌器；角色 → 卡牌详情 | Page | 我的 | 胜冠/参赛卡组 | 选中旬、战绩滚动 |
| **参赛卡组** | 只读复盘 | 点卡 → 卡牌参考 | Page/Inspector | 我的 | 参赛卡组 | 只读牌组滚动 |
| **卡背图鉴** | 管理卡背 | 点卡背 → 下载 sheet | 本地 Sheet | 我的 | 卡背图鉴 | 网格滚动 |
| **收藏对局** | 看收藏 | 当前无卡牌详情 | — | 我的 | 收藏对局 | 列表滚动 |
| **玩家详情** | 看玩家资料 | 角色胶囊 → 卡牌详情 | Dialog → Page | 来源 Tab | 来源页 | 来源 Tab、滚动 |

### 4.3 关键判断

- **卡牌图鉴不是所有卡牌详情的宿主。** 图鉴的职责是“浏览/发现”；从统计、组牌器、卡组详情看牌，属于“在当前任务里查参考”，不应该把用户带到图鉴域。
- **组牌器的卡牌详情是“参考层”，不是“离开组牌器”。** 用户在看效果时，草稿、卡池筛选、牌组面板都应该还在。
- **胜冠参赛卡组是“只读组牌器”，不是“胜冠的子页”。** 语义上它是 `DeckDetail(source=CHALLENGE)`；放在 MyChallenge 下可以，但路由和标题不要让它看起来像另一个胜冠面板。
- **`我的` 继续做个人中心是对的。** 不建议为了导航把组牌器/胜冠拆成第 6 个一级 Tab；问题在于路由归属，不是信息架构必须拆。

---

## 5. 组牌器 ↔ 卡牌详情：本次最关键的交互

### 5.1 当前行为的问题

当前组牌器卡池的点击是“加入/循环”，详情入口是长按或桌面右键“查看详情”。手机上没有可见入口，发现成本高；桌面虽然有右键，但也是隐藏操作。

一旦进入详情：

- 路由是 `cardwiki/detail/{id}`；
- 底栏高亮从“我的”跳到“卡牌图鉴”；
- 组牌器虽然留在返回栈，草稿不丢，但用户已经离开组牌器语境；
- 从详情返回后，Tab 又跳回“我的”，产生一次视觉跳变。

对于“看卡牌效果辅助组牌”这种高频操作，正确目标不是“跳去图鉴”，而是“在组牌器里打开一张牌参考”。

### 5.2 桌面交互（推荐）

**默认布局：右侧面板双态，而不是新增第三列。**

```text
┌──────────────┬──────────────────────────┐
│              │  当前牌组 / 卡牌详情       │
│   卡池        │  （同一块右侧面板切换）     │
│  搜索/筛选    │                          │
│  卡面网格     │  牌组列表                 │
│              │  或 卡牌详情               │
└──────────────┴──────────────────────────┘
```

- 右侧面板顶部提供 `当前牌组 | 卡牌详情` 双态切换；打开详情时面板切到详情，卡池仍然可见、可滚动、可继续点牌。
- 点卡池/抽屉里的“查看详情”：
  - 右侧面板切到详情；
  - 不 push 路由、不切换 Tab；
  - 底部/面板内的“加入牌组 / 移出牌组”直接操作当前草稿；
  - 再点另一张牌，详情在同一面板内替换，不增加返回栈。
- 关闭详情：右侧面板回到“当前牌组”，草稿、撤销/重做、牌组滚动位置不变。
- 宽屏（≥1440dp）可选三栏：卡池 / 当前牌组 / 卡牌详情；但**不建议作为默认**，因为 1463dp 下三栏会挤压卡池。
- 可见入口：
  - 桌面 hover 卡面时显示 info 图标；
  - 右键菜单保留“查看详情”；
  - 长按保留为快捷手势。

**为什么不是全页路由：** 组牌器的主任务是编辑，详情是辅助信息。全页路由会把“看效果”变成“离开任务”，而且返回栈每看一张牌就多一层。

### 5.3 手机交互（推荐）

**全屏 Overlay，而不是 NavHost 页面。**

- 点卡面 info 图标 / 长按“查看详情” → 在组牌器页面内打开全屏卡牌详情 Overlay；
- 底层组牌器保持组合状态，草稿、筛选、滚动、抽屉档位不丢；
- Overlay 内提供“加入牌组 / 移出牌组”；
- 系统返回优先级：
  1. 详情 Overlay 打开 → 关闭详情；
  2. 牌组抽屉展开 → 收起抽屉；
  3. 否则退出组牌器。
- 不切换 Tab；底栏仍高亮“我的”。

如果全屏 Overlay 的工程成本过高，退而求其次可以是 `SharedGraph` 的全页 CardDetail，`origin=DeckBuilder`、`ownerTab=My`，返回回到组牌器；但这样“在详情里直接加牌”需要额外共享草稿状态，体验不如 Overlay。**推荐 Overlay 作为目标形态。**

### 5.4 “去图鉴里浏览”是另一个动作

用户有时不是要看当前这张牌，而是想进图鉴搜索/筛选找牌。这和“查看详情”是两种意图，应显式分开：

| 意图 | 动作 | 结果 |
|---|---|---|
| **查看这张牌** | 卡面 info / 长按 / 右键“查看详情” | 就地 Inspector/Overlay；Tab 不变 |
| **去图鉴找牌** | 组牌器菜单/空态里的“在卡组图鉴中浏览” | 切到图鉴 Tab，可带搜索词/分类种子；组牌器栈由 `saveState` 保留 |

“去图鉴”是明确的跨域切换，允许 Tab 变化；但它是用户主动选择，不是点一张牌就被动跳走。

### 5.5 组牌器验收点

- 打开/关闭卡牌详情，草稿不变；
- 详情里加/减牌，右侧牌组计数即时更新；
- 连续查看 5 张牌，不产生 5 层返回栈（桌面 Inspector）；
- 手机返回键先关详情，再收抽屉，再退页面；
- 底栏始终高亮“我的”；
- 不出现 `cardwiki/detail` 路由；
- 卡池 hover/长按/右键三种入口都能打开同一详情。

---

## 6. 其他功能的具体关系

### 6.1 卡牌图鉴

- 卡牌详情是全页 `Page`，`origin=Wiki`，Tab 保持图鉴；
- 返回图鉴时保留分类、搜索、筛选、网格滚动；
- 图鉴的“自巧筛选”只决定本次详情初始页，不写入全局记忆；
- 用户从图鉴进入详情后切到统计，再回图鉴，应恢复图鉴栈，而不是恢复详情页；
- 图鉴不负责其他域的卡牌详情。

### 6.2 卡牌统计

- 卡牌详情是全页 `Page`，`origin=Stats`，Tab 保持统计；
- 返回统计时保留当前 Tab、滚动、头部折叠状态；
- 不使用 `CardDetailTabMemory`；非图鉴入口默认标准页；
- P2 可选：宽屏下统计列表 + 右侧卡牌 Inspector，便于对照数据；不是 P1 前置。

### 6.3 我的卡组 / 卡组详情

- 路径：`MyHome → MyDecks → MyDeckDetail → CardDetail`;
- `MyDeckDetail` 是 `MyDecks` 的子页，返回链正确；
- `CardDetail` 是参考页，`origin=MyDecks`，Tab 保持“我的”；
- 返回卡组详情时保留滚动；
- P2 可选：桌面做“左列表 + 右详情”的 master-detail，减少一次跳转；手机仍 push。

### 6.4 胜冠之试 / 参赛卡组

- `MyChallenge` 的旬选择是页内状态，不新增路由；
- 参赛卡组是 `ChallengeDeck` 路由，语义上是 `DeckDetail(source=CHALLENGE)`；
- 从参赛卡组看牌，`origin=Challenge`，Tab 保持“我的”；
- 参赛卡组是只读态，不出现“加入/移出”；
- 返回链：CardDetail → ChallengeDeck → MyChallenge（选中旬保持）。

### 6.5 玩家详情

- `PlayerDetail` 是 Shell 层全局 Dialog，不属于任何 Tab 图；
- 打开玩家详情时记录 `originTab`（Home/Rank/当前 Tab）；
- 角色胶囊 → 先关 Dialog，再打开 CardDetail；`ownerTab=originTab`；
- 返回 CardDetail 回到来源页面；默认不重新打开玩家弹窗；
- 如果未来需要“返回玩家详情”，应把 PlayerDetail 改成可栈式 Overlay，而不是把 CardDetail 挂到图鉴下。

### 6.6 卡背 / 收藏

- 卡背详情/下载继续用本地 `CardBackDownloadSheet`，不进路由；
- 收藏对局当前没有卡牌详情，不强行加；
- 这两页是“本地浮层/纯列表”的正面样板：不是所有详情都需要路由。

---

## 7. 返回、Tab 与状态契约

### 7.1 返回优先级

从高到低：

1. 本地 Dialog / Sheet / Inspector 打开 → 关闭浮层；
2. 手机卡牌详情 Overlay 打开 → 关闭 Overlay；
3. 共享 CardDetail 页面 → pop 回来源页面；
4. 功能页 → pop 回功能父页；
5. Tab 根 → 平台返回/退出。

### 7.2 Tab 再点

| 当前位置 | 点当前 Tab | 点另一个 Tab |
|---|---|---|
| Tab 根 | 无操作/回顶 | 切目标 Tab |
| 功能页 | 回 Tab 根 | 切目标 Tab，保存当前 Tab 栈 |
| 共享 CardDetail | 弹详情，回 Tab 根 | 弹详情，切目标 Tab；来源栈保存 |
| 桌面 Inspector | 关闭 Inspector，留在当前页 | 关闭 Inspector，切 Tab |

### 7.3 状态保留

| 状态 | 作用域 | 保留策略 |
|---|---|---|
| 图鉴分类/搜索/筛选/滚动 | 图鉴各页 | `rememberSaveable` + 返回栈 |
| 统计 Tab/滚动/头部折叠 | 统计页 | 返回栈 + 现有折叠状态 |
| 组牌器草稿/撤销重做 | `DeckBuilderViewModel` + 本地草稿 | 详情打开/关闭、Tab 切换都不丢 |
| 组牌器卡池筛选/滚动 | 组牌器页面 | 返回栈/组合状态 |
| 胜冠选中旬 | `rememberSaveable` | 从参赛卡组返回后保持 |
| 卡牌详情标准/自巧页 | 当前详情条目 | `rememberSaveable`；不写进程全局 |
| Tab back stack | 每张 nested graph | `saveState/restoreState` |
| 账户/服务器切换 | 全图重建 | 建议显式重置到 Tab 根；不要靠 `substringBefore` 猜 |

### 7.4 账户/服务器切换

当前 `key(server to sessionUid)` 会重建整棵导航树，二级页丢失。这是已登记的 N2 取舍。

建议把它变成显式产品口径：

- **推荐**：切账号/服务器 → 回当前 Tab 根；各页 ViewModel 随账号作废，避免串数据；
- 如果产品要求保留二级页，需要给各页 ViewModel 加账号归属判定，并把 key 收窄到 server；这是一项独立工程，不应在导航重构里顺手做。

---

## 8. 测试矩阵

工程当前没有 Robolectric/Compose UI 测试基建，测试以 **纯 JVM 契约测试 + 源码闸门 + 隔离桌面手工矩阵** 为主。下面的测试按这三层组织。

### 8.1 纯 JVM 导航契约测试

建议新增 `NavigationContractTest`，表驱动覆盖：

| ID | 用例 | 输入 | 期望 |
|---|---|---|---|
| N-01 | 来源 → Tab 映射 | Home/Rank/Stats/Wiki/MyDecks/DeckBuilder/Challenge/PlayerDialog | 分别得到 Home/Rank/Stats/Wiki/My/My/My/来源 Tab |
| N-02 | 图鉴自巧 | `origin=Wiki, section=Auto` | 初始页 Auto |
| N-03 | 图鉴标准 | `origin=Wiki, section=Standard` | 初始页 Standard |
| N-04 | 非图鉴入口 | `origin=Stats/DeckBuilder/MyDecks/Challenge` | 初始页 Standard，不读全局记忆 |
| N-05 | 无自巧卡 | `section=Auto, hasAuto=false` | 回落 Standard |
| N-06 | Tab 再点 | 当前在 `MyDeckDetail`，点 My | 目标 `MyHome` |
| N-07 | Tab 再点（共享详情） | 当前 `CardDetail(origin=My)`，点 My | 目标 `MyHome`，不是恢复 `MyDeckBuilder` |
| N-08 | 共享详情返回 | `CardDetail(origin=DeckBuilder)` | 目标 `MyDeckBuilder` |
| N-09 | 共享详情返回 | `CardDetail(origin=Wiki)` | 目标 `Wiki` 网格 |
| N-10 | 共享详情返回 | `CardDetail(origin=Stats)` | 目标 `Stats` |
| N-11 | 玩家弹窗来源 | `PlayerDetail(origin=Home)` → 角色 | `CardDetail(origin=Home)`，Tab Home |
| N-12 | 非法 origin | `origin=Unknown` | 明确 fallback（建议 Wiki 根或 Home 根），不得崩溃 |
| N-13 | 冷启动深链 | 直接打开 `shared/card/{id}?origin=DeckBuilder` | 有来源栈则回组牌器；无来源栈则回 My 根 |
| N-14 | 呈现映射 | `DeckBuilder + Inspect` | `Inspector`（桌面）/`Overlay`（手机），不进 SharedGraph |
| N-15 | 浏览图鉴 | `DeckBuilder + BrowseWiki(seed)` | 切 Wiki Tab，seed 应用一次后清除 |
| N-16 | 标题/返回 | 每个 AppDestination | title/showBack 来自元数据，不来自 catch-all 表 |

### 8.2 源码闸门

| ID | 闸门 | 断言 |
|---|---|---|
| G-01 | 不再用前缀判 Tab | `GigiNavHost.kt` 不含 `substringBefore('/')` 作为 Tab 归属逻辑 |
| G-02 | 五个 Tab 都是 nested graph | 存在 5 个 `navigation(`，且 `MyGraph` 包含功能页 |
| G-03 | 共享详情不再挂 wiki | `ROUTE_CARD_DETAIL` 不以 `cardwiki/` 开头；或只保留兼容 redirect |
| G-04 | 页面不手拼共享路由 | 屏幕文件不出现 `"cardwiki/detail"`、`"shared/card"` 字符串 |
| G-05 | 组牌器详情不走路由 | `DeckBuilderRoute` 使用本地 Inspector/Overlay host；不调用 `onOpenCard` 跳图鉴 |
| G-06 | `MY_SUBPAGE_TITLES` 退役 | 不存在 catch-all 标题表；标题来自 AppDestination |
| G-07 | Tab 再点用 rootTab | `onTabClick` 使用 `rootTabOf(entry)` 和 `tabGraphRoute`，不比较 `baseRoute` |
| G-08 | 每个目的地仍 OpaqueScreen | 共享详情/功能页都有不透明根 |
| G-09 | `CardDetailTabMemory` 退役或收窄 | 不存在跨入口全局读；如保留，仅 Wiki 内部使用 |
| G-10 | 组牌器有可见详情入口 | 卡面 hover info / 长按 / 右键至少两种；手机有可见 info 或菜单 |

### 8.3 隔离桌面手工矩阵（PIP）

必须在豆包虚拟桌面/PIP 执行，严禁主屏跑 GIGI 测试。  
注意：`M-04` 是手机 `!isDesktop` 分支，PIP 桌面环境不会进入该分支；必须另在 K30/模拟器验证，不能用 PIP 结果冒充移动端通过。

| ID | 场景 | 操作 | 期望 |
|---|---|---|---|
| M-01 | 组牌器桌面 Inspector | 1463×914，hover 卡面 → info → 查看详情 | 右侧面板切详情；Tab 仍“我的”；草稿不变 |
| M-02 | 组牌器加牌 | Inspector 内点“加入牌组” | 右侧牌组计数 +1；关闭后仍在组牌器 |
| M-03 | 组牌器连续查看 | 连续点 5 张不同卡 | 详情原地替换；无 5 层返回栈 |
| M-04* | 组牌器手机 Overlay | K30/模拟器，点卡详情 | 全屏 Overlay；返回先关详情；**不在 PIP 跑** |
| M-05 | 参赛卡组只读 | 胜冠 → 参赛卡组 → 卡详情 | 详情无加入/移出；Tab 仍“我的” |
| M-06 | 图鉴自巧 | 图鉴自巧筛选 → 点卡 | 详情初始自巧页；返回筛选/滚动保留 |
| M-07 | 统计详情 | 统计行 → 卡详情 → 返回 | Tab 仍统计；Tab/滚动保留 |
| M-08 | 我的卡组链 | 我的 → 卡组 → 详情 → 卡详情 → 返回 | 逐级回卡组详情/列表；Tab 仍我的 |
| M-09 | 玩家弹窗链 | 首页/排行 → 玩家 → 角色 → 卡详情 → 返回 | 回来源页；Tab 不变；弹窗不复活 |
| M-10 | Tab 再点 | 任意二级/共享详情点当前 Tab | 回 Tab 根，不是恢复二级页 |
| M-11 | 切换 Tab 再回来 | 组牌器 → 图鉴 → 我的 | 组牌器草稿/筛选仍在；详情按策略关闭 |
| M-12 | 最小窗 | 1010×630 | 自动底部 5 Tab；组牌器详情不溢出 |
| M-13 | 5 种 DPI | 1.0/1.25/1.5/1.75/2.0 | 详情/Inspector 不裁切，Tab 正确 |
| M-14 | 浅色主题 | `AppsUseLightTheme=1` | 详情/浮层对比度正常；测试后恢复 0 |
| M-15 | 残影 | 组牌器 ↔ 详情 ↔ 图鉴快速切换 | 无旧页半透明残影；OpaqueScreen 仍有效 |

### 8.4 回归

- `:shared:desktopTest` 全绿；
- `:app:testDebugUnitTest` 全绿；
- `:app:assembleDebug` 通过；
- `:desktop:verifyGreenZip` 通过；
- `DesktopShellGateTest` / `DesktopInteractionGateTest` 更新后仍全绿；
- 原 `CardDetailEntryGateTest` 的字符串断言改为路由契约测试，不保留 `cardwiki/detail` 源码锁；
- 产物复检按 `cmp-windows-green-build` skill 的四连执行。

---

## 9. 施工分期

### P0：导航契约与共享详情（低风险，收益最大）

- 引入 `RootTab` / `AppDestination` / `CardOrigin` / `CardDetailMode` / `CardDetailRequest`；
- `CardDetail` 移出 `cardwiki` 命名空间，进入 `SharedGraph` 或按模式本地承载；
- 所有入口改为统一 intent，不再手拼 `cardDetailRoute`；
- `onTabClick` 改用 `rootTabOf(entry)`；
- 保留现有 5 Tab 平铺结构也可以先做 P0；nested graph 可在 P1 接上；
- 补 N-01~N-15 纯 JVM 测试。

**验收**：从任意入口打开卡牌详情，Tab 不跳图鉴；返回回来源；当前 Tab 再点回根。

### P1：五张 nested graph + 功能页语义 + 组牌器 Inspector

- 5 个 Tab 改为 nested graph；
- `MyGraph` 承载 `MyHome/MyDecks/MyDeckDetail/MyDeckBuilder/MyCardBacks/MyFavorites/MyChallenge/MyChallengeDeck`；
- 删除 `MY_SUBPAGE_TITLES`，标题/返回进目的地元数据；
- `TabMemory` 存 `RootTab`，不存 route 字符串；
- 组牌器实现桌面 Inspector / 手机 Overlay；
- 组牌器加“去图鉴中浏览”显式动作；
- 补 G-01~G-10 源码闸门；
- PIP 跑 M-01~M-03、M-05~M-15；M-04 在 K30/模拟器单独跑。

**验收**：组牌器查详情不离开组牌器；图鉴/统计/我的卡组/胜冠的卡详情归属正确；Tab 再点和返回链稳定。

### P2：牌组详情收敛与桌面 master-detail

- 把 `MyDeckDetail` / `ChallengeDeck` 收敛为 `DeckDetail(source=MY|CHALLENGE)` 路由契约，UI 可保留两套渲染器；
- 桌面端“我的卡组”做左列表 + 右详情；统计可评估右侧 Inspector；
- 类型安全路由（`@Serializable` typed routes）在 JetBrains navigation-compose 2.9.x 上验证后接入；
- 图鉴 browse seed、跨 Tab 搜索词等体验优化。

### 不建议的做法

- **不建议每个 Tab 各起一个 `NavHost`/`NavController`**：跨 Tab 共享详情和状态恢复更复杂。
- **不建议把组牌器/胜冠拆成第 6 个一级 Tab**：移动端 5 个已是上限；会挤压其他入口。
- **不建议在每个 Tab 图里复制一份 `CardDetail`**：路由、ViewModel、测试都会重复。
- **不建议继续在 `substringBefore('/')` 上增加前缀规则**：当前问题正是前缀被当成业务层级。
- **不建议把组牌器的 Inspector 做成全页路由**：这会把“辅助信息”变成“离开任务”。

---

## 10. 需要产品确认的决策

以下建议均已给出推荐值，施工前只需确认，不需要重新设计：

1. **组牌器桌面详情形态**：推荐右侧面板双态 `当前牌组 | 卡牌详情`；≥1440dp 可选三栏，但不默认。
2. **组牌器手机详情形态**：推荐页面内全屏 Overlay，支持直接加/减牌；全页共享路由作为降级方案。
3. **卡牌详情页签记忆**：推荐移除进程级 `CardDetailTabMemory`；图鉴显式传 section，其他入口默认标准页；如需记忆，按 origin 分键，不跨入口。
4. **玩家详情返回**：推荐关闭 Dialog → 打开 CardDetail → 返回来源页；不重新打开玩家弹窗。
5. **账户/服务器切换**：推荐重置到当前 Tab 根，显式化当前 N2 取舍。
6. **牌组详情统一**：推荐先统一路由/元数据契约，UI 是否合并到 P2 再定。
7. **“去图鉴浏览”入口**：推荐 P2 增加显式动作，带搜索词/分类 seed；不作为卡牌点击的默认行为。

---

## 11. 验收清单

- [ ] 任意入口打开卡牌详情，底栏/Rail 高亮来源 Tab，不再跳“卡牌图鉴”。
- [ ] 组牌器打开卡牌详情，草稿、撤销/重做、筛选、滚动、牌组面板状态均不丢。
- [ ] 组牌器连续查看多张牌，不产生多层返回栈（桌面 Inspector）。
- [ ] 手机返回优先级：详情 → 抽屉 → 页面。
- [ ] 图鉴自巧筛选只影响图鉴来源的初始页，不影响统计/组牌器/卡组详情。
- [ ] 从任意功能页按当前 Tab，回 Tab 根；从共享详情按当前 Tab，也回 Tab 根。
- [ ] 卡牌详情返回来源页，来源页的 Tab/滚动/筛选保留。
- [ ] 玩家弹窗角色 → 卡详情 → 返回来源页，Tab 不变。
- [ ] 我的卡组、参赛卡组的返回链逐级正确。
- [ ] 胜冠旬选择仍是页内状态，不新增路由。
- [ ] 页面源码不出现 `cardwiki/detail` 等手拼共享路由。
- [ ] 5 个 Tab 均为 nested graph，标题/返回来自目的地元数据。
- [ ] 现有 OpaqueScreen、桌面过渡 None、DPI/浅色/最小窗/hover 回归通过。
- [ ] 桌面手工验证在隔离桌面/PIP 完成，未在主屏启动 GIGI；M-04 手机分支在 K30/模拟器单独验证。

---

## 12. 结论

当前导航的核心矛盾是：**把“详情承载”误当成了“Tab 层级”**。卡牌详情本身没有错，错的是它被固定在 `cardwiki` 命名空间下，导致所有来源都被解释成“图鉴的子页”。

目标模型可以一句话概括：

> **5 个任务域各管各的页面；卡牌/玩家详情是跨域参考层；组牌器的详情是就地 Inspector/Overlay，不是一次去图鉴的旅行。**

本轮只做审查与设计，未修改任何代码。后续施工建议按 P0 → P1 → P2 推进，先把 Tab 归属和组牌器详情闭环，再收敛牌组详情和桌面 master-detail。

---

## 附录 A. V-navigation-v2 施工回执（2026-12-14）

实际落地分支：`feature/nav-records-profile-v2`（`4ab1da0` + 自检修补，未合并 `main`）。

| 项 | 报告正文（施工前模型） | 施工版本 |
|---|---|---|
| 底栏 | 5 Tab：首页/排行/统计/图鉴/**我的** | 5 Tab：首页/排行/统计/图鉴/**记录**；账户页不占底栏 |
| 记录/我的 | 胜冠/收藏挂在 `my/...` 下 | `records` 独立任务域，页内 `TabRow` 承载“胜冠之试 / 收藏对局” |
| 账户入口 | 我的 Tab | 顶栏右上角 `AccountCircle` Material 图标 → `profile`；查询在其左侧且功能不动 |
| 组牌器 | `my/deckbuilder` | `deckbuilder` 独立全屏路由；桌面 Rail 顶部按钮、手机 FAB 进入 |
| 卡牌详情 | `cardwiki/detail/...` | `shared/card/{id}` 全屏跨域页，不再改 Tab 归属 |
| 图结构 | 每个 Tab 一张 nested graph | 仍为平铺 `NavHost` + `SHELL_TITLES` 完整 route 命中；nested graph 作为后续阶段，不是本次阻塞项 |
| 组牌器详情 | 就地 Inspector/Overlay | 本次仍为全屏卡详情；Inspector 留待 P2 |
| 桌面宽窗 | 统一 1200dp | 一级页 1200dp；账户页按设计稿 `680dp` 居中（设置型列表） |
| 手机 FAB | 所有手机页 | 首页/排行/统计/图鉴有；**记录页不出 FAB**（避免与旬列表 `BottomSheet` dock 叠成双层底栏） |
| 记录页页签 | — | `TabRow`（与 Rank/Wiki 同款 secondary indicator），非 `PrimaryTabRow`；`SaveableStateHolder` 保留两子页状态 |
| 账户切换 | 重建后回 Tab 根页 | `ShellMemory` 把 `profile` 原路恢复；资产二级页仍需先回账户页再切 |
| 测试 | 报告第 8 章矩阵 | `:shared:desktopTest` 779 + `:app:testDebugUnitTest` 538 = **1317 / 0 fail**；含 3 条 `NavV2ConsistencyGateTest` 源码闸门 |

未闭环：隔离桌面（PIP）受控真窗目视仍缺当前版本的记录页/FAB/680dp 账户页证据；按约束未在主屏补跑。K30 装包仍受 MIUI 确认限制。合并 `main` 需用户目视拍板。
