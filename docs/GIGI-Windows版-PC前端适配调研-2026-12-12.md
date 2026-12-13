# GIGI Windows 版 · PC 前端适配深度调研（2026-12-12）

> 本轮只做源码与既有证据复核，**未施工、未改业务/测试/打包代码**，报告外不产生实现 diff。
> 红线：不新建桌面第二套 UI，保持 `shared/` 同构双端；所有桌面专属行为由 `LocalPlatform.isDesktop` 门控，Android 观感一像素不改。
> 证据口径：「源码」= 仓库内 `.kt` / `.xml` 可复核位置；「图片证据」= `.task/evidence/` 实测像素；「静态推断」= 由代码路径推导、未运行期验证；「待受控真窗复验」= 必须在干净机真实窗口里目视确认。
> **2026-12-12 修订**：按用户 7 条决策回执（D1–D7）更新，并新增两条事实更正与三个决策点（D8–D10）。仍为纯文档轮，业务/测试/打包代码零改动。
> **2026-12-13 后续变更**：真窗反馈后，D3“不做侧栏”只继续适用于导入/分享码/筛选等弹层；组牌器与胜冠之试的桌面主结构已改为常驻侧栏（组牌器右侧当前牌组、胜冠左侧旬列表），手机仍保留底部 `BottomSheetScaffold`。本文 D3/P4-06 保留为历史决策，施工以最新代码与 `cmp-windows-green-build` 案例档案为准。

---

## 决策回执（2026-12-12）

| 决策 | 用户决定 | 报告处理 | 施工项 |
| --- | --- | --- | --- |
| D1 长图 18965px | 不改渲染，接受 1080 单栏（「渲染方案尽可能不动」） | 保留 P4-02 为「已决定不改」；加事实更正 A（现状是单栏，非双栏）；新增 D10 | 无（除非 D10 另批） |
| D2 卡组图品牌行 | **批准移除**（两端对齐，Android 无此行） | P4-17 改「已批准修复」；加事实更正 B（当前确实存在） | **S2** |
| D3 Sheet 侧栏化 | **不做侧栏**，只补宽高/滚动兜底（导入/分享码/筛选三处） | P4-05/P4-06 定稿为「兜底、不改结构」 | **S3** |
| D4 卡面最大宽度 | 批准「宽窗增列不拉宽 + 任何情况下不拉伸」；上限值另议 | P4-09 改「已批准修复」；具体数值提升为 D8，160dp 起评 | **S4** |
| D5 公告/更新 Markdown | **不支持渲染、也不写清洗代码**，改为发布纪律（清单/公告/Release notes 永不写 Markdown 标记） | P4-12 改「已决定不改（代码）」+ 新增文案规范条目 | **S7**（只改文档） |
| D6 更新/代理 | 不批应用内代理页；**批准**下载 ZIP→校验 sha256→退出后覆盖解压到旧版目录 | P4-16 保留文档口径；新增 S6 与 D9（失败回滚） | **S6** |
| D7 残留清理 | 批准清 39 个 `p0_*` 三语键 + `CardStatsRoute.kt:54` 未用 import | P4-18/P4-19 改「已批准清理」；本轮只保证提交后工作树干净 | **S5** |

---

## 事实更正（2026-12-12，两条前提与现状不一致）

### A. 「桌面长行动牌导出已是双栏」——不成立，当前输出是**单栏**

结论：**双栏只是代码分支，不是当前产物**。`real-action.png`（1080×18965）与 96 行合成探针共同证明运行时退回了单栏。

算式（常量全部来自 `TableLayoutModel.kt:91-138`，逐项相加）：

| 组成 | 数值（px） | 出处 |
| --- | --- | --- |
| 页眉块 `computeHeaderBlockHeight`（40+5+40+10 +25+25 +45+13+8 +25+4） | 240 | `TableLayoutModel.kt:243-248`；单测与 `probe.log geom(…)=headerBlock=240` 一致 |
| 标题带 + 下间距 | 80 + 30 | `BANNER_HEIGHT_PX`/`BANNER_BOTTOM_MARGIN_PX`（129-130） |
| 表格上下边框 | 2 + 2 | `TABLE_BORDER_PX`（84） |
| 表头行 | 50 | `HEADER_HEIGHT_PX`（76） |
| 页脚（上间距 + 行高 + 下间距） | 67 + 22 + 22 = 111 | 136-138 |
| **固定部分合计** | **515** | 上式相加 |

- 实测高 18965 − 515 = 18450 = **369 × 50**（`ROW_HEIGHT_PX = 50`，即行高 50px）⇒ 单栏 369 行。
- 若真双栏：ceil(369/2)=185 行 ⇒ 515 + 185×50 = **9765px**，与 18965 差近一倍 ⇒ 现有图片只能解释为单栏。
- 交叉验算：合成 96 行图实测 5315 = 515 + 96×50，固定部分 515 被独立复核；同一 `probe.log` 给出 `desktopColsPerBand=1`。
- 为什么有双栏代码仍不出双栏：`StatsExportSpec.kt:26` 行动牌阈值 60 只决定「尝试双栏」；`TableLayoutModel.kt:314-325` 还要过两道闸——半宽 506 ≥ `MIN_TWO_COLUMN_BAND_PX`(300) ✓，以及 `overflowingCellCount(..., halfScaled) <= tolerable`，其中 `tolerable = rows*columns/20` 恰为**单元格总数的 5%**（`TableLayoutModel.kt:317`）。该判据等价于「溢出率 ≤5%」，分子与分母随行数同比例放大 ⇒ **与行数无关**：96 行样本（容忍 24 格）已退回单栏，369 行（容忍 92 格）按同一比例同样退回。此为静态推断，且与 18965px 的实测高度互证。
- 写作口径：**「双栏是代码分支，不是当前输出」**。若确需真正双栏，需放宽容忍度或改压缩策略，属另一次改动 ⇒ 见 D10（默认不排期）。

### B. 「卡组图当前无品牌行信息」——不成立，当前**存在**品牌行

- 赋值点：`shared/src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopDeckExport.kt:141` 显式写 `footerBrandLine = "GIGI $versionBrand · ${DeckExportTexts.Chinese.brand} · $dateText"`；
- 模型与几何：`DeckImageModel.kt:117-118`（字段，注释即「桌面临加」）、`271-275`（`hasBrand` 分支、分隔线与基线、高度按品牌行加高）；
- 渲染：`deck/DeckImage.kt:225,235-238` 真画这行；
- 图片证据：`real-deck-export.png`（1080×1965）底部可见「GIGI 1.0.5（6） · 七圣召唤 · 2026-12-12」；
- 测试亦锁死其存在：`DeckImageTest.kt:136-147` 断言 `brandDrawn` 且桌面版比无品牌版更高。
- 因此按用户决定**移除**该项，而不是「本来就没有、无需处理」。连带改动：`DeckExportSpec.kt:42,63` 传参、`DeckImageTest.kt:71,141-146` 断言、页脚高度回退路径（`DeckImageModel.kt:275`）需复测 ⇒ 施工项 **S2**。

---

## 0. 结论摘要

- **可上线风险**：基线功能链路（五 tab、登录、组牌、图鉴、统计、导出、更新探针）在源码层同构双端，桌面壳装配、单实例、窗口裁剪、内容限宽（1200dp）均已有实现与闸门测试。当前 **1 个 P0**：统计长图页眉徽章与右上角日期在真实账户数据下发生文字叠压（图片证据已见），属导出图可见缺陷 ⇒ 已列入施工项 **S1**。
- **两条事实更正（先看这里）**：①「桌面长行动牌导出已是双栏」不成立——双栏只是代码分支，`real-action.png` 1080×18965 = 515 + 369×50 证明当前输出是**单栏**；②「卡组图无品牌行」不成立——`DesktopDeckExport.kt:141` 显式赋值、`real-deck-export.png` 底部可见。两条均附算式与证据路径，见「事实更正」。
- **已定稿方向（D1–D7）**：长图不改渲染（接受 1080 单栏）；卡组图移除品牌行；Sheet 不做侧栏只补兜底；卡面宽窗增列不拉宽且任何情况不拉伸；公告/更新只用纯文本（发布纪律，不写清洗代码）；更新做「下载 ZIP→校验 sha256→退出后覆盖解压」；清理 39 个 `p0_*` 键与 1 处未用 import。
- **优先改造项（施工序）**：S1 长图页眉碰撞（P0）→ S2 品牌行移除 / S5 残留清理 → S3 弹层兜底 → S4 卡面上限 → S6 退出后覆盖解压 → S7 发布流程文案纪律 / S8 DPI 与窗型验证矩阵。全部见 §8。
- **本轮不施工边界**：不改统计/卡组导出模型；不删 `p0_*` 键（留给 S5）；不新增功能；不把「待确认」写成用户已接受；不伪造 release 链接/hash。

---

## 1. 基线事实

### 1.1 模块与红线

- 代码分区：`commonMain`（expect/静态文案）、`jvmSharedMain`（双端共享 VM/UI/导出模型）、`desktopMain`（桌面平台实现/桌面导出）、`androidMain`（Android 平台实现）、`jvmSharedTest`/`desktopTest`（离屏单测）。
- 栈：Compose Multiplatform 1.8.2、Kotlin 2.1.21、kotlinx-coroutines 1.10.2、Coil3 3.2.0（Android 走 `coil-gif`，桌面 GIF 走 `SkiaAnimatedGif`）。
- 双端同一份页面：桌面壳入口 `desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt`，根壳 `DesktopAppRoot` 在 `shared/src/desktopMain`；导航五目的地在 `shared/src/jvmSharedMain/.../ui/navigation/GigiNavHost.kt:218-224`（首页/排行榜/卡牌统计/卡牌图鉴/我的）。
- 版本唯一源：根 `version.properties`（`version.name=1.0.5`、`version.code=6`）；数据目录 `%APPDATA%\GIGI`（DPAPI）；图片另存 `%USERPROFILE%\Pictures\GIGI`。

### 1.2 窗口与网格现状（源码）

| 项 | 现状 | 位置 |
| --- | --- | --- |
| 默认窗口 | 1280×800；最小 960×640；工作区 0.9 系数裁剪，工作区取不到回退默认 | `shared/src/desktopMain/kotlin/com/gigi/tcg/desktop/WindowPlacement.kt:11-15,21-44`；`desktop/.../Main.kt:35-41,95` |
| 导航断点 | `RAIL_BREAKPOINT = 840.dp`（注意：不是 960）；≥840 用 80dp 竖 Rail，否则底部 NavigationBar | `GigiNavHost.kt:226,231,372,413-474` |
| 内容限宽 | 桌面且宽窗时内容夹到 `DESKTOP_CONTENT_MAX_WIDTH_DP=1200` 并水平居中；窄窗等价原样渲染 | `shared/.../ui/layout/AdaptiveLayout.kt:9`；`shared/.../ui/components/DesktopAdaptive.kt:121-136` |
| 列数纯函数 | `adaptiveColumns(availableWidthDp, minItemWidthDp, gapDp, maxColumns)`：NaN/0/负→1；`fit=floor((W+gap)/(min+gap))` 夹 [1,max] | `AdaptiveLayout.kt:22-36` |
| 图鉴网格 | 卡面 `7:12`；`minItemWidthDp=100`、`gap=8`、`maxColumns=8`；筛选下拉固定 150dp；搜索框 48dp | `cardwiki/CardWikiRoute.kt:104,106-107,114-115,118,126,509-515,542-546` |
| 组牌卡池 | 角色池 `min=62`、行动牌池 `min=50`、`max=10`；卡面 `160:275`（`CARD_FACE_ASPECT_RATIO=160/275`） | `deckbuilder/DeckPool.kt:141-147`；`commonMain/.../DeckCardVisuals.kt:10`；`DeckBuilderTiles.kt:140` |
| 组牌抽屉 | 行动牌固定 6 列；角色槽宽 68dp；抽屉 peek 96dp、顶圆角 28dp；正文 `weight(1f)+verticalScroll` | `deckbuilder/DeckDrawer.kt:87,90,103,119,167,201-205,462-469,562-623` |
| 胜冠 dock | 底部 `BottomSheetScaffold`；展开高 = 容器高 ×0.6 − 手柄；旬列表 `LazyColumn`，卡组 `LazyRow` | `my/MyChallengePage.kt:117,122,181,203,264,369` |
| 主题 | `darkTheme: Boolean = isSystemInDarkTheme()`，跟随系统，无应用内手动开关 | `commonMain/.../theme/Theme.kt:69-85` |

### 1.3 既有证据口径（本机实测像素，2026-12-12 复核）

| 证据文件 | 实测尺寸 | 备注 |
| --- | --- | --- |
| `.task/evidence/P2-1/real-action.png` | 1080×18965 | 真实账户行动牌长图；`18965 − 515 = 18450 = 369×50` ⇒ 单栏 369 行（像素与常量互证，非人工逐行点数） |
| `.task/evidence/P2-1/real-action-part0/1/2.png` | 1080×3200（各） | 首块顶部可见徽章/日期碰撞 |
| `.task/evidence/P2-1/real-char.png` | 1080×7115 | 真实账户角色牌长图 |
| `.task/evidence/P2-1/desktop-long-action.png` | 1080×5315 | 合成 96 行动牌；`probe.log`：`androidNatural=1169x2915, androidColsPerBand=2, desktopColsPerBand=1` |
| `.task/evidence/P2-1/desktop-long-char.png` | 1080×4115 | 合成 72 行角色牌，单栏 |
| `.task/evidence/P2-2/real-deck-export.png` | 1080×1965 | 卡组图；页脚品牌行可见 |
| `.task/evidence/P2-2/desktop-deck-full/long.png` | 1080×1965 | 卡组图合成对照 |

基线回归（P3-6 留档）：ZIP `GIGI-1.0.5-windows-x64.zip` = 69,270,549 B（66.1 MB），预算 94,371,840 B（90MB）；测试 1260/0（app 534 + shared 726）；随包 `LICENSE` 11,357 B、`NOTICE` 972 B；图标子集 57,315 B / 18 类；运行时 9 模块。

---

## 2. 问题清单表

严重度：**P0** 可见缺陷/阻断；**P1** 桌面习惯缺口或验证缺口，上线前宜排期；**P2** 范式残留/手感优化/残留清理，可择机处理。

状态：**已批准修复**（进施工清单 §8）/ **已批准清理** / **已决定不改**（含代码或不改结构）/ **待定**（未决策，本轮不动）。

| 编号 | 领域 | 严重度 | 状态 | 现状证据（文件:行） | 复现窗口/缩放 | 影响 | 候选方案 | 改造量 | 风险 | 依赖决策点 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| P4-01 | 长图导出 · 页眉碰撞 | **P0** | 已批准修复（S1） | `desktopMain/.../export/stats/StatsLongImage.kt:214-243,256-271`；图片 `real-action-part0.png` 顶部 | 真实账户 4 徽章、宽字号；任意 DPI（导出为离屏渲染，与屏幕缩放无关） | 第四枚「胜率 56.2%」胶囊与右上角日期「2026-12-12」同基线叠压，文字互相穿透 | ①按行记录徽章矩形（left/right/top/bottom），日期与所有矩形做相交判断，相交则下移到最低相交盒底+间距；②页眉右侧固定竖排 logo/日期，徽章流只占左侧剩余宽；③徽章文案/字号收敛或整行下移 | M | 页眉高度链 `computeHeaderBlockHeight` 需同步；窄画布徽章换行更多；需补「不相交」单测 | 无（缺陷修复） |
| P4-02 | 长图导出 · 超高单栏 | P1 | 已决定不改（D1；真双栏见 D10） | `cardstats/StatsExportSpec.kt:26,32,35-36`；`TableLayoutModel.kt:277,300-342`；`StatsLongImage.kt:503-512`；`real-action.png` 1080×18965 | 行动牌 >60 行桌面仍单栏；角色牌恒单栏；上限 32760px | 真实账户长图 18965px，载入/分享/查看都不便；Android 同场景双栏约 2915px（probe.log） | ①桌面长表按行数折双栏（复用 `computeFixedWidthTableLayout` 双栏退路）；②桌面单独出 750 宽；③维持定宽单栏，仅在 UI 提示行数过多 | M | 双栏半宽压列、ellipsize 比例 5% 容忍度；两端版式一致性测试 | D1 |
| P4-03 | 桌面交互 · hover 反馈 | P1 | 待定 | 全仓无 `pointerHover`/hover 高亮（`shared/src` 检索 0 命中）；卡片/行仅 `clickable` 涟漪：`DeckBuilderTiles.kt:63-71`、`CardStatsRoute.kt:974-975,1066` | 任意宽窗/100% 以上缩放 | 鼠标悬停卡面/行无高亮、无手型变化，桌面用户感知不到可点 | 可点卡片/行统一挂 `pointerHoverIcon` + 容器 hover 态背景（桌面门控，Android 不挂） | M | 涟漪与 hover 态叠加；暗色下 hover 色对比需过 `RankContrastTest` 类闸门 | 待立项（可与 S4 同批） |
| P4-04 | 图鉴 · 筛选横滚条 | P1 | 待定 | `cardwiki/CardWikiRoute.kt:375-390`（`horizontalScroll` Row + 固定 150dp 下拉） | 中宽/宽窗；下拉维度增多时 | 宽窗本可换行排布，现状仍需横向滑动找筛选维度；首屏可见维度少 | 宽窗改 `FlowRow` 自动换行；窄窗保留横滚；下拉宽度随内容/档位自适应 | S-M | 换行后行高变化；下拉 Popup 锚点坐标已按屏幕绝对坐标上报（注释 410-412），需复验 | D3 |
| P4-05 | 组牌器 · Dialog/Sheet 兜底 | P1 | 已批准修复（S3） | `DeckImportDialog.kt:72-139`（AlertDialog，输入框 `fillMaxWidth` 单行，无 `widthIn`/maxHeight）；`DeckShareCodeSheet.kt:67-137`（ModalBottomSheet，68 字符 monospace，无宽高上限/滚动）；`DeckFilterSheet.kt:71-106`（`weight(1f, fill=false)` + `verticalScroll`，无显式 maxHeight/widthIn） | 窄窗 960 宽；长分享码/长筛选文案；高 DPI 150/175/200% | 极端宽高比下对话框/面板可能贴边或内容裁切；导入框单行输入超长不换行（设计如此），但面板高度无兜底 | 三个容器统一补 `widthIn(max=…dp)`、内容 `verticalScroll` + `maxHeight`；长码面板允许折行或横向滚动 | S | M3 AlertDialog/Sheet 默认行为差异；桌面端边距与 Android 对齐 | D3 |
| P4-06 | 胜冠之试 · 底部 dock 范式 | P2 | 已决定不改结构（D3：仅兜底） | `my/MyChallengePage.kt:117,203-235,251-255`；卡组详情进只读 `DeckBuilderRoute`（`ChallengeDeckRoute.kt:86-99`） | 高屏/宽窗 | 常驻底部抽屉占下半屏；旬列表与卡组概览上下争抢空间；桌面更习惯侧栏或顶部分段 | 评估桌面把 dock 改右侧栏（窄窗回落底部抽屉）；只读组牌器保持现状 | L | 抽屉状态/返回手势/Back 处理链需随动；双端同构约束下用平台门控分支 | D3 |
| P4-07 | 组牌器 · 抽屉固定列数 | P2 | 待定（与 D8 同批评估） | `DeckDrawer.kt:103,119,562-623`（行动牌恒 6 列、角色槽恒 3×68dp） | 窄窗 960 宽；宽窗 1200 | 窄窗 6 列卡面偏窄、文字挤；宽窗卡面不随宽度增长，右侧留白 | 行动牌列数随宽度自适应（复用 `adaptiveColumns` 口径）；角色槽宽度档位化 | M | 末行补空位逻辑（582/623）需保留；抽屉竖向滚动与列宽联动 | D4 |
| P4-08 | 我的卡组 · 单列堆叠/固定 3 列 | P2 | 待定 | `my/MyDecksPage.kt:90-91,205,237,390-408,439`（DeckRow 全宽单列；卡面网格 chunked 3 列 + `weight(1f)`，无最大卡宽） | 宽窗 1200 | 卡组行纵向单列堆叠；卡面被 weight 拉宽，宽窗卡面偏大、行卡密度低 | 卡组行在宽窗改双列卡片流；卡面加最大宽度上限；网格列数自适应 | M | 行内头像 72dp 固定宽（237）与网格卡面比例需统一；点击/右键语义保留 | D4 |
| P4-09 | 图鉴 · 卡面无绝对最大宽度 | P2 | 已批准修复（S4；上限值待 D8） | `CardWikiRoute.kt:114-115,509-515,542-546`（列数封顶 8，但卡宽 = 可用宽/列数，无绝对上限） | 宽窗 1200 | 宽窗卡面可偏大；与我的卡组/组牌器卡面口径不一致 | 各网格卡面统一最大宽度档（如 ≤180dp），超出居中或增列 | S | 列数纯函数测试需补边界；标题省略号（564-570）不变 | D4 |
| P4-10 | 键盘 · 快捷键覆盖不足 | P2 | 待定 | `commonMain/.../DesktopKeyModifiers.kt:27-52`；`DesktopKeyIntent.kt:11-23`（仅裸 Enter=提交、Esc=清空/取消；Tab 走默认焦点链；组合键一律 None） | 桌面硬件键盘 | 缺刷新/搜索聚焦/翻页/复制等快捷键；焦点环可见性未约束；方向键不移动卡片选中 | 评估补：F5 刷新、Ctrl+K 聚焦搜索、←/→ 翻 Pager、Esc 逐级关闭；显式焦点高亮 | M | 不得拦截 IME 已有动作；组合键放行口径需保持；Android 不挂 | 待立项 |
| P4-11 | 右键 · 未覆盖入口 | P2 | 待定 | 已覆盖：`rank/RankRoute.kt:410`、`my/MyCardBacksPage.kt:152`、`home/HomeRoute.kt:539`、组牌器池/抽屉经 `DeckBuilderTiles.kt:111` 统一挂 `DesktopContextMenuArea`；未覆盖：图鉴卡（`CardWikiRoute.kt:542-570`）、统计行（`CardStatsRoute.kt:841,908,975,1066`）、胜冠卡组卡/荣誉格（`MyChallengePage.kt:504,668,734,856`）、我的卡组行/卡面（`MyDecksPage.kt:205,439`）。收藏对局行（`MyFavoritesPage.kt:162-251`）本身无点击/导航动作，不属右键缺口 | 桌面右键 | 部分可点卡片右键无菜单；详情入口只能靠左键/长按，桌面习惯缺一条路 | 未覆盖的可点入口按既有模式复用原点击/长按回调挂菜单；空菜单不挂（桌面 actual 22-25 行已有此保护）；无动作的只读行不挂 | M | 菜单项 enabled 口径与长按一致；Android actual 直通渲染 | 待立项 |
| P4-12 | 文案 · 公告/更新正文直出 | P1 | 已决定不改代码（D5，转发布纪律 S7） | `about/AboutScreen.kt:253-254`（`Text(announcement.body, …)`，可滚 Column，无 Markdown 解析/清洗）；`dialogs/about/AboutDialog.kt:165-167`（`Text(notes, …)`，同口径）；`UpdateChecker.kt:80,101`（releaseNotes=info.body）；根 `announcement.json` 当前为空数组（26B） | 上游正文带 `**`、`*`、换行、引号时 | 桌面端原样露出 Markdown 符号/转义符；长段落无结构 | 二选一：①轻量 Markdown 子集解析（粗体/列表/换行/链接）；②至少做转义清洗与换行规整，不渲染标记 | M | 不得引入重型 Markdown 库撑大 ZIP 预算；两端文案一致性；链接仍走 `openUrl` | D5 |
| P4-13 | 验证 · DPI/窗型/深浅矩阵缺口 | P1 | 已批准（S8） | `Main.kt:45-48,121-150`（`--ui-probe` 只算尺寸、不建窗）；既有留档仅 175% 屏 1463×866 不越界 | 100/125/150/175/200%；960×640 最小窗；深/浅；窄窗 rail↔bottom 切换 | 高 DPI 字放大、窄窗截断、深色对比等问题没有离屏/真窗证据；`--ui-probe` 不证明布局不溢出 | 离屏补纯函数矩阵（clamp/adaptiveColumns/布局高度）；受控真窗补 DPI/深浅/缩放目视 | S（离屏）/ M（真窗） | 真窗受「勿操作主屏」约束，须干净机进行 | 无（验证补齐） |
| P4-14 | 主题 · 跟随系统无内开关 | P2 | 待定（建议不做） | `Theme.kt:69-85`；已知差异 #9（桌面注册表 `AppsUseLightTheme` 2s 轮询） | 系统深/浅切换 | 应用内不能手动切主题；导出图固定色板不受影响 | 维持跟随系统；如要内开关需双端同构补设置项 | L | 主题色档（TierColors/RankContrast）双套需同步；当前不建议做 | 待立项（建议不做） |
| P4-15 | 统计/Pager · 横向滚轮手感 | P2 | 待定 | `CardStatsRoute.kt:432-442,641-689`（HorizontalPager + PagerArrows；页内 LazyColumn 纵向滚） | 桌面鼠标滚轮 | 滚轮默认纵向滚列表，横向翻页只能点箭头/拖手势；桌面滚轮横翻未绑 | 评估给 Pager 绑横向滚轮事件（桌面门控），或保留箭头 + Tab 点击 | S-M | 与列表纵向滚动 nestedScroll 冲突时优先级要定好 | 待立项 |
| P4-16 | 网络 · 系统代理 | P2 | 已决定不改（不做应用内代理页；更新链路见 S6） | `shared/src` 无显式 `Proxy`/`ProxySelector` 配置；镜像候选 `data/github/MirrorFallback.kt:22-32`、`UpdateUrlPolicy.kt:31` | 必须走系统代理才能联网的环境 | Java 不读 Windows「Internet 选项」代理，首次更新/登录可能失败；当前只支持环境变量/TUN | 维持现状并在文档写明；可选：设置页读环境变量或系统代理枚举 | L | 代理策略与镜像可信链（sha256 校验）不能放松 | D6 |
| P4-17 | 卡组图 · 品牌页脚行 | P2 | 已批准修复（S2，移除） | `DeckImageModel.kt:118,271-275,302,307`；赋值 `DesktopDeckExport.kt:141`；`real-deck-export.png` 页脚「GIGI 1.0.5（6） · 七圣召唤 · 2026-12-12」 | 任意导出 | 两端同卡组页脚不一致；品牌行占图高约一档页脚 | 保留 / 去掉 `footerBrandLine` 赋值（模型层留开关） | S | 页脚高度 `footerHeightPx`/品牌基线需随动；既有测试断言品牌串进图 | D2 |
| P4-18 | 清理 · 未用 import | P2 | 已批准清理（S5） | `CardStatsRoute.kt:54`（`horizontalScroll` 已导入但 `horizontalScroll(` 调用 0 命中） | — | 静态噪音，无运行期影响 | 删未用 import | S | 无 | 无 |
| P4-19 | 残留 · `p0_*` 未使用键 | P2 | 已批准清理（S5，需三语零引用确认） | `values/strings.xml` 含 39 个 `p0_` 键；三语各 506 键对齐（`values`/`values-en`/`values-zh-rTW` 各 506） | — | 资源键残留，体积与文案维护成本 | 先三语零引用扫描确认，再整组清理；未确认前不删 | S | 必须三语同步；闸门测试 `StringsParityTest`/`ComposeStringQuotesTest` 要过 | D7 |

---

## 3. 分场景详评

### 3.1 组牌器（DeckBuilder）

- **结构**：`DeckBuilderRoute.kt:223-250` 为 `BottomSheetScaffold` dock；抽屉 peek 96dp、展开占主体；只读态由 `ChallengeDeckRoute` 复用同一路由。筛选弹层 `DeckFilterSheet`、导入 `DeckImportDialog`、分享码 `DeckShareCodeSheet` 三条浮层链路（见 P4-05）。
- **卡池网格**：角色/行动牌两套 `adaptiveColumns`（`DeckPool.kt:758,841`），卡面走 `DeckCardFace`（`DeckBuilderTiles.kt:49-112`）；点击=加/减/循环，长按=查看详情，桌面右键复用同一批回调。池缩略图 320×550、抽屉/导出用 160×275（`DeckBuilderModel.kt` 注释口径）。
- **抽屉**：行动牌恒 6 列手工 `chunked` + 末行补空位（`DeckDrawer.kt:562-623`）；角色槽恒 3 格 ×68dp（462-469）；正文竖向滚动（167,201-205）。窄窗下列宽被压、宽窗不增列是主要风险（P4-07）。
- **浮层风险**：三个浮层都没有显式宽高上限；导入框单行不换行是设计口径，但面板高度在高 DPI 长文案下缺兜底（P4-05）。
- **右键覆盖**：池卡与抽屉格经 `DeckCardFace` 统一挂菜单（`DeckBuilderTiles.kt:111`）；角标点击=清空一叠，与卡面详情互不冲突（146-167）。

### 3.2 卡牌图鉴（CardWiki）

- **网格**：`adaptiveColumns`，min 100dp、上限 8 列；卡面 7:12，标题单行省略（`CardWikiRoute.kt:509-570`）。宽窗卡面无绝对最大宽度（P4-09）。
- **筛选**：搜索框 48dp；维度下拉固定 150dp，外层 `horizontalScroll` Row（375-390）。宽窗更适合 `FlowRow` 换行（P4-04）。下拉 Popup 锚点按屏幕绝对坐标上报，横滚内展开已验证过一轮（注释 410-412），换行改造后需复验。
- **卡片交互**：WikiCard 点击开详情；未挂右键菜单（P4-11）；无 hover 态（P4-03）。

### 3.3 胜冠之试（Challenge）

- **主面板**：摘要 Hero → 参赛卡组 `LazyRow`（卡片固定宽 232dp，`MyChallengePage.kt:504`）→ 荣誉网格（恒 3 列，615-630）+ 详情卡。
- **dock**：底部常驻抽屉，展开 0.6 容器高；旬列表 `LazyColumn` 内滚；选卡组后跳 `ChallengeDeckRoute` → 只读组牌器。桌面高屏上底部 dock 挤占主体是范式残留（P4-06）。
- **未覆盖交互**：卡组卡、荣誉格无右键/hover（P4-11、P4-03）。荣誉格选中态 `offset(y=-1dp)` + 金边（667-683），桌面点击即可切换，无悬停预览。

### 3.4 我的卡组 / 收藏 / 卡背

- **我的卡组**：卡组行全宽单列（`MyDecksPage.kt:205`）；行内头像 3 张 ×72dp（237）；卡组内卡面网格固定 3 列 + weight 拉宽（90,390-408,439）。宽窗密度与卡宽是主要问题（P4-08）。
- **卡背**：已挂右键「查看」（`MyCardBacksPage.kt:152`）。
- **收藏页**：对局行 `Card` 无 `clickable`/导航动作（`MyFavoritesPage.kt:162-251`），是只读展示，不挂右键菜单。

### 3.5 对话框 / Sheet 汇总

| 浮层 | 容器 | 宽高上限 | 滚动兜底 | 证据 |
| --- | --- | --- | --- | --- |
| 导入分享码 | AlertDialog | 无 `widthIn` | 输入框单行；错误内联 | `DeckImportDialog.kt:72-139` |
| 分享码 | ModalBottomSheet | 无 maxWidth/maxHeight | 无；68 字符 monospace 平铺 | `DeckShareCodeSheet.kt:67-137` |
| 筛选 | ModalBottomSheet | 无显式上限 | `weight(1f, fill=false)` + verticalScroll | `DeckFilterSheet.kt:71-106` |
| 公告 | AlertDialog | M3 默认 | Column + verticalScroll | `AboutScreen.kt:245-265` |
| 更新说明 | AlertDialog | M3 默认 | Column + verticalScroll | `AboutDialog.kt:152-176` |
| 玩家查询/详情 | Dialog（导航层挂载） | 待受控真窗复验 | 待复验 | `GigiNavHost.kt:663-679` |

> M3 `AlertDialog` 桌面默认有内容宽度档位，但工程未显式约束；超长标题/正文在 960 宽 + 200% 缩放下的表现标「待受控真窗复验」。

### 3.6 长图 / 卡组图导出

- **统计长图模型**：`StatsExportSpec` 定双栏阈值（行动牌 >60、角色牌恒单栏）；`TableLayoutModel` 双端共用版式算术，桌面定宽 1080，自然宽超画布时等比伸缩 + ellipsize 兜底；单图高度上限 32760px（`TableLayoutModel.kt:277,300-342`；`StatsLongImage.kt:503-512`）。
- **页眉碰撞根因（静态推断，待复跑量值确认）**：
  - 徽章行从等级行下沿起排，`badgeRightEdge`/`badgeBottom` 只记录循环结束后**最后一枚**徽章的标量值（`StatsLongImage.kt:214-242`）；
  - 日期锚定 logo 几何：`LOGO_TOP=72`、`LOGO_HEIGHT=75`、`DATE_BELOW_LOGO_GAP=8`（`TableLayoutModel.kt:117-126`），默认 `dateTop=155`；
  - 防碰撞仅当 `dateLeft < badgeRightEdge + 8` 才把日期抬到 `badgeBottom + 4`（`StatsLongImage.kt:264-266`）。缺口：①不按行记录徽章盒，多行换行时第一行宽徽章不在比较范围；②8px 余量未扣徽章内边距/圆角；③`maxOf` 下若 `badgeBottom+4 ≤ 原 dateTop`，位置不变；④实测 part0 第四枚徽章与日期同基线叠压，说明该条件在真实四徽章宽度下未生效或抬升不足。
  - **候选修法**：按行存徽章矩形列表做相交判断 → 日期下移到最低相交盒底 + 间距；或页眉右侧竖排 logo/日期、徽章流独占左侧；并补「徽章-日期不相交」离屏单测。
  - **风险**：页眉高度 `computeHeaderBlockHeight`（`TableLayoutModel.kt:243-248`）要同步；双栏/窄画布徽章换行更多。
- **超高单栏（已定稿：不改）**：合成 96 行行动牌桌面 5315px（= 515 + 96×50，单栏）vs Android 双栏 2915px（`probe.log`）；真实账户 `real-action.png` 1080×18965 = 515 + **369**×50。双栏分支存在但当前不生效，算式与反证见「事实更正 A」。用户决定「渲染方案尽可能不动」⇒ 接受 1080 单栏；若要真正双栏属另一次改动（D10，默认不排期）。
- **卡组图**：750 基准等比缩放至 1080；角色 3 张、行动牌恒 6 列；页脚品牌行桌面临加（`DeckImageModel.kt:117-118,271-275`；赋值 `DesktopDeckExport.kt:141`；渲染 `deck/DeckImage.kt:225,235-238`）；实测 `real-deck-export.png` 1080×1965。**用户已批准移除该行**（两端对齐）⇒ 施工项 S2，连带 `DeckExportSpec.kt:42,63`、`DeckImageTest.kt:71,141-146`、`DeckImageModel.kt:275` 的高度回退路径。
- **导出落盘**：AWT `FileDialog` 另存（`DesktopStatsExport.kt:122-137`）；未选路径返回 `Cancelled`；写盘走 `DesktopAtomicFile`（tmp + ATOMIC_MOVE，半截 PNG 不留目录；原子写中途不可取消，关窗只等写完，`84-97`）。

### 3.7 关于 / 公告 / 更新文案

- **静态引号**：P3-6 已清 shared 三语外层 ASCII 双引号；本轮复核三语各 506 键、无值以 `"` 开头/结尾；`about_bullet` 尾部空格、`stats_ratio` 前导空格保留在资源中（`values/strings.xml:284,409,412`；`values-en:283,409,412`；`values-zh-rTW:282,407,410`）。`StringsParityTest` 做 AAPT 归一化比对，`ComposeStringQuotesTest` 做 DOM 扫描 + 运行时 `getString` 逐字比对。
- **动态文案残留链路**：`Announcement.body`（`AboutScreen.kt:254`）与 `releaseNotes`（`AboutDialog.kt:167`）均为纯 `Text` 直出，无 Markdown 解析/清洗；上游若带 `**`、`*`、换行、引号会原样露出。根 `announcement.json` 当前为空数组（26 B，`{"announcements": []}`），风险未暴露但链路存在。**D5 已定稿：不加解析、不加清洗**，改为发布纪律（§8 S7）——清单/公告/Release notes 永不写 Markdown 标记。

### 3.8 键盘 / 右键 / 滚轮 / 拖拽

- **键盘**：仅裸 Enter=提交、Esc=清空/取消；Ctrl/Alt 组合键一律放行；Tab 默认焦点链（`DesktopKeyModifiers.kt:27-52`、`DesktopKeyIntent.kt:19-23`）。缺刷新/搜索聚焦/翻页/复制快捷键，焦点环可见性未约束（P4-10）。
- **右键**：expect/actual 双端，Android actual 直通渲染、不抢长按（`DesktopContextMenuArea.android.kt:9-16`）；桌面 actual 空菜单不挂（`DesktopContextMenuArea.desktop.kt:22-25`）。覆盖清单见 P4-11。
- **hover**：全仓无 hover 态（P4-03）。
- **滚轮/拖拽**：列表纵向滚动由 LazyColumn/LazyRow 默认支持；Pager 横向滚轮未绑（P4-15）；组牌抽屉/胜冠 dock 的拖拽手柄为 M3 抽屉手势，桌面鼠标拖拽手感待受控真窗复验。卡片点击/长按/右键三语义在组牌器已齐，其余页面待补。

---

## 4. 适配策略建议

### 4.1 三档断点（沿用现有 840 阈值，不新造第二套 UI）

| 档位 | 宽度 | 现状行为 | 建议 |
| --- | --- | --- | --- |
| 窄窗 | <840dp | 底部 NavigationBar；池/网格按 minItemWidth 起列 | 保持；抽屉/浮层补宽高兜底；固定 6 列在窄窗收列 |
| 中窗 | 840–1200dp | 竖 Rail 80dp；网格自适应列数 | 筛选条换行；卡面宽度档位化 |
| 宽窗 | >1200dp | `DesktopContentFrame` 夹 1200 居中 | 卡组行/卡片流双列；卡面最大宽度封顶；侧栏化仅在批准后做 |

### 4.2 卡面与 Sheet 规则（建议口径）

- 卡面：统一宽高比 `160:275`（卡组/组牌器）或 `7:12`（图鉴）；**已批准**「宽窗增列不拉宽 + 任何情况不拉伸」，绝对上限值 160dp 起评（D8 待定稿）；末行补空位逻辑保留。
- 浮层：对话框 `widthIn(max=480~560dp)`；Sheet 内容 `verticalScroll` + `maxHeight`；长码/长文案允许折行或横滚；窄窗回落全宽（S3，**不做侧栏**）。
- 侧栏：**D3 已决定不做**；组牌抽屉/胜冠 dock 维持底部形态，只做兜底加固（S3）。

### 4.3 双栏 / 侧栏 / hover / 快捷键

- **双栏**：宽窗卡组列表可双列卡片流（待立项）；统计长图双栏是导出模型决策（D1 已定：不改；真双栏见 D10），与界面双栏分开评估。
- **侧栏**：D3 已决定不做；先做浮层兜底（S3）即可，避免牵动 Back 链与抽屉状态。
- **hover/快捷键**：作为桌面体验补齐项（P4-03/P4-10，待立项），桌面门控挂载、Android 路径零变化；优先级低于 S1 与 S2。
- **长图取舍**：D1 已拍板「不改渲染、接受 1080 单栏」；真要折半高度只能另开改动（D10）。

---

## 5. 决策点清单（含 2026-12-12 用户回执）

> 格式：**你的决定** → 报告更新 → 施工项。D1–D7 已由用户拍板；D8–D10 为回执过程中新长出来的待批项（见 §9）。

- **D1 长图 18965px 是否接受**
  - **你的决定**：不改渲染，接受 1080 单栏（「渲染方案尽可能不动」）。
  - 报告更新：P4-02 状态＝已决定不改；补「事实更正 A」（现状是单栏，不是双栏；`18965=515+369×50`）。
  - 施工项：无。若确需真正双栏 ⇒ 新开 D10（默认不排期）。
  - 保留的兜底：高度上限 `MAX_STATS_IMAGE_HEIGHT_PX=32760` 不变，超限仍报可读错（`StatsLongImage.kt:503-512`）。
- **D2 卡组图品牌页脚去留**
  - **你的决定**：**批准移除**（两端对齐，Android 无此行）。
  - 报告更新：P4-17 状态＝已批准修复；补「事实更正 B」（当前确实存在，非「本来没有」）。
  - 施工项：**S2**（含 `DeckExportSpec.kt:42,63` 传参、`DeckImageTest.kt:71,141-146` 断言、页脚高度回退复测）。
- **D3 Sheet 是否改桌面侧栏**
  - **你的决定**：**不做侧栏**，只补宽高/滚动兜底（导入、分享码、筛选三处）。
  - 报告更新：P4-06 状态＝已决定不改结构；P4-05 状态＝已批准修复。
  - 施工项：**S3**。
- **D4 卡面是否限制最大宽度**
  - **你的决定**：批准「宽窗增列不拉宽 + 任何情况下不拉伸」；具体上限值另议（→ D8，160dp 起评）。
  - 报告更新：P4-09 状态＝已批准修复；三条硬约束写进 S4 验收。
  - 施工项：**S4**；数值定稿依赖 **D8**。
- **D5 公告/更新正文是否支持轻量 Markdown**
  - **你的决定**：**不支持渲染、也不写清洗代码**；改为发布纪律——`update.json`、`announcement.json`、Release notes 永不写入 Markdown 标记（`**`/`*`/`#`/`- ` 等）。
  - 报告更新：P4-12 状态＝已决定不改代码；新增「文案规范」条目（见 §8 S7）。
  - 施工项：**S7**（只改文档：`docs/GIGI-Windows版-发布流程.md`），零代码。
- **D6 桌面更新 / 代理**
  - **你的决定**：不批应用内代理枚举页；**批准**「下载 ZIP → 校验 sha256 → 退出后覆盖解压到旧版安装目录」。
  - 报告更新：P4-16 状态＝已决定不改（代理）；新增 S6 与 D9（失败回滚）。
  - 施工项：**S6**；回滚策略待 **D9** 批准。
- **D7 `p0_*` / 未用 import 清理**
  - **你的决定**：批准清理 39 个 `p0_*` 三语键 + `CardStatsRoute.kt:54` 未用 import；要求工程目录干净。
  - 报告更新：P4-18/P4-19 状态＝已批准清理；本轮只保证提交后 `git status --short` 为空。
  - 施工项：**S5**（施工前先跑三语零引用扫描，过 `StringsParityTest`/`ComposeStringQuotesTest`）。

---

## 6. 后续验证矩阵

### 6.1 可离屏 / 探针验证（不需真窗）

- 窗口尺寸算术：`clampWindowSize` 各工作区/最小尺寸边界表（`WindowPlacement.kt:21-44`）；`--ui-probe` 打印 DPI/工作区/默认尺寸（`Main.kt:121-150`）。
- 列数纯函数：`adaptiveColumns` 宽档/最小值/上限/NaN 边界（`AdaptiveLayout.kt:22-36`）。
- 导出布局：`computeFixedWidthTableLayout` 栏数/高度/ellipsize 比例；`computeDeckImageLayout` 槽位与页脚；徽章-日期不相交断言（补 P4-01 后）。
- 文案闸门：三语 parity、无外层引号、尾部/前导空格保留（既有 `StringsParityTest`/`ComposeStringQuotesTest`）。
- 打包闸：`verifyGreenZip` 体积/图标子集/exe 图标/无桩/运行时模块 + LICENSE/NOTICE 非空。

### 6.2 必须受控真窗模拟输入（干净机，勿操作主屏）

- DPI：100/125/150/175/200% 下默认窗尺寸、字体不越界、文字不裁切；最小窗 960×640 下五 tab、组牌器、图鉴、我的页不溢出。
- 深浅色：跟随系统切换后卡片/徽章/对比色可读；导出图固定色板不受影响。
- 输入方式：右键菜单弹出位置与条目；hover 高亮/手型；Enter/Esc/Tab 焦点链；滚轮纵向滚列表、Pager 横向翻页；抽屉拖拽手感；卡片点击/长按/右键三语义。
- 浮层：导入/分享码/筛选/公告/更新说明在窄窗与高 DPI 下的宽高、滚动、长文案截断。
- 长图目视：真实账户两张长图页眉/页脚/长牌名截断；卡组图页脚与网格对齐（S2 后需重看一眼「无品牌行」的对齐）。

> 注：隐藏桌面截屏此前枚举不到窗口，**不能**作为真窗验证方案；真窗项必须在可见受控环境里人工或脚本模拟输入完成。

---

## 7. 附录

### 7.1 证据文件与实测尺寸（2026-12-12 复核）

| 文件 | 尺寸 | 用途 |
| --- | --- | --- |
| `.task/evidence/P2-1/real-action.png` | 1080×18965 | 真实行动牌长图（单栏 369 行，由 515 固定高反算） |
| `.task/evidence/P2-1/real-action-part0.png` | 1080×3200 | 页眉碰撞目视 |
| `.task/evidence/P2-1/real-action-part1.png` | 1080×3200 | 长图中段 |
| `.task/evidence/P2-1/real-action-part2.png` | 1080×3200 | 长图后段 |
| `.task/evidence/P2-1/real-char.png` | 1080×7115 | 真实角色牌长图 |
| `.task/evidence/P2-1/desktop-long-action.png` | 1080×5315 | 合成 96 行动牌单栏 |
| `.task/evidence/P2-1/desktop-long-char.png` | 1080×4115 | 合成 72 行角色牌 |
| `.task/evidence/P2-1/desktop-full-action.png` | 1080×2715 | 合成 44 行动牌 |
| `.task/evidence/P2-1/desktop-full-char.png` | 1080×2215 | 合成 34 行角色牌 |
| `.task/evidence/P2-2/real-deck-export.png` | 1080×1965 | 卡组图 + 品牌页脚 |
| `.task/evidence/P2-2/desktop-deck-full.png` / `desktop-deck-long.png` | 1080×1965 | 卡组图合成对照 |
| `.task/evidence/P2-1/probe.log` | — | Android 自然宽/双栏口径、卡组图基准尺寸、页眉几何 |
| `.task/evidence/P3-6/verifyGreenZip.stdout.log` | — | ZIP 69,270,549 B / 预算 94,371,840 B；许可/图标/模块闸 |
| `.task/evidence/P3-6/test-count.log` | — | 1260/0（app 534 + shared 726） |
| `.task/evidence/P3-6/clean-probe.log` | — | 干净 APPDATA/无 Java PATH 探针；内置 runtime java 21.0.13.1 |

### 7.2 源码位置索引

- 窗口：`desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt`；`shared/src/desktopMain/kotlin/com/gigi/tcg/desktop/WindowPlacement.kt`
- 导航/壳：`shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/navigation/GigiNavHost.kt`
- 自适应：`shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/layout/AdaptiveLayout.kt`；`.../ui/components/DesktopAdaptive.kt`
- 图鉴：`.../ui/screens/cardwiki/CardWikiRoute.kt`
- 组牌器：`.../ui/screens/deckbuilder/DeckBuilderRoute.kt`、`DeckPool.kt`、`DeckDrawer.kt`、`DeckBuilderTiles.kt`、`DeckFilterSheet.kt`、`DeckImportDialog.kt`、`DeckShareCodeSheet.kt`
- 胜冠：`.../ui/screens/my/MyChallengePage.kt`、`ChallengeDeckRoute.kt`、`MyDecksPage.kt`
- 统计/卡组导出：`.../ui/screens/cardstats/StatsExportSpec.kt`、`.../ui/export/TableLayoutModel.kt`、`.../ui/export/DeckImageModel.kt`、`shared/src/desktopMain/.../export/stats/StatsLongImage.kt`、`.../ui/export/DesktopStatsExport.kt`、`DesktopDeckExport.kt`
- 交互件：`.../ui/components/DesktopContextMenuArea.kt`(+`.desktop.kt`/`.android.kt`)、`DesktopKeyModifiers.kt`、`DesktopKeyIntent.kt`
- 文案：`shared/src/commonMain/composeResources/values|values-en|values-zh-rTW/strings.xml`
- 公告/更新：`.../ui/about/AboutScreen.kt`、`.../ui/dialogs/about/AboutDialog.kt`、`.../data/github/UpdateChecker.kt`；根 `announcement.json`

### 7.3 未决产品项（2026-12-12 回执后重排，详见 §5 与 §9）

已拍板（D1–D7）：长图不改渲染（D1）／品牌行移除（D2）／不做侧栏只补兜底（D3）／卡面不拉伸且宽窗增列（D4）／不支持 Markdown 转发布纪律（D5）／更新做退出后覆盖解压、不做代理页（D6）／清理 `p0_*` 与未用 import（D7）。

仍待批（新增）：

1. **D8** 卡面最大宽度具体值（默认 160dp 起评，施工时目视定稿）。
2. **D9** 更新覆盖失败的回滚策略（默认：先备份旧目录 → 失败自动回滚并保留 ZIP）。
3. **D10** 是否让长图真正双栏（默认否，接受 1080 单栏现状）。
4. 受控真窗复验：125/150/200% DPI、深色切换手感、右键/hover/滚轮/拖拽手感、对话框宽高与长文案截断（S8）。

### 7.4 本轮边界留痕

- 2026-12-12 修订轮：只改本报告与 `.task/progress/P4.md`；未改任何 `.kt`/`.xml`/构建/测试/打包文件；未运行会改产物的构建；未提交实现改动。
- 静态推断项已在文中标注；长图行数由「实测像素高 − 固定部分」反算（369 行），非人工逐行点数，与 96 行合成探针同一算式互证。

### 7.5 2026-12-12 决策回执与基线

- 回执来源：用户对 P4 报告的 7 条决策（D1–D7），逐条落法见 §5，施工拆解见 §8。
- 事实更正两条：A（长图当前单栏，双栏只是分支）、B（卡组图品牌行当前存在）。
- 基线（P3-6 复测后，未变）：`version.properties` = 1.0.5/6；ZIP `GIGI-1.0.5-windows-x64.zip` 69,270,549 B / 预算 94,371,840 B（90MB）；APK debug 36,054,870 B / release 4,403,121 B；测试 1260/0（app 534 + shared 726）；三语各 506 键（`p0_*` 各 39）；随包 `LICENSE` 11,357 B + `NOTICE` 972 B；运行时 9 模块。

---

## 8. 施工清单（待开工）

> 本轮不开工。每项给改动文件、验收命令/证据、风险、依赖决策点。命令统一在仓库根、`$env:JAVA_HOME`/`$env:GRADLE_USER_HOME` 就绪下执行（见发布流程文档前置）。

### S1 · 长图页眉碰撞（P0）

- 改动文件：`shared/src/desktopMain/kotlin/com/gigi/tcg/export/stats/StatsLongImage.kt`（徽章/日期段 214-243、256-271）；若页眉高度变化，同步 `shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/TableLayoutModel.kt:243-248`（`computeHeaderBlockHeight`）。
- 修法：按行记录每枚徽章矩形（left/right/top/bottom），日期与所有矩形做相交判断，相交则下移到「最低相交盒底 + 间距」；如仍不稳，改页眉右侧竖排 logo/日期、徽章流独占左侧。
- 验收：新增离屏单测「徽章-日期矩形不相交」（`desktopTest`，合成 4 徽章 + 长昵称 + 长日期）；重跑 `.task/evidence/P2-1` 同口径渲染，目视 part0 顶部无叠压；`:shared:desktopTest` 全绿。
- 风险：页眉高度链变化会让既有快照/几何断言数字漂移；窄画布徽章换行更多，需同时覆盖 750/1080 两档。
- **施工后遗留风险（2026-12-12，实测 1080 档 4 枚真徽章不触发）**：兜底分支「徽章在日期左缘 − 8px 提前换行」会让 `badgeFlowY` 超出固定的 `computeHeaderBlockHeight = 240`。此时表格整体下移，但画布高度仍按 240 的页眉块预算，理论上会出现底部裁切。触发条件极窄（徽章文案长到需要提前换行），1080 档真实账户 4 枚徽章不会走到；若后续放开自定义徽章或新增第 5 枚，必须同步让 `computeHeaderBlockHeight` 感知徽章行数。
- 依赖：无（缺陷修复）。

### S2 · 卡组图品牌行移除

- 改动文件：`shared/src/desktopMain/kotlin/com/gigi/tcg/ui/export/DesktopDeckExport.kt:141`（删赋值）；`shared/src/jvmSharedMain/kotlin/com/gigi/tcg/ui/export/DeckExportSpec.kt:42,63`（参数保留默认空，或一并退役）；`shared/src/desktopTest/kotlin/com/gigi/tcg/export/deck/DeckImageTest.kt:71,136-147`（改为断言「无品牌行时高度回退 = Android 口径」）。
- 验收：`:shared:desktopTest` 全绿；重出 `real-deck-export.png` 对照 `real-deck-export` 旧图，底部不再有第三行，高度回退到 `footerTopPx + footerHeightPx`（`DeckImageModel.kt:275` else 分支）。
- 风险：`DeckImageModel.kt:271-275` 的 else 分支此前只在 Android 750 档被覆盖，桌面 1080 档需补一条高度断言；`probe.log` 的 `footer(...)` 探针文案含品牌串，属证据文件不改。
- 依赖：无（D2 已批）。

### S3 · 弹层宽高/滚动兜底（不做侧栏）

- 改动文件：`DeckImportDialog.kt:72-139`（`widthIn(max=480~560dp)`，输入区可滚）、`DeckShareCodeSheet.kt:67-137`（`maxHeight` + 内容 `verticalScroll`，68 字符允许折行）、`DeckFilterSheet.kt:71-106`（显式 `maxHeight` + 已有 `verticalScroll` 收敛）。
- 验收：窄窗 960×640 与 200% 缩放下三处浮层均不贴边、不裁切、可滚到底；Android 侧观感不变（同一份 shared 代码，桌面门控仅用于宽度上限，或选对两端都无害的档位）。
- 风险：M3 Sheet 默认 `skipPartiallyExpanded=true` 与自定义 `maxHeight` 叠加时展开动画可能跳变；下拉 Popup 锚点不受影响但需复看。
- 依赖：D3（已定：不做侧栏）。

### S4 · 卡面上限 + 任何情况不拉伸（含导出贴图）

- 改动文件：`CardWikiRoute.kt:509-515,542-546`（图鉴）、`DeckPool.kt:985-995`（卡池）、`DeckDrawer.kt:462-469,562-623`（抽屉）、`MyDecksPage.kt:90-91,390-408`（我的卡组网格）、`MyChallengePage.kt:504,615-630`（胜冠卡行/荣誉格）；**导出侧** `shared/src/desktopMain/kotlin/com/gigi/tcg/export/deck/DeckImage.kt:158-169`（`drawSlot`）。
- 三条硬约束（验收即按此静态扫描）：
  1. 卡面宽高比只由**宽度**推导：`aspectRatio(...)` 旁边不得出现 `fillMaxHeight()`；当前 `FillBounds`/`fillMaxHeight` 在卡面处均 0 命中（全仓 `FillBounds` 0 命中，`fillMaxHeight()` 仅 3 处：内容框 + Rail），施工后必须保持 0。
  2. 图片一律 `ContentScale.Fit`/`Crop`，禁用 `FillBounds`。
  3. 上限生效后宽窗**优先增列**（复用 `adaptiveColumns`），不得靠拉宽卡片填满。
- 范围补充（导出贴图同样不得硬拉）：`DeckImage.kt:162-169` 的 `drawSlot` 是「整图源矩形 → 槽位矩形」直接 `drawImageRect`，且目标矩形按 `border` 内缩（`slot.width-2*border` × `slot.height-2*border`，`border` 按 `CARD_FRAME_BORDER_BASE_PX * slot.widthPx / CARD_FRAME_REFERENCE_WIDTH_PX` 算，320×550 槽下约 6px）⇒ 源图比例与槽位比例不完全一致时会横向压 1–2%。须改为**等比**：center-crop，或按源比例缩放到槽内居中（不足部分留底色），不得整图硬拉。
- 验收：`:shared:desktopTest` + 新增列数/上限纯函数用例（1200dp 宽下 8 列且卡宽 ≤ 上限）；静态扫描 `FillBounds` = 0、卡面容器无 `fillMaxHeight`；截图对照 960/1280/1920 三档。**导出侧**额外：合成一张非 `160:275` 比例的卡图跑一次卡组图导出，量测卡面像素宽高比与源图偏差 ≤ **1%**；正常比例卡图导出图与旧图并排对照。
- 风险：列数与上限同时生效时末行留白变多；`MyDecksPage` 的 `weight(1f)` 网格需改成定宽格 + 居中，否则上限不生效；**导出贴图改等比会改变既有导出图像素**（卡面边缘约 1–2px、裁切或留边），需与旧 `real-deck-export.png` 目视对照、确认可接受后再改；center-crop 会裁掉卡面边缘，若画框 `frame` 依赖满幅贴图需同时复看叠框对齐。
- 依赖：**D8**（上限具体值）。

### S5 · `p0_*` 与未用 import 清理

- 改动文件：`shared/src/commonMain/composeResources/values|values-en|values-zh-rTW/strings.xml`（各 39 个 `p0_*`，共 117 行）；`CardStatsRoute.kt:54`（删 `horizontalScroll` import）。
- 前置：先跑三语零引用扫描（`.task/tools/` 脚本），确认 `p0_*` 在 `src/**/*.kt` 与 XML 中 0 引用且三语键集合一致。
- **施工实测更正（2026-12-12）**：39 个 `p0_*` 里 **7 个仍在主代码里被引用**，不是零引用——
  `p0_ctx_add_card`/`p0_ctx_add_one`/`p0_ctx_remove_one`/`p0_ctx_remove_role`/`p0_ctx_view_detail`（`DeckPool.kt`、`DeckDrawer.kt`，后两个另被 `DesktopInteractionGateTest.kt:194,198` 断言）与 `p0_cd_pager_prev`/`p0_cd_pager_next`（`DesktopAdaptive.kt:97,108`）。
  直接删这 7 个会编译失败，且 XML 里没有同义副本可改指向。故施工采用「**重命名迁移 + 清 32**」：7 键改名为 `deck_context_*` / `card_detail_pager_*`（三语 value 一字不动，代码 import 与断言同步），其余 32 个零引用键三语删除；另同步改了 `StringsParityTest.kt` 的 `startsWith("p0_")` 前缀断言（改名后不再成立，非空值校验保留）。
- 验收（按实测口径改判）：`StringsParityTest` / `ComposeStringQuotesTest` 全绿；`:app:assembleDebug` 编译通过（AAPT 不因缺键失败）；键总数 **506 → 474**（三语同步：删 32、改名 7 不减少数量；原文「→467」是「39 全删」的算法，作废）；`p0_` 在 XML 与全部 kt 中 **0 命中**。
- 风险：若某键被 `Res.string.p0_*` 间接引用会编译失败（正好被闸门挡住）；Compose 生成代码需重新 build。
- 依赖：D7（已批）。

### S6 · 更新：下载 ZIP → 校验 sha256 → 退出后覆盖解压

- 改动文件：桌面更新编排（`shared/src/desktopMain/...` 更新相关 + `data/github/UpdateSelection.kt`/`UpdateZipPolicy` 的下游装配）、`desktop/src/main/kotlin/com/gigi/tcg/desktop/Main.kt`（关窗后接管覆盖）；`update.json` 的 `platforms.windows` 字段消费侧。
- 验收：用本地构造的 `platforms.windows` 清单（正确 sha256 / 故意错 sha256 两例）跑：正确 → 下载后校验通过、提示「退出后覆盖」、重启后版本号变化；错误 → 报可读错、不覆盖、不留残余；缺 `platforms.windows` → 明确报错不回落 APK（既有单测口径保持）。
- 风险：**运行中 exe/dll 不可覆盖**（必须先退出，或写 `pending` 标记由下次启动前替换）；安装目录可能只读（`Program Files` 无写权限）；解压中断会留下半套文件；ZIP 体积 ~69MB 需断点/临时目录清理。
- 依赖：D6（已批方向）、**D9**（回滚策略）。

### S7 · 发布流程文案纪律（零代码）

- 改动文件：`docs/GIGI-Windows版-发布流程.md`（新增「文案规范」小节）。
- 内容：`update.json` 的 `body`、`announcement.json` 的 `title`/`body`、GitHub Release notes **不得**出现 Markdown 标记（`**`、`*`、`#`、`- `、`>`、代码围栏）；换行只用 `\n`；链接单独给 URL 字段（公告走 `url`，更新走 `downloadUrl`）。理由：两端 `Text` 直出，不解析也不清洗（D5）。
- 验收：文档评审；发布检查清单勾选项。
- 风险：无代码风险；风险在于维护者忘记 ⇒ 建议把该条并入 `.github/workflows/update-manifest.yml` 的说明或 Release 模板。
- 依赖：D5（已批）。

### S8 · DPI/窗型/深浅验证矩阵

- 改动文件：离屏部分新增纯函数用例（`WindowPlacement`/`AdaptiveLayout`/导出布局边界表）；真窗部分只产出证据（`.task/evidence/P4/…`），不改代码。
- 验收（离屏）：`clampWindowSize` 在 960×640 工作区、1280×720、1463×866、1920×1080、2560×1440 下的输出表；`adaptiveColumns` 在 360/600/840/960/1280/1920 下的列数表；导出布局 0 行 / 1 行 / 369 行的高度表（校验 515 + n×50）。
- 验收（真窗，干净机，勿操作主屏）：100/125/150/175/200% 五档 × 深/浅两态 × {首页、图鉴、组牌器、胜冠、我的} 目视；最小窗 960×640 不溢出；右键/hover/滚轮/拖拽手感。
  - **实际执行口径（2026-12-12，改判）**：本机只有一块屏（`\\.\DISPLAY1` 1463×914 @175%），真窗冒烟一旦启动就会改变前台/抢焦点（实测 `foreground unchanged: False (1771448 -> 1053030)`），违反「不得操作主屏」红线，故**真窗路线整体放弃**。改为纯离屏：`Density(1.0/1.25/1.5/1.75/2.0)` × 深/浅两态 × 1280dp 逻辑宽的布局断言 + 截图（`P4RenderEvidenceTest`，`ImageComposeScene`，不建 AWT 窗口）；640 最小窗、右键/hover/滚轮/拖拽**手感项未执行**。详见 §10。
- 风险：真窗项不可用隐藏桌面截屏（此前枚举不到窗口），必须可见受控环境人工或脚本模拟输入。
- 依赖：无。

---

## 9. 新增决策点 D8–D10

- **D8 卡面最大宽度具体值**
  - 建议默认：**160dp 起评**（图鉴/卡池/抽屉/我的卡组/胜冠共用一档），施工时按 960/1280/1920 三档目视复审后定稿。
  - 待批准：最终数值；是否对不同网格给不同档（如抽屉 6 列更窄）。
  - 不批准保守：只落「宽窗增列不拉宽 + 不拉伸」两条行为约束，不给绝对上限（卡面仍随列宽浮动但不再被 weight 拉伸）。
- **D9 更新覆盖失败回滚策略**
  - 建议默认：覆盖前把旧安装目录**整体备份**（同盘 `GIGI.old-<timestamp>`），解压校验失败 → 自动回滚并保留下载的 ZIP 供手工重试。
  - 待批准：备份是否保留（占 ~70MB）、失败提示文案、是否提供「打开所在文件夹」入口。
  - 不批准保守：不备份，失败即报错并保留 ZIP，由用户手工解压覆盖。
  - **回执（2026-12-12）**：采用「不批准保守」一支——**不做备份、不做自动回滚**，失败保留 ZIP、写日志、给可读报错。
- **D10 是否让长图真正双栏**
  - 建议默认：**否**，接受 1080 单栏现状（D1）。现状成因见「事实更正 A」：双栏判据是「溢出率 ≤5%」，96 行样本已不达标，369 行同比例仍不达标。
  - 待批准：若确需双栏，可选 ①放宽容忍度到 10~15%；②改压缩策略（缩字号/允许更多换行）；③桌面单独出 750 宽（与 Android 同版式）。
  - 不批准保守：不改，维持单栏 + 32760px 高度上限兜底。

---

## 10. 施工落地回执（2026-12-12，P4 执行结果）

### 10.1 各项 commit 与结论

| 项 | commit | 落地结论 |
| --- | --- | --- |
| S1 长图页眉碰撞 | `a8db3d0` | 徽章循环改为逐枚记录矩形（`layoutBadges` / `resolveHeaderBadgeAndDate` / `HeaderRect.collidesWith`，间距 `HEADER_DATE_BADGE_GAP_PX=8f`），日期与所有徽章矩形相交即下移到「最低相交盒底 + 8px」；`computeHeaderBlockHeight` 恒为 240 未改。真实字重（CJK 25px / ASCII 13px）四枚徽章 1080/750 档均触发修复且日期不越页眉块；极端超宽单枚徽章标为已知局限（不崩溃、日期不越界）。遗留风险见 §8 S1 段（earlyWrapped 会让 `badgeFlowY` 越过 240）。 |
| S2 卡组图品牌行 | `979c97b` | 删 `DesktopDeckExport` 的 footerBrandLine 赋值与 versionBrand 链路，`DeckExportSpec` 形参退役；1080 档总高 1965 → **1923**（footerTop 1793 + footerHeight 130），断言反转为「无品牌行 + else 分支高度 + divider/baseline=0」。 |
| S3 弹层兜底 | `583de0f` | 三浮层（导入/分享码/筛选）加 `BoxWithConstraints` + `0.8×maxHeight` 限高（上限 560dp）+ `verticalScroll`；修正 `maxHeight` 作用域与 `widthIn` 在外的 modifier 顺序。 |
| S4 卡面上限/不拉伸 | `9942c0c` + 本轮返工 | 见 §10.2（六屏口径，含卡背）。 |
| S5 `p0_*` 清理 | `2068382` | 实测 39 个 `p0_*` 里 7 个在用 → 「重命名迁移 + 清 32」；三语键 506 → **474**，`p0_` 全库 0 命中。 |
| S6 退出后覆盖解压 | `63b62b9` | `DesktopPendingUpdate.kt`（校验/登记/脚本生成/结果解析）+ `DesktopUpdateApply.kt`（启动检查、退出前拉起 helper：`%TEMP%\GIGI\apply-update-<ts>.ps1`，等 PID ≤120s，日志 `%APPDATA%\GIGI\logs\update-apply.log`）；成功/坏 ZIP 两例真脚本演练见 `.task/evidence/P4/S6/`。真机覆盖安装留待用户确认后执行（施工令口径）。 |
| S7 文案纪律 | `7ddcb4a` | 发布流程文档新增 §7 文案规范表 + §6 清单「文案自查」项；实测自查命令命中 `update.json:4` 历史 body。 |
| S8 验证矩阵 | 本轮 | 见 §10.3。 |

### 10.2 S4 最终口径（两轮返工后定稿）

1. **上限值**：`DESKTOP_CARD_MAX_WIDTH_DP = 160f`（D8），**六屏共用**（图鉴 / 卡池 / 抽屉 / 我的卡组 / 胜冠 / **卡背**）。卡背（`MyCardBacksPage`）原为 `adaptiveColumns(min=100,cap=8)` + 单元格 `fillMaxWidth`，1920 档 8 列会把卡背拉到 229dp、1463 档 8 列 172dp；本轮一并改为 `cardColumns(min=100,max=160,gap=8,cap=16)` + 同样的缩容器（padding 16、gap 8），实测 1463→9 列×151.9dp、1920→12 列×150dp、360→3 列×106.7dp，证据 `cardback-1463.png` / `cardback-1920.png`。卡背下载弹层的预览不受影响：它本来就是 `widthIn(max = 360dp × 160/275 ≈ 209dp) + aspectRatio`，不存在拉伸。
2. **上限如何真正生效**：`LazyVerticalGrid(GridCells.Fixed(n))` 给 item 的约束是 `min=max=格子宽`，item 上写 `widthIn(max=160)` 会被顶回去（旧证据 `cardgrid-1920` 每格 236px 即此因）。修法是「缩容器」：网格根 `widthIn(max = n·cell+(n-1)·gap+2·padding).fillMaxSize()`，外套居中 Box；格子天然等于卡宽，卡片不再被拉满。
3. **列数算法（本轮返工的核心）**：`cardColumns` 改为**按上限求列**——
   - 可用宽 `< DESKTOP_GRID_BREAKPOINT_DP(840)`（与导航 Rail 同断点）⇒ 沿用原 `adaptiveColumns`（按最小格宽塞最多列），保证 Android 观感逐像素不变；
   - 反之 ⇒ `n = ceil((W+gap)/(maxItem+gap))`，再按「单格不得窄于 minItem」逐列减（下限优先），最后夹 `[1, maxColumns]`。
   - 反例（已否决）：按 minItem 求列 + 抬高上限 ⇒ 1463 宽变 13 列 × 105dp，比 P2-6 的 8 列 × 160dp 更小，与「卡宽到 160 就增列」相反。
4. **上限同步**：`WIKI_MAX_COLUMNS` 8 → **16**、`POOL_MAX_COLUMNS` 10 → **12**、`DECK_GRID_COLUMNS` 3 → **12**（抽屉仍 6、荣誉仍 3）。
5. **实测列数/卡宽**（图鉴口径 min=100/max=160/gap=8/cap=16，见 `.task/evidence/P4/S8/matrix.txt`）：

   | 可用宽 dp | 360 | 412 | 600 | 840 | 960 | 1280 | 1463 | 1920 | 2560 |
   | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
   | 列数 | 3 | 3 | 5 | 6 | 6 | 8 | **9** | **12** | 16（封顶） |
   | 卡宽 dp | 114.7 | 132.0 | 113.6 | 133.3 | 153.3 | 153.0 | **155.4** | **152.7** | 152.5 |

   跨 840 断点时列数会从 7（手机算法 839dp）回落到 6（桌面算法 841dp），这是「宽窗优先保卡宽」的预期行为，卡片变大而非变小。
6. **离屏证据（几何示意，非真实界面）**：`cardgrid-960/1280/1463/1920/2560.png` 与 `cardback-1463/1920.png` 是 **7:12 等比例占位卡面**（编号色块 + 实测卡宽标注），只验证「列数 / 卡宽是否 ≤160dp / 缩容器是否居中」，与生产共用同一条 `cardColumns`/`cardItemWidthDp`/缩容器容器链，但**不代表真实卡图、真实卡牌文案与真实页面观感**；`dpi-1_0…2_0-{dark,light}.png` 十张同为**离屏布局示意**（Density × 深浅底色下版式不变），不是实机截图。真实渲染链路的证据只有导出图（见 §10.3）。
7. **导出贴图**：`DeckImage.drawSlot` 改 center-crop（`centerCropSrcRect`），非 7:12 源图偏差 ≤1%（`DeckImageCropTest`）。
8. **卡背补漏（收尾后追加）**：`MyCardBacksPage` 网格并入同一套上限算法，`CARDBACK_MAX_COLUMNS` 8 → **16**；`CardColumnsTest` 新增「卡背 1463/1920 档卡宽 ≤160、手机 328 仍 3 列」用例（并对旧口径 229dp 留了对照断言），`DesktopInteractionGateTest` 改断言卡背必须走 `cardColumns` + `maxItemWidthDp = DESKTOP_CARD_MAX_WIDTH_DP` + 缩容器。

### 10.3 S8 结论与限制（如实记录）

- **离屏矩阵（已执行）**：窗口尺寸表（960×640→960×640、1280×720→1152×648、1463×866→1280×779、1920×1080→1280×800、2560×1440→1280×800、取不到→1280×800）；列数表见 §10.2；长图高度表（0 行 515px、1 行 565px、369 行 18965px、预算内 644 行占满 32715px，645 行抛含 `32760` 的可读错）。
- **离屏渲染证据**：`stats-header-1080.png`（S1：走真实长图导出链 `renderStatsImage`，真实 146/148、947/953、3979 场、56.2%，日期落在徽章行下方）、`deck-export-1080.png`（S2：同样走真实卡组图导出链，1080×1923 无品牌行）。网格类证据（`cardgrid-*`、`cardback-*`、`dpi-*`）是 **7:12 等比例占位卡面 + 离屏布局示意**，仅验证列数/卡宽/缩容器与 Density×深浅下的版式稳定性，**不代表真实卡图、真实文案与真实页面**。
- **真窗项未执行**：本机单屏（工作区 1463×914 @175%），任何真窗冒烟都会改变前台窗口（实测 `foreground unchanged: False (1771448 -> 1053030)`），违反「不得操作主屏」红线；机器没有第二块屏，`SetWindowPos` 移到 x=3000 仍会被系统拉回可见区域并激活。**因此「真窗 5 DPI × 深浅 × 5 屏目视」「640 最小窗实机不溢出」「右键菜单/拖拽/hover/滚轮惯性手感」三项未做真窗验证**，只保留了离屏等价断言（布局/列数/高度/示意截图）与 Compose 层状态测试。这是本轮唯一未闭合项，需一块副屏或可独占的干净机才能补齐。
- **回归状态（本轮最新一次）**：`:shared:desktopTest` 772 tests / 0 failures（含 `CardColumnsTest` 全量重算的期望值与卡背用例、`StatsHeaderDateNoOverlapTest` 真实字重用例、`P4MatrixTest`、`P4RenderEvidenceTest`）；`:app:assembleDebug` 通过；`:desktop:verifyGreenZip` → `verifyGreenZip: PASS`（无 commonstubs/jvmstubs、JDK 模块齐全），ZIP `GIGI-1.0.5-windows-x64.zip = 69,343,464 B`（预算 94,371,840 B）。
