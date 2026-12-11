# 组牌器第三轮反馈调研报告（v5，已冻结）

- 日期：2026-12-07
- 版本：rev.2（在 rev.1 已交付稿上追加「双态入口/默认值、Tab 卡顿缓存、进度条保留、阵营排序」四项；rev.1 的结论仍保留在对应章节，冲突处以本轮新要求为准）
- 状态：**已冻结（2026-12-07）**，作为 v5 施工依据；后续变更另开 rev.3。
- 冻结口径：Q5 已由用户确认「默认不合并 = 默认平铺/默认勾选」；Q4 入口与选中态已确认；其余 Q1–Q15 未单独回复的项，按表中「推荐」列执行。
- 对象：`D:\AndroidStudioProjects\GIGI`（Android / Jetpack Compose，包名 `com.gigi.tcg`，versionName 1.0.4）
- 性质：**只调研、出方案；本轮未修改任何源码、资源、测试**。工作区仍保持 V64 交付后的未提交状态。
- 依据：本轮 7 条真机反馈 + 追加 4 项要求（双态入口/默认值、Tab 切换卡顿、进度条保留、阵营排序）+ V64 报告遗留项 + 当前工作区源码 + K30 真机实测（1080×2400、440dpi、Android 12）+ 米游社 Wiki 官方筛选定义
- 与 v4 规格的关系：v4（`2026-12-06-deck-builder-feedback-2.md`）**不回写**；本报告第 3 节登记与 v4 冲突的口径，待确认后另立 v5 规格。

---

## 0. 结论速览

| # | 反馈 | 建议结论 | 改动面 | 需拍板 |
|---|---|---|---|---|
| 1 | 满编后输入框下方的红字提示 | **删除**提示 UI、枚举、状态字段、2 个三语文案与对应源码闸门；保留卡面淡化，满编再点未选牌为静默 no-op | 小 | Q1 |
| 2 | 排序策略变化时排序图标变色 | 图标 tint 恒定 `onSurfaceVariant`，删除 `active` 参数；当前排序只在菜单里表达 | 很小 | — |
| 3 | 排序菜单选中项要用底色凸显 | Compose Material3 1.3.2 **不会**自动给选中项上底色；在选中项上加 `surfaceContainerHighest` 背景，保留勾选 | 小 | Q2 |
| 4 | 筛选面板「清除」不要用文本 | 改为 `Icons.Outlined.FilterAltOff` 图标按钮；「关闭」保持 `Icons.Outlined.Close` X | 小 | Q3 |
| 5 | 行动牌「合并 / 平铺」双态 | 入口定为抽屉右上 ⋯ 菜单的**可勾选项「行动牌平铺」**（5 字，与现有菜单最大字数一致）；选中态用 `surfaceContainerHighest` 背景 + 勾选（与排序菜单选中项一致），未选中态普通背景；**默认不合并（按字面 = 默认平铺 / 默认勾选）**；随用户偏好持久化；平铺按 id 升序、6 列、无角标、逐张展示 | 中 | Q4–Q8 |
| 6 | 切换角色时的加载进度条 | **保留**。卡池条本来就是覆盖层，不占布局；抽屉条改成**固定 4dp 槽位**（或覆盖层），显示/隐藏不再改变高度。不再默认推荐延迟或删除 | 小 | Q9 |
| 7 | Bottom Sheet 展开高度语义 | 推荐把 TabRow 提到 Scaffold 外，展开态**恒定铺满 Tab 以下**、顶边贴 Tab 底、圆角动画到 0；同时发现当前 0.77 公式**双扣手柄**，实际只有容器的 71% | 中大 | Q10–Q12 |
| 8 | 上一轮遗留项 | 给出 D-4 / D-10 / D-12 / D-13 / D-14 与 92 条 lint warning 的具体完善方法 | 分档 | 见第 4 节 |
| 9 | 角色牌 / 行动牌 Tab 切换卡顿 | K30 实测切换帧 janky 12–13%、p95 101–125ms；同 Tab 连点基线 5–6%、p95 8ms。**数据层其实已经缓存**（`remember` 不随 Tab 失效），卡顿来自组合层：单个 `LazyVerticalGrid` 换数据重建可见项、整页 state 让抽屉跟着重组、图片首帧/交叉淡入。建议按「组合边界切片 + 图片预取 + 双网格保活」分层缓存 | 中 | Q14 |
| 10 | 角色牌阵营 chip 排序 | **官方有这套顺序**：米游社 Wiki 频道 233 的 `ch_ext.filter` 中，阵营顺序为蒙德 → 璃月 → 稻妻 → 须弥 → 枫丹 → 纳塔 → 挪德卡莱 → 至冬 → 愚人众 → 镀金旅团 → 魔物 → 圣骸兽 → 寰宇劫灭。当前 App 是拼音字母序（12 项；官方 13 项里的「至冬」当前无角色，所以未显示），不是官方序；建议改为官方序 | 小 | Q15 |

**本轮最重要的一个实测发现**：`DRAWER_EXPANDED_HEIGHT_FRACTION = 0.77f` 并不是「容器高的 77%」。`BoxWithConstraints` 拿到的 `maxHeight` 已经被 `BottomSheetScaffold` 扣掉了 48dp 手柄，公式又减了一次手柄 ⇒ 实际内容高 = `(容器 − 手柄) × 0.77 − 手柄`。在 K30 上容器 646.9dp，实际展开总高只有 460.7dp，占容器 **71.2%**、占整屏 **52.8%**。这正是「展开后上不去、下面也看不全」的直接原因。

**第二个实测发现**：Tab 切换的卡顿不是「数据没缓存」。`selectTab()` 只改 `poolTab`，`DeckPool` 里筛选/搜索/排序的 `remember` key 都不含 `poolTab`，所以切换时不会重算列表。真正的成本在组合层：同一个 `LazyVerticalGrid` 换数据后要销毁/重建可见项，整页 `state` 又让收起态的抽屉一起重组（抽屉里有 30 个行动牌 `SlotCell`）。所以「加缓存」应当加在组合与图片层，而不是再搬一份数据缓存到 ViewModel。

### 0.1 rev.2 相对 rev.1 的改动

- **双态入口**：从 rev.1 的「平铺显示行动牌（默认合并）」改为你指定的「行动牌平铺」（5 字，⋯ 菜单可勾选），默认值按字面改为**默认平铺/默认勾选**，并补持久化与三语。
- **Tab 卡顿**：新增 2.8。先给出实测和「数据已缓存」的结论，再给 C0 抽屉切片 / C1 图片预热 / C3 key 收窄 / C2 双网格保活的分层方案；不改滑动手势。
- **加载条**：2.6 从「延迟或删除」改为「保留 + 抽屉固定 4dp 槽位」，卡池条保持覆盖层；新增无抖动验收。
- **阵营排序**：新增 2.9。官方 `ch_ext.filter` 确实存在你描述的「国家推出序 → 其他阵营」顺序，且在国家段末尾多一个「至冬」；当前 App 是拼音序，建议改官方序。

---

## 1. 真机实测与证据

### 1.1 几何实测（K30，1080×2400，440dpi = 2.75x）

| 项 | 实测值 | 换算 |
|---|---|---|
| 屏幕 | 1080 × 2400 px | 392.7 × 872.7 dp |
| BottomSheetScaffold 容器 | `[0,271] – [1080,2050]` | 646.9 dp 高 |
| TabRow | `[0,271] – [1080,403]` | 132 px = 48 dp |
| 搜索行 | `[149,414] – [760,546]` | 132 px = 48 dp |
| 抽屉收起态 peek | 底部 96 dp | 手柄 48 + 标题行 48 |
| 当前展开态顶边 | y = 783 | 距容器顶 512 px = 186 dp |
| 当前展开态总高 | 1267 px | 460.7 dp = 容器的 71.2% |
| 其中抽屉内容高 | 1135 px | 412.7 dp（手柄 48 dp 另计） |
| Tab 底到展开顶边的空隙 | 380 px | 138 dp（搜索行 + 约一行卡池） |
| 期望展开态顶边 | y = 403（Tab 底） | 总高 1647 px = 598.9 dp = 容器的 92.6% |
| 期望内容高 | 550.9 dp | 容器 598.9 − 手柄 48 |

### 1.2 为什么 0.77 变成了 0.712

代码：

- `DeckDrawer.kt:106-109`
  `drawerContentHeightDp(containerHeightDp, contentHeightDp) = min(content, container × 0.77 − 48)`
- `DeckDrawer.kt:181`
  调用处传入的是 `BoxWithConstraints` 的 `maxHeight.value`。
- 但 `DeckDrawer` 是 `BottomSheetScaffold` 的 `sheetContent`，其可用高度已经被扣掉 48dp 的 `DragHandle`（实测 `maxHeight` = 646.9 − 48 = 598.9 dp）。
- 于是实际 = `min(body, 598.9 × 0.77 − 48) = min(body, 413.2) dp`，实测 412.7 dp，误差来自取整。
- 总高 = 413.2 + 48 = 461.2 dp；461.2 / 646.9 = **71.3%**。

结论：现有注释「容器高 × 0.77」与实现不一致；如果只把 0.77 调大，仍然会继续双扣，且不同容器高度下比例不稳定。**建议直接删掉比例公式，用「可用高度」本身作为封顶**（见 2.7）。

### 1.3 Tab 切换帧统计（K30 / V64 已装机包）

测试动作：角色牌 → 行动牌 → 角色牌，连续 3 个来回，每个 tap 间隔 700ms；每次先 `dumpsys gfxinfo com.gigi.tcg reset`。对照组：在已经选中的「角色牌」Tab 上连点 6 次，同样间隔。

| 组 | 总帧 | Janky 帧 | 50th | 90th | 95th | 99th |
|---|---:|---:|---:|---:|---:|---:|
| Tab 切换（3 个来回） | 126 | 17（**13.49%**） | 5ms | 10ms | **101ms** | 133ms |
| Tab 切换（复测） | 155 | 19（**12.26%**） | 5ms | 11ms | **125ms** | 150ms |
| 同 Tab 连点（基线） | 153 | 8（**5.23%**） | 5ms | 7ms | **8ms** | 13ms |

结论：Tab 切换比同 Tab 连点多出约 7–8 个百分点 jank，p95 从 8ms 拉到 100ms 以上；这不是单纯的水波纹/指示器动画，而是切换时真实掉帧。证据文件：`.task/evidence/v65/v65-06-tab-switch-gfxinfo.txt`。

### 1.4 官方阵营顺序（米游社 Wiki）

数据源：`https://act-api-takumi-static.mihoyo.com/common/blackboard/ys_obc/v1/home/content/list?app_sn=ys_obc&channel_id=231` → `children[id=233]`（角色牌）→ `ch_ext` → `attribute_key = "filter"` → `label = "阵营"`。

官方 `filter.children` 原样顺序（13 项）：

```text
蒙德 → 璃月 → 稻妻 → 须弥 → 枫丹 → 纳塔 → 挪德卡莱 → 至冬
→ 愚人众 → 镀金旅团 → 魔物 → 圣骸兽 → 寰宇劫灭
```

- 这**正好就是**你说的「国家按推出顺序（蒙德→璃月→…），再跟其他阵营（愚人众→镀金旅团→…）」；官方只是在国家段末尾多了一个「至冬」。
- 角色牌频道每条 `ext` 里只有逐卡的「阵营/…」标签，没有全局顺序；`common_conf` 也没有阵营字段，`roles` 接口同样没有阵营字段。因此**官方阵营顺序的唯一权威来源就是频道 233 的 `ch_ext.filter`**。
- 当前 Wiki 角色条目里「至冬」计数为 0（即暂时没有 `阵营/至冬` 的角色牌），其余 12 类都有角色。官方筛选项仍保留「至冬」，说明它是预留项。
- 证据文件：`.task/evidence/v65/v65-05-wiki-camp-order.txt`。

### 1.5 本轮证据文件

- `.task/evidence/v65/v65-01-limit-hint.png`：满 30 后点未选行动牌，搜索行下方出现红字「行动牌已满 30 张」，叠在卡池第一行上方。
- `.task/evidence/v65/v65-02-expanded-077.png`：当前展开态；顶边在搜索行下方约一行处，搜索框可见但卡池只剩约两行，抽屉内行动牌只显示两行。
- `.task/evidence/v65/v65-03-sort-menu.png`：排序菜单只有勾选、无选中底色；菜单锚点是排序图标，不是输入框。
- `.task/evidence/v65/v65-04-filter-header.png`：筛选头部「清除」是灰色文本按钮，右侧是关闭 X。
- `.task/evidence/v65/v65-05-wiki-camp-order.txt`：官方频道 233 的阵营筛选项顺序 + 当前条目阵营计数。
- `.task/evidence/v65/v65-06-tab-switch-gfxinfo.txt`：Tab 切换与同 Tab 连点的 `gfxinfo` 帧统计原文。

> 以上截图只作为现状证据，不是本轮交付物；本轮交付物是本报告。

---

## 2. 逐项分析

### 2.1 满编红字提示：删除

#### 现状

- `DeckPool.kt:351-366`：`state.inlineHint == DeckInlineHint.RoleLimit / ActionLimit` 时渲染 `Text`，颜色 `colorScheme.error`，位置在搜索行/横幅之后、`Box { 列表 }` 之前。
- `DeckBuilderViewModel.kt:96` 状态字段、`:111` 枚举 `DeckInlineHint { RoleLimit, ActionLimit }`。
- 触发点：`:323`（`toggleRoleCard` 满员分支）、`:346`（`cycleActionCard` 满 30 且 `count == 0` 分支）。
- `showInlineHint()`（`:412-418`）设 2.5 秒后自动清除；`applyHistory(:405)` 与 `setDraft(:577)` 也会清空。
- 三语文案：`deckbuilder_role_limit_hint` / `deckbuilder_action_limit_hint`（`values:434-435`、`values-en:433-434`、`values-zh-rTW:431-432`）。
- 源码闸门：`DeckBuilderSourceGateTest.kt:203` 断言「满员仍要给内联提示」。

#### 为什么现在要删

v4 的 §3.11 提示矩阵把「角色已满 3」「行动牌满 30」列为「必要：卡池内联短提示」，理由是「没有可见变化，必须解释为什么点不进去」。本轮口径改为：**满编后点其他牌不需要任何提示**。这是一次明确的口径反转，不是实现偏差。

#### 删除清单

1. `DeckPool.kt`：删除 351–366 整块；确认 `stringResource`、`DeckInlineHint` 引用一并消失。
2. `DeckBuilderViewModel.kt`：
   - 删除 `inlineHint` 字段（:96）；
   - 删除 `enum class DeckInlineHint`（:111）；
   - 删除 `showInlineHint()`（:412–418）；
   - 删除 `toggleRoleCard` 满员分支的 `showInlineHint(...)`（:323），保留 `return`；
   - 删除 `cycleActionCard` 满 30 分支的 `showInlineHint(...)`（:346），保留 `return`；
   - 删除 `applyHistory`（:405）与 `setDraft`（:577）里的 `inlineHint = null`。
3. 三语 `strings.xml`：删除 2 个 key × 3 个 locale。
4. `DeckBuilderSourceGateTest.kt`：
   - 把 :203 的「必须包含」改成反向闸门「源码不得再出现 `DeckInlineHint` / `inlineHint`」；
   - 把 2 个 key 加进「死键必须保持删除」的闸门列表。
5. 注释：`DeckBuilderViewModel.kt:313`、`:331` 提到「内联提示」的段落同步改写。

#### 行为定义

- 满 3 角色后点未选角色：`toggleRole` 返回原对象，`toggleRoleCard` 直接 `return`，无状态变化、无 Toast、无 Snackbar、无震动。
- 满 30 张后点未选行动牌：`cycleAction` 返回原草稿，`cycleActionCard` 直接 `return`。
- 满 30 张后点**已选**行动牌：仍然正常 2→1→0（现有语义不变）。
- 卡面淡化保留：`DeckPool.kt:420`（角色）、`:443`（行动牌）的 `dimmed` 是静态可负担性提示，不是点击反馈；长按详情、点击涟漪保留。

#### 影响与风险

- 删除后「点了没反应」会变成完全静默；这是本轮明确要求。读屏用户也拿不到「已满」的解释，但工程已明确不做应用内无障碍专项，这里只做记录。
- 若担心「死点击」，可考虑把满编时未选牌直接设为 `enabled = false`（见 Q1），但那会连涟漪和长按详情一起丢掉；默认不建议。

---

### 2.2 排序图标颜色：恒定

#### 现状

- `DeckPool.kt:308-312` 调用 `SortMenuButton(selected = activeSort, active = activeSort != DeckSort.Default, ...)`。
- `DeckPool.kt:500-527`：`tint = if (active) primary else onSurfaceVariant`。
- 因此从「默认」切到「首字母」时，图标会从灰变紫；这就是本轮说的「排序策略改变时图标颜色改变」。

#### 方案

- 删除 `active` 参数；`tint` 恒为 `MaterialTheme.colorScheme.onSurfaceVariant`。
- KDoc 从「当前不是默认时图标用主色」改为「图标不表达选中态；选中态由菜单勾选/底色表达」。
- 不新增字符串、不改布局。

#### 测试

- 可选源码闸门：`DeckPool.kt` 不再出现 `active = activeSort` / `if (active)` 的排序 tint；避免以后又加回来。
- 现有 `DeckBuilderSourceGateTest` 的「排序图标必须是 SwapVert」保留。

---

### 2.3 排序菜单选中项：加 Exposed Menu 同款底色

#### 现状

- `DeckPool.kt:510-525`：普通 `DropdownMenu` + `DropdownMenuItem`；选中项只靠 `leadingIcon = Icons.Outlined.Check`。
- 菜单容器是普通 `DropdownMenu`，锚点是排序 `IconButton`，**不是** `ExposedDropdownMenuBox`。

#### 技术事实（Compose Material3 1.3.2）

- 反编译 `material3-android-1.3.2` 的 `MenuItemColors`：只有 `textColor / leadingIconColor / trailingIconColor` 及其 disabled 变体，**没有 `containerColor`**。
- 因此 `DropdownMenuItem` 不会自动给选中项上底色；必须手动加背景（或等未来版本）。
- Material View（MDC）的 `MaterialAutoCompleteTextView.simpleItemSelectedColor` 默认值就是 `?attr/colorSurfaceContainerHighest`；菜单容器默认 `colorSurfaceContainer`。这正是你说的「Exposed Menu 自带的背景颜色改变方式」的来源。
- Compose 1.3.2 没有 `SelectableDropdownMenuItem` / `MenuDefaults.selectableItemColors(containerColor = ...)` 这套新 API；如果未来升级 material3 到 1.4+，可以迁移到官方 selectable item，不必手写背景。

#### 方案

```kotlin
val selectedBg = MaterialTheme.colorScheme.surfaceContainerHighest
DropdownMenuItem(
    modifier = if (sort == selected) Modifier.background(selectedBg) else Modifier,
    text = { Text(sortLabel(sort)) },
    leadingIcon = if (sort == selected) {{ Icon(Icons.Outlined.Check, null) }} else null,
    onClick = { onPick(sort); open = false },
)
```

- 保留勾选：底色 + 勾选是双重编码，色弱用户也能分辨；也是当前工程里排序菜单已有的视觉语言。
- 背景铺满 item 宽度，菜单自身有 8dp 上下内边距，不会顶到圆角；不需要额外 `clip`。
- 文本/图标颜色不变，避免「选中项变成另一种主色」的噪声。

#### 不建议的做法

- 把排序菜单改成 `ExposedDropdownMenuBox`：它需要一个只读 `TextField` 作锚点，排序按钮会变成输入框外观；语义和视觉都不合适。
- 用 `secondaryContainer` 做主底色：更抢眼，但与筛选漏斗的主色 tint、计数胶囊的 `secondaryContainer` 会混在一起；默认还是 `surfaceContainerHighest`（见 Q2）。

---

### 2.4 筛选面板：清除改图标

#### 现状

`DeckFilterSheet.kt:64-84`：

- 标题 `Text(筛选)`；
- `TextButton(onClick = onClearFilters, enabled = hasFilter) { Text("清除") }`；
- `IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = "关闭") }`。

#### 方案

- 清除：`IconButton(onClick = onClearFilters, enabled = hasFilter) { Icon(Icons.Outlined.FilterAltOff, contentDescription = stringResource(R.string.deckbuilder_filter_clear)) }`。
- 关闭：保持 `Icons.Outlined.Close` + `action_close`。
- 位置：标题 `weight(1f)` 之后、关闭 X 之前；两个 48dp 图标并排，清除在左、关闭在右。
- `deckbuilder_filter_clear` 继续作为 contentDescription（不显示文本），无需新增 key；若希望读屏更明确，可把三语文案从「清除」改成「清除全部筛选条件」，见 Q3。
- 无筛选时 `enabled = false`，M3 自动给 disabled 透明度；与现状一致。

#### 为什么是 FilterAltOff

- 斜杠漏斗 = 「取消筛选」，与「关闭面板」的 X 形状差异明显；
- `DeleteSweep` 容易被理解成「删除数据」；
- `FilterListOff` 是列表形态，和当前漏斗图标不连续；
- `material-icons-extended:1.7.6` 已包含 `outlined/FilterAltOffKt.class`（本轮已核对 classes.jar），不需要新增依赖。

#### 测试

- 源码闸门：`DeckFilterSheet.kt` 必须包含 `Icons.Outlined.FilterAltOff`，且不得再出现 `Text(stringResource(R.string.deckbuilder_filter_clear))`；关闭仍为 `Icons.Outlined.Close`。

---

### 2.5 行动牌「合并 / 平铺」双态

#### 现状（合并态）

- 数据：`actionStacks(draft)`（`DeckRules.kt:108-114`）按 id 升序聚合，`ActionStack(id, count)`。
- 渲染：`DeckDrawer.kt:508-546` 的 `ActionStackGrid`，`stacks.chunked(6)`，每格 `SlotCell`，角标 `×N`（`my_deck_card_count_prefix`）。
- 交互：点卡面 = 该牌 −1（`:572`）；点角标 = 清空该叠（`:574`）；长按 = 详情。
- 高度：`drawerBodyHeightDp(containerWidthDp, actionStackCount, hasResolveFailure)`（`:116-141`），按 6 列算行数。

#### 导出图的平铺规则（参照）

- `DeckImageExport.kt:374`：`expandActionCardsByCount()` 把每张牌按 `num` 展开成逐张。
- 6 列（`DECK_ACTION_GRID_COLUMNS`），行数 `actionGridRows`；画布高度固定按 30 张 = 5 行预留（`:265-271`），不足 30 时末行留空，官方参考图没有 `×N` 角标。
- 平铺态的视觉目标就是「和导出图一样」：同名牌不合并、逐张占格、无角标、6 列。

#### 建议的状态与数据

```kotlin
enum class DeckActionLayout { Merged, Flat }
// 用户口径「默认不合并」按字面 = 默认 Flat；见下方「默认值语义」
```

- 纯函数：`actionTiles(draft, layout): List<Int>`：
  - `Merged` = `actionStacks(draft).map { it.id }`（每格一个牌种，仍由 `count` 决定角标）；
  - `Flat` = `actionStacks(draft).flatMap { stack -> List(stack.count) { stack.id } }`。
  - 用 `actionStacks` 做中间层，保证平铺顺序 = id 升序、同名牌相邻，与合并态/分享码的顺序一致；不要直接用 `draft.actionIds` 的入组顺序（同名牌会被打散）。
- 高度：平铺时 `actionTileCount = draft.actionIds.size`；合并时 = `stacks.size`。`drawerBodyHeightDp` 的参数改名为 `actionTileCount`，注释同步。
- 角标：平铺时 `SlotCell(count = null, onRemoveAll = null)` ⇒ `DeckCardFace.badgeText = null`，且没有 `onCountClick`。
- 交互：点卡面 −1；长按详情；同名牌的任意一张被点，移除的是该 id 的一张（列表重建后表现为最后一张消失）。
- 清空同名牌：平铺没有角标入口，见 Q6。

#### 入口：已按你的要求拍板

**位置**：抽屉右上 ⋯ 菜单（`DeckDrawer.kt:350-389` 的普通 `DropdownMenu`），不再考虑标题行图标或小节标题右侧控件。

**文案**：`行动牌平铺`，正好 5 个汉字。现有菜单项：导入（2）、生成分享码（5）、导出卡组图（5）、清空（2）；5 字与当前最大字数一致，不会把菜单撑宽。不要用「平铺显示行动牌」（7 字），也不要让文案在「合并/平铺」之间互换。

三语建议：简中「行动牌平铺」/ 繁中「行動牌平鋪」/ 英文 `Flat action cards`（16 字符，短于现有 `Export deck image` 的 17 字符，不会成为新的最宽项）。

**形态**：可勾选项。勾选 = 平铺；不勾选 = 合并。建议放在「导出卡组图」之后、`HorizontalDivider()` 之前；它属于显示偏好，和导入/分享/导出/清空这几个牌组动作用分隔线隔开。点击后关闭菜单，让用户立刻看到抽屉变化。

**默认值语义（已确认）**：你说「默认不合并」，本报告按字面解释为 **默认 `Flat`（平铺）/ 菜单默认勾选**；2026-12-07 已确认无需修改。若未来要改成默认合并，只需把默认值改为 `Merged`、菜单默认不勾选。

**勾选态的实现（rev.2 最终口径）**：它不仅是「有没有勾」，而是**双态**：

```kotlin
val flatSelectedBg = MaterialTheme.colorScheme.surfaceContainerHighest
DropdownMenuItem(
    modifier = if (isFlat) Modifier.background(flatSelectedBg) else Modifier,
    text = { Text(stringResource(R.string.deckbuilder_action_layout_flat)) },
    leadingIcon = if (isFlat) {{ Icon(Icons.Outlined.Check, null) }} else null,
    onClick = { onToggleLayout(); open = false },
)
```

- **选中态（平铺）**：`Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)` + 前置勾选，和 2.3 排序菜单选中项**逐字一致**：同一个 token、同一段 `Modifier.background`、同样保留勾选、文本/图标颜色不变。
- **未选中态（合并）**：`Modifier`（普通菜单背景，不额外加色），不显示勾选。
- 不要把未选中态做成灰色/透明黑，也不要给选中态换 `secondaryContainer`；用户明确要求与排序菜单选中项一致，两处必须共用同一个颜色表达式，避免以后改一处漏一处。
- 不要用 `Checkbox` 放在 trailing（会把 5 字文案挤窄），也不要把整个菜单改成 `ExposedDropdownMenuBox`（需要只读 `TextField` 做锚点，按钮会变成输入框外观）。读屏可用 `Modifier.toggleable` 或 `stateDescription`，但不作为本轮硬要求。

#### 持久化

- 现有 `deckbuilder_ui` SharedPreferences 已在 `DeckBuilderRoute.kt:107` 使用（`gesture_hint_seen`）。新增 key `action_card_layout`，值 `flat` / `merged`；读取时缺省或非法值一律回落 `flat`（按「默认不合并」）。
- 这里的「持久化」指**本机偏好**（重启/升级保留），不上云、不跟账号走；当前工程没有账号级 UI 偏好存储。若你要跨设备同步，需要另立存储方案，不在本轮范围。
- 读取放在 Route：`var actionLayout by rememberSaveable { mutableStateOf(readActionLayout(hintPrefs)) }`；切换时写回。`rememberSaveable` 负责配置变更/进程重建的临时恢复，SharedPreferences 负责跨启动持久化。
- 备选：放进 `DeckBuilderUiState` + ViewModel 读写 prefs；好处是测试可在状态层断言，坏处是 VM 多一个 Android 依赖。默认仍选 Route 级；如果 Q14 决定把 Tab 内容做成双网格保活，`actionLayout` 也应放在 Route 层，避免切换布局时重建状态。

#### 测试

- 纯函数 `actionTiles`：
  - 30 张、含重复 ⇒ 30 个 tile，同 id 相邻；
  - 合并态 8 种牌 ⇒ 8 个 tile；
  - 空牌组 ⇒ 空列表。
- 默认值与持久化：
  - 首次读取（无 key / 非法值）⇒ `Flat`；
  - 写入 `merged` 后重建 Route ⇒ 仍为 `Merged`；
  - 菜单默认勾选态与 `Flat` 一致。
- 高度：`drawerBodyHeightDp(360f, 30, false)` 仍为 719.70；平铺 30 张与合并 30 张同高；平铺 30 张但只有 8 种牌时，行数从 2 行变 5 行（这个差异要有测试）；默认 `Flat` 时首次展开就是 5 行高。
- 源码闸门：
  - 平铺分支不得出现 `badgeText =` / `my_deck_card_count_prefix`；
  - `ActionStackGrid` 必须接收 `layout` 或 `tiles`；
  - ⋯ 菜单必须出现 `R.string.deckbuilder_action_layout_flat`，且该三语文案长度为 5（中文；英文另行约束不溢出）。
- 真机：合并/平铺各一张截图；平铺态确认无 `×N`、6 列、点一张少一张、长按详情仍在；重启 App 后勾选态保留。

---

### 2.6 切换角色时的加载进度条

#### 两条进度条，语义不同

| 位置 | 状态字段 | 触发 | 真实工作 | 影响 |
|---|---|---|---|---|
| 卡池列表顶部（`DeckPool.kt:452-458`） | `poolLoading` | 角色增删、导入、清空、撤销/重做导致角色组合变化（`reloadActionsForRoles`，VM :511-548） | 调 `cardsquareRepository.actionCards(roleIds)` 重取行动牌池；天赋/元素共鸣只对特定角色组合返回，必须服务端判定；返回后 `reconcileActions` 可能剔除草稿里不再合法的牌 | 返回前列表仍是旧组合的池子；失败走 `poolFailed` 横幅；**当前 `enabled = !busy && !resolving` 不包含 `poolLoading`，所以进度条期间卡牌仍可点** |
| 抽屉标题行下方（`DeckDrawer.kt:194-195`） | `resolving` | 首次进入 / 重试（`loadCatalog`，VM :475/:494/:502） | 串行拉角色全量 + 行动牌目录并解析卡面；`retryResolveCards` 用 `!resolving` 判据（:238） | 首次进入时和 `poolLoading` 同时为 true，两条可能同时出现；角色切换只走 `poolLoading`，不会点亮这条 |

#### 为什么你看到的是「瞬时」

- `CardsquareRepository.actionCards()` 有内存缓存 + 磁盘缓存，key = 排序去重后的角色 id 串（`CardsquareRepository.kt:83-99`）。
- 绝大多数角色组合之前已经取过 ⇒ 缓存命中，请求在一个帧内返回；但 `reloadActionsForRoles` 仍然先把 `poolLoading` 置 true，再在协程里置 false ⇒ 至少闪一帧进度条。
- 只有「没见过的角色组合」才会真的走网络，这时进度条才有持续时间。

#### 它到底表示什么

准确语义：**「当前展示的行动牌池是按旧角色组合取的，正在按新组合重取；返回后可能剔除不再合法的牌（天赋/共鸣/费用等）。」** 它不是「界面正在重绘」，也不是「卡面图片正在加载」。

#### 结论：保留，但改成「恒定槽位」

你已经理解了两条进度条的语义，并决定保留。本轮不再把「延迟 300ms」或「删除」作为默认方案；需要解决的是**显示/隐藏不能改变下方布局高度**。

**卡池条（`DeckPool.kt:452-458`）**：它已经是 `Box` 里的 `align(TopCenter)` 覆盖层，没有参与 Column 高度计算，因此本身不会引起布局抖动。保持现状即可；它唯一的问题是会盖住卡池第一行顶部 4dp，这是覆盖层的代价，不是抖动。若以后要避免遮挡，可给列表 `contentPadding.top` 恒定加 4dp，但那会永久下移，不是本轮必须。

**抽屉条（`DeckDrawer.kt:194-195`）**：现在是 `Column` 里的 `if (state.resolving) LinearProgressIndicator(...)`，出现时新增 4dp，把下面的 `weight(1f)` 内容区压缩/下推；如果 Q11 选内容驱动高度，外层 Column 还会整体长高 4dp，Sheet 顶边跟着动。这是抖动的唯一来源。

推荐实现：**固定 4dp 槽位**。

```kotlin
// 放在标题行与内容区之间，恒定占 4dp；只切换可见性，不切换高度
Box(
    modifier = Modifier
        .fillMaxWidth()
        .height(4.dp),
) {
    if (state.resolving) {
        LinearProgressIndicator(modifier = Modifier.fillMaxSize())
    }
}
```

- 显示/隐藏只改变这个 4dp 盒子内部是否画线；Column 的子项高度不变，下方内容不会跳。
- 代价是收起/展开态都永久多 4dp 空白（标题行与内容之间）；这是稳定布局的必要成本。若不想留白，备选是**覆盖层**：把进度条放进包裹内容区的 `Box`，`align(TopCenter)`，并给内容区恒定 `padding(top = 4.dp)` 防止盖住第一行——高度同样恒定，只是空白藏在内容内边距里。
- 不要用 `AnimatedVisibility(expandVertically/shrinkVertically)`：它动画的正是高度，仍会推下方内容；也不要把两条进度条合并成一个布尔值，它们的语义不同（`poolLoading` = 重取行动牌池；`resolving` = 首次/重试解析卡面）。
- 如果以后仍想「缓存命中不闪」，可以在固定槽位的基础上再加 300ms 延迟；延迟只影响可见性，不影响高度。它是可选微调，不是本轮结论。

#### 验收

- 在 K30 上触发 `resolving`（清数据后首次进入，或点重试）与结束，用 `uiautomator dump` 比较进度条下方第一个内容节点（角色小节标题/第一张卡）的 `bounds.top`，前后必须完全一致。
- 触发 `poolLoading`（切换角色组合）时，卡池列表第一个卡片的 `bounds.top` 不得变化；卡池条仍覆盖在列表顶部。
- 源码闸门：`DeckDrawer.kt` 中 `state.resolving` 的 `LinearProgressIndicator` 必须位于 `height(4.dp)` 的 `Box` 内，不得再作为 `Column` 的直接条件子项。

---

### 2.7 Bottom Sheet 展开高度与圆角

#### 现状结构

- `DeckBuilderRoute.kt:138-163`：`BottomSheetScaffold(sheetPeekHeight = DRAWER_PEEK_HEIGHT(96dp), containerColor = Transparent, sheetContent = DeckDrawer(...))`；内容区 `DeckPool(...)`。
- **TabRow 在 `DeckPool` 内部**（`DeckPool.kt:272-283`），所以 Scaffold 容器顶 = Tab 顶，Tab 占了 body 的 48dp。
- 抽屉高度由 `DeckDrawer.kt:106-109` + `:181` 决定；形状用 Scaffold 默认 `sheetShape`（M3 expanded shape，顶部 28dp 圆角）。
- 实测展开顶边 783、总高 460.7dp；Tab 底 403、期望总高 598.9dp。差距就是 1.2 与 1.1 的公式问题。

#### 语义目标

- 收起态：只露标题行，用户在卡池里选牌——语义明确，保持不变。
- 展开态：**牌组管理面板**。它应该完全盖住搜索框和下方列表，顶边与 Tab 底严丝合缝，圆角收平；用户在面板里看/删牌，不再同时操作卡池。
- 两个状态互斥，不再出现「展开到一半、上面不能点、下面看不全」的中间态。

#### 结构方案

| 方案 | 做法 | 优点 | 缺点 | 工作量 |
|---|---|---|---|---|
| **A. TabRow 提到 Scaffold 外**（推荐） | Route 用 `Column { TabRow(...); BottomSheetScaffold(...) { DeckPool(...) } }`；TabRow 从 `DeckPool` 移除 | Scaffold 天然只覆盖 Tab 以下；展开高度 = body 高，**不需要任何 Tab 高度常量**；任何字号/横竖屏都严丝合缝 | 要动 `DeckPool` 签名与 Route 结构；`onSelectTab` 从 Pool 移到 Route | 中 |
| B. 保留结构，公式减 48dp | `drawerContentHeightDp` 的封顶改成 `maxHeight − 48dp(Tab) − 48dp(手柄)` | 一行改动；视觉与 A 等价（当前 Tab 恰好 48dp） | 48dp 是跨组件魔数；Tab 高度/分隔线变化就错位；仍然保留一套高度数学 | 小 |
| C. 测量 Tab 实际高度 | `onGloballyPositioned` 取 TabRow 高度，传入纯函数 | 不写死 48dp；精确 | 多一次测量回调和首帧对齐问题；复杂度接近 A | 中 |

**推荐 A**。理由：当前 bug 的根因就是「用一个比例去猜另一个组件占了多少高度」；A 让「可用高度」由布局本身给出，公式退化成 `min(内容, 可用)` 或直接 `fillMaxSize`，不再有第二套几何真理。

#### 展开高度策略

| 策略 | 行为 | 评价 |
|---|---|---|
| **A. 恒定铺满 Tab 以下**（推荐） | 展开 = 整个 body 高；内容不足时底部留空，内容多时内部滚动 | 语义最清楚：展开就是「牌组管理」，和牌组大小无关；圆角永远可以收平；空牌组展开会有空白，但这是明确代价 |
| B. 内容驱动、封顶到 body | 空牌组展开只有内容高，30 张才铺满 | 保留 v4「不强行撑满」的口径；但展开高度随牌数变化，语义又回到「看情况」；空/短牌组时顶边不贴 Tab，圆角不能无条件收平 |

推荐 A，但这会**反转 v4 §3.4.1「内容不足时按自然高度，不强行撑满」**；如果你更在意空牌组的留白，选 B。两者在满编 30 张时视觉一致（都铺满），差别只在短牌组。

#### 圆角

- `BottomSheetScaffold(sheetShape = ...)` 接受一个 `Shape`；用 `animateDpAsState` 在 `sheetExpanded`（`sheetState.targetValue == SheetState.Expanded`，Route :106 已在读）时把半径从默认 28dp 动画到 0。
- 代码形状：

```kotlin
val corner by animateDpAsState(if (sheetExpanded) 0.dp else 28.dp, label = "sheetCorner")
sheetShape = RoundedCornerShape(topStart = corner, topEnd = corner)
```

- 这是「落位后动画」，不是「拖动过程中跟手变平」。M3 的 `sheetShape` 是静态参数，`SheetState` 的偏移不是快照状态；要让圆角跟手需要自定义 sheet 布局，不建议为这个细节改造。
- 如果选 Q11-B（内容驱动），只有「内容 ≥ body」时顶边才贴 Tab；圆角是否只在贴顶时变平需要额外回传「是否铺满」状态（Q12）。

#### 阴影与缝隙

- `BottomSheetScaffold` 默认 `sheetShadowElevation` 1dp；展开贴顶时，这条阴影会在 Tab 下方形成一条细线，可能看起来像分隔线，也可能显得「没对齐」。
- 可选：展开态把 `sheetShadowElevation` 设为 0dp，靠 TabRow 自己的 divider 分界；或保留 1dp 作为层次。见 Q12/Q13。

#### 对测试的影响

- `DeckBuilderSourceGateTest.kt:194` 的「0.77」断言删除；新增「不得再出现 `DRAWER_EXPANDED_HEIGHT_FRACTION` / 双扣手柄」的闸门。
- `DeckDrawerLayoutTest.kt`：
  - 若选 Q11-A（恒定铺满）：`drawerContentHeightDp` / `drawerBodyHeightDp` 可整体删除，只保留 peek = 96dp 的断言；原 568 / 621.9 / 75.2 / 75.97 等字面量全部作废。
  - 若选 Q11-B（内容驱动）：`drawerContentHeightDp` 改成 `min(content, available)`，字面量重算；例如 `(800, 600) = 600`、`(800, 900) = 800`、`(40, 300) = 48`、`(160, 300) = 160`。
- `DeckDrawerLayoutTest` 里 D-14 的 68dp 间接断言随高度函数删除而消失，需要改成直接断言常量（见 4.5）。

#### 其他细节

- 收起态 peek 96dp、标题行点击展开、返回键先收起——全部保持不变。
- 展开后收起仍靠下拉手柄/返回键；本轮不新增「点标题收起」，避免和「点标题展开」二义。
- TabRow 外提后，`DeckPool` 不再需要 `onSelectTab` 参数；Route 直接给 TabRow 传 `viewModel::selectTab`。

### 2.8 角色牌 / 行动牌 Tab 切换卡顿：缓存在哪一层

#### 先说结论

这不是「没缓存数据」的问题，恰恰相反：**数据层已经缓存了**。

- `DeckBuilderViewModel.kt:243`：`selectTab(tab)` 只执行 `_uiState.update { it.copy(poolTab = tab) }`，不触发任何请求、不重算池子。
- `DeckPool.kt:195-234`：`roles` / `actions` / `roleGroups` / `actionGroups` 都是 `remember(key...)`；这些 key 里**没有 `poolTab`**。Tab 切换时 key 不变，四个结果都直接复用。
- 因此「再把筛选/排序结果搬到 ViewModel 做缓存」不会解决这个卡顿；真正的成本在**组合层**。

#### 实测

见 1.3：Tab 切换 janky 12–13%、p95 101–125ms；同 Tab 连点基线 5–6%、p95 8ms。切换确实多掉了一批帧。

#### 卡顿来自哪（按可能性排序）

1. **单个 `LazyVerticalGrid` 换数据，可见项整体重建**
   - `DeckPool.kt:397-451` 只有**一个** `LazyVerticalGrid`；`state = if (showingRoles) roleGridState else actionGridState`，内容用 `if (showingRoles) { 角色分组 } else { 行动牌分组 }`。
   - 切换时网格节点还在，但数据源、列数、`LazyGridState` 全换；当前屏幕上的约 20–30 个 `PoolCard` 会被 dispose，再按新数据 compose 一批。每个 `PoolCard` 都带 `DeckCardFace` + `AppImage`，首帧要重新建立绘制节点；即使 Coil 命中内存缓存，也有组合/测量/绘制成本。
   - `PoolCard` 的 `card.copy(thumbUrl = ...)` 每次组合都会新建一个 `DeckCard` 实例；`DeckCardFace` 内部若按引用比较，可能进一步降低跳过率。

2. **整页 `state` 让收起态抽屉跟着重组**
   - `DeckBuilderRoute.kt:145-161` 把整个 `state` 传给 `DeckDrawer`；`poolTab` 一变，`DeckBuilderUiState` 整体 `equals` 为 false，`DeckDrawer` 必然重组。
   - `DeckDrawer.kt:165-166` 每次重组都 `actionStacks(draft)`；`:213-250` 即使抽屉收起，也仍然 compose `RoleSlots` + `ActionStackGrid`（最多 30 个 `SlotCell`）。这些 `SlotCell` 的 lambda 每次都是新实例，`ActionStackGrid`/`SlotCell` 很难跳过。
   - 这是「Tab 切换只改了一个枚举，却让抽屉里 30 张牌跟着重组」的典型放大。

3. **图片首帧/交叉淡入**
   - `AppImage.kt:47-53` 每个 `AppImage` 都建 `ImageRequest` + `rememberAsyncImagePainter`，`crossfade(300)`。
   - Coil 的 memory/disk cache 已经存在，但第一次切到某 Tab 时，当前屏幕的 24–30 张图仍要重新绑定 painter；如果某些图不在内存缓存，还会触发解码。300ms 交叉淡入会把「换图」变成一段持续动画，主观上更像卡顿。

4. **编辑时两个 Tab 的列表都被无效化（不是 Tab 切换，但会加重日常卡顿）**
   - `DeckPool.kt:195-214` 的 `roles` key 含 `state.draft.roleIds`；`:215-228` 的 `actions` key 含 `state.draft.actionIds`，而且**不管 `roleOnlySelected` / `actionOnlySelected` 是否为 true 都放在 key 里**。
   - 结果：每加/减一张牌，两个 Tab 的筛选、搜索、分组、排序全部重算，即使当前只看角色牌、且没开「仅看已选」。313 张行动牌的分组排序不算致命，但会叠加到点击帧上。

#### 缓存分三层，不要混为一谈

| 层 | 现状 | 本轮建议 |
|---|---|---|
| 数据缓存 | 已有：`remember` + `CardsquareRepository` 内存/磁盘缓存 | 不重复造；只修「key 过宽」（见 C3） |
| 组合缓存 | 无：切 Tab 就重建可见项；抽屉跟着整页重组 | 主攻方向：切片、延迟 compose、必要时双网格保活 |
| 图片缓存 | Coil 默认 memory/disk；无预热、列表仍 crossfade | 稳定 cache key、列表关 crossfade、空闲预取下一 Tab 首屏 |

#### 具体方案

**C0（低风险，先做）：把抽屉从 `poolTab` 的重组里切出去**

- 新增 `@Immutable data class DeckDrawerUiState(...)`，只含抽屉真正用到的字段：`draft`、`cards`、`resolving`、`resolveFailed`、`autoRemovedCount`、`canUndo`、`canRedo`、`busy`、`roleWikiIndex` 等；**不含 `poolTab`、筛选、搜索、排序**。
- Route 用 `remember(state.draft, state.cards, state.resolving, ...) { DeckDrawerUiState(...) }` 构造；Tab 切换时这个切片 `equals` 不变，`DeckDrawer` 可直接跳过。
- `onOpenCard` 等 lambda 用 `remember(state.cards, state.roleWikiIndex)` 固定，避免每次重组新建 lambda 把跳过率打回原形。
- 抽屉收起时（`sheetState.targetValue == PartiallyExpanded`）只 compose 标题行；展开后再 compose 内容。这样收起态不再维护 30 个 `SlotCell`，Tab 切换也不会连带它们。展开瞬间会一次性 compose 内容，可配合下面的图片预热；如果展开也卡，再考虑「展开前预组合」而不是一直全量组合。

**C1（低风险）：图片缓存与预热**

- `AppImage` 增加 `crossfade: Boolean = true` 参数；卡池 `PoolCard` 传 `false`（列表滚动/切 Tab 不需要 300ms 淡入），详情页保持 `true`。
- `ImageRequest` 显式设置稳定 `memoryCacheKey` / `diskCacheKey`（用卡牌 id 或去掉缩放参数的 URL），避免同一张牌在不同 URL 变体下重复解码。
- 在角色牌 Tab 空闲时（`LaunchedEffect(showingRoles)` + `withFrameNanos`/`yield`），用 Coil `ImageLoader.enqueue` 预取行动牌池首屏 2 页的 `poolThumbUrl`；反向同理。只预取前 12–18 张，不要全量 313 张，避免内存和流量反噬。
- 这一步不会减少组合次数，但能把「首次切过去白屏/闪烁 + 淡入」压下去，主观卡顿会明显减轻。

**C2（中风险，验收不达标再上）：双网格保活**

- 把角色网格、行动网格拆成两个独立 composable，各自持有 `LazyGridState`；外层 `Box` 同时保留两者：
  - 当前 Tab：`Modifier.fillMaxSize()`；
  - 非当前 Tab：`Modifier.fillMaxSize().graphicsLayer { alpha = 0f }`，并用 `pointerInput` 吞掉命中、`clearAndSetSemantics {}` 清掉读屏/焦点，避免透明层仍可点、仍被 TalkBack 读到。
- 切换只改 alpha/命中/语义，**不销毁另一个网格的组合**；可见项、图片 painter、滚动位置都保住。代价是内存里常驻两套可见项（约 40–60 个 `PoolCard`），以及需要仔细处理焦点/读屏；Coil 的 bitmap 本身共享内存缓存，主要多的是组合节点。
- 不改横向滑动手势：仍然是点 Tab 切换，不引入 `HorizontalPager`（Pager 会新增左右滑，违反「不改滑动手势」）。

**C3（低风险，顺手做）：修 `remember` 的过宽 key**

- 把「仅看已选」从基础筛选里拆出来：
  ```kotlin
  val roleBase = remember(rolePool, elementFilters, weaponFilters, campFilters, roleQuery, roleWikiMeta) {
      searchRolePool(filterRolePoolMulti(...), roleQuery)
  }
  val roles = remember(roleBase, roleOnlySelected, draft.roleIds) {
      if (roleOnlySelected) roleBase.filter { it.id in draft.roleIds } else roleBase
  }
  ```
  行动牌同理。这样没开「仅看已选」时，加/减牌不会让另一 Tab 的 313 张牌重新分组排序。
- `LazyVerticalGrid` 的 `items` 加 `contentType = { if (showingRoles) "role" else "action" }`，帮助复用池区分两种卡面布局；`key` 继续用稳定 id。

#### 推荐顺序与验收

1. 先做 **C0 + C1 + C3**（低风险，不动滑动手势），按 1.3 的方法复测。
2. 目标：Tab 切换 janky ≤ 同 Tab 基线 + 2 个百分点（约 ≤ 8%），p95 ≤ 20ms；滚动位置、选中态、长按详情、读屏节点均无回归。
3. 若 p95 仍 > 50ms，再上 **C2 双网格保活**；此时才需要评估内存与透明层语义的代价。

### 2.9 角色牌阵营 chip 排序：官方顺序存在，当前是拼音序

#### 当前实现

`DeckPool.kt:95-109` 的 `CAMP_FILTER_OPTIONS` 是 12 项，顺序为：

```text
稻妻 → 镀金旅团 → 枫丹 → 寰宇劫灭 → 璃月 → 蒙德
→ 魔物 → 纳塔 → 挪德卡莱 → 圣骸兽 → 须弥 → 愚人众
```

这是**拼音首字母/拼音序**（D、D、F、H、L、M、M、N、N、S、X、Y），不是游戏阵营顺序。注释「顺序按图鉴实测的 12 类」只说明了来源是图鉴值，没有说明排序依据。实际显示还会被 `available = roleMeta.values.mapNotNull { it.camp }.toSet()` 过滤（`DeckFilterSheet.kt:191-215` 的 `MultiTextFilterSection` 只画 available 里的项）。

#### 官方数据源核查结果

| 数据源 | 是否有阵营字段 | 是否能给出阵营顺序 |
|---|---|---|
| cardsquare `common_conf` | 无（只有 `role_element` / `action_type` / `action_tag` / `action_cost`） | 否 |
| cardsquare `roles` 接口 | 无（`CardsquareRole` 只有 `basic` / `element` / `hp` / `skill_cost`） | 否 |
| Wiki 每条角色 `ext` | 有，逐卡 `阵营/…` 标签 | 只能得到「每张卡属于哪个阵营」，没有全局顺序 |
| Wiki 频道 233 `ch_ext.filter` | **有**，`label = "阵营"` 的 `children` 就是官方筛选项顺序 | **是，唯一权威来源** |

官方顺序（13 项，原样）：

```text
蒙德 → 璃月 → 稻妻 → 须弥 → 枫丹 → 纳塔 → 挪德卡莱 → 至冬
→ 愚人众 → 镀金旅团 → 魔物 → 圣骸兽 → 寰宇劫灭
```

#### 回答你的问题

- **存在你说的这种排序**：前 8 项就是国家段按推出顺序（蒙德、璃月、稻妻、须弥、枫丹、纳塔、挪德卡莱、至冬；至冬目前是官方预留、尚无角色），后面接其他阵营（愚人众、镀金旅团、魔物、圣骸兽、寰宇劫灭）。
- 官方只是在国家段末尾多了「至冬」；当前 App 的 12 项里没有「至冬」，所以看起来像 12 类。
- 当前 App 的拼音序与官方序完全不同；这不是「官方数据换了」，而是 `CAMP_FILTER_OPTIONS` 手工按拼音排了。
- 其他阵营段（愚人众→镀金旅团→魔物→圣骸兽→寰宇劫灭）是官方固定顺序；不要再用「首次登场」去推导，魔物/圣骸兽的首次登场并不在这个位置。

#### 实现建议

**推荐 A：直接按官方顺序硬编码 13 项。**

- 把 `CAMP_FILTER_OPTIONS` 改成官方顺序；新增 `TextFilterOption("至冬", R.string.deckbuilder_camp_snezhnaya)`。
- 三语新增 `deckbuilder_camp_snezhnaya`：简中「至冬」/ 繁中「至冬」/ 英文 `Snezhnaya`。
- 当前没有 `阵营/至冬` 的角色，`MultiTextFilterSection` 会因 `available` 不含它而自动隐藏；所以 UI 仍显示 12 项，等未来有至冬角色时自动出现，不需要再改列表。
- 注释改成「顺序 = 米游社 Wiki 频道 233 `ch_ext.filter` 的阵营 children 顺序（2026-12-07 核对）」；在源码闸门里断言完整顺序，防止以后又被拼音排序覆盖。
- 这是最小改动，且与现有 `TextFilterOption(value, labelRes)` 架构一致；缺点是官方新增阵营时要手动补一项。

**备选 B：运行时解析 `ch_ext.filter`。**

- `WikiChannelNode.chExt` 已经在响应里（`ApiModels.kt:360-377`），但 `buildWikiIndex` 目前完全忽略它；可以加一个 `campOptions` 到 `WikiCardIndex`，从 `ch_ext` 的 `filter` 里取 `label = "阵营"` 的 children。
- 优点：官方新增阵营自动跟上；缺点：官方 label 是中文，三语界面需要「中文 value → string resource」映射，未知阵营还要兜底显示中文；解析多一层 JSON，测试面更大。当前 13 项稳定，不建议为这个未来性增加复杂度。

**不推荐 C：继续拼音序。** 它与游戏内/官方图鉴的认知不一致，而且用户已经明确指出期望顺序；拼音序没有任何产品理由。

#### 验收

- `CAMP_FILTER_OPTIONS.map { it.value }` 必须等于官方 13 项顺序。
- 当前角色池下，筛选面板显示 12 项（至冬被 available 过滤），顺序为蒙德→璃月→稻妻→须弥→枫丹→纳塔→挪德卡莱→愚人众→镀金旅团→魔物→圣骸兽→寰宇劫灭；截图与官方顺序逐项对照。
- 造一个 `阵营/至冬` 的假 `RoleWikiMeta` 单测：`available` 含至冬时，它出现在挪德卡莱之后、愚人众之前。
- 源码闸门：`CAMP_FILTER_OPTIONS` 不得按拼音排序；必须包含「至冬」与官方首尾项。

---

## 3. 与 v4 冻结口径的差异登记

v4 文档不修改；以下条目若确认，写入 v5 规格。

| v4 位置 | v4 口径 | 本轮新口径 | 处理 |
|---|---|---|---|
| §3.11 提示矩阵 | 「角色已满 3」「行动牌满 30」→ 卡池内联短提示（必要） | 删除提示；满编静默 no-op + 保留淡化 | 删除 UI/状态/文案/闸门；v5 作废该两行 |
| §3.3 / §3.5 | 排序图标：当前不是默认时用主色 tint | 图标 tint 恒定；选中态只在菜单底色+勾选 | 删 `active` 参数；v5 改写 |
| §3.4.1 | 抽屉最大展开 = 容器高 × 0.7（后又改 0.77），内容不足按自然高度 | 推荐结构 A + 恒定铺满 Tab 以下；或 B 内容封顶 | v5 改写高度条款；删除比例公式 |
| 新增 | — | 行动牌平铺可勾选项；选中态 `surfaceContainerHighest` 背景 + 勾选（与排序菜单一致），未选中普通背景；默认不合并（= 默认平铺/默认勾选）；持久化 | v5 新增章节 |
| 新增 | — | 角色牌/行动牌 Tab 切换的组合缓存与图片预热（不引入左右滑手势） | v5 新增非功能条款 |
| 新增 | — | 阵营 chip 改为米游社 Wiki 频道 233 官方顺序（含预留「至冬」） | v5 新增 |
| 新增 | — | 加载进度条保留；抽屉条固定 4dp 槽位，显示/隐藏不改高度 | v5 新增 |
| 不变 | 筛选漏斗 tint 双态、无 badge、导入成功零提示、错误内联、分享码 68 字符说明、导出图分区标题等 | 同 v4 | 不动 |

---

## 4. 上一轮遗留项的完善方法

V64 报告第 3 节列出的 D-4 / D-10 / D-12 / D-13 / D-14 与 lint 92 warning，本轮给出可执行的收口方法。

### 4.1 D-4：ViewModel 事务边界无 JVM 测试

**现状**：`DeckHistoryTest` 已覆盖栈本身（undo/redo、上限 50、record 清 redo），但「导入/清空是否只入栈一次」「角色重算是否不入栈」「undo 角色变更后是否触发池重取」仍只能靠真机行为 + 源码闸门兜底。

**方法（推荐：抽纯逻辑，不引 Robolectric）**：

1. 新建 `domain/deck/DeckEditSession.kt`（纯 Kotlin，无 Android）：
   - 持有 `draft`、`DeckHistory`、`cycleDescending`；
   - 暴露 `import(draft)`, `clear()`, `toggleRole(id)`, `cycleAction(card)`, `undo()`, `redo()` 等意图方法；
   - 每个方法返回 `DeckEditResult(draft, historyChanged, rolesChanged, autoRemovedCount)`，由 ViewModel 负责发请求、持久化、更新 UI 状态。
2. ViewModel 只做编排：调 session → 更新 `_uiState` → `rolesChanged` 时 `reloadActionsForRoles`。
3. 新增 `DeckEditSessionTest`：
   - 导入成功 ⇒ `canUndo` 一步，undo 回到导入前；
   - 清空 ⇒ 一步；
   - 角色增删 ⇒ 入栈一步，`rolesChanged = true`；服务端 `reconcileActions` 的剔除用 `recordHistory = false`，不额外成步；
   - undo 角色变更 ⇒ 角色回到旧组合且 `rolesChanged = true`；
   - 新编辑清空 redo。

**备选**：引入 Robolectric + fake repository。当前 `DeckBuilderViewModel` 是 `AndroidViewModel`，`AppContainer` 直接构造 `CardsquareRepository`，没有接口 seam；要先抽 `DeckRepository` 接口或测试容器，成本 1–2 天，收益主要是 UI 级 VM 测试——不如 reducer 直接。

**优先级**：中高；建议在 2.5 双态改造之后做，因为双态会再动一次状态层。

### 4.2 D-10：`filterRolePool` / `filterActionPool` 单维适配器

**现状**：`DeckBuilderModel.kt:219-247` 的两个适配器已无生产调用方，只有 `DeckBuilderModelTest` 在用；V64 当时保留的理由是「删除会连带丢掉 `filterRoles` 语义覆盖」。但本轮核查发现 `DeckPoolFilterTest` 已经直接测了 `filterRoles` / `filterActionCards`（单维、null=不限、空集合），所以这个理由不成立。

**方法（推荐：删除适配器）**：

1. 删除 `filterRolePool`、`filterActionPool` 及 `toRoleRef` / `toActionCardRef` 中仅供它们使用的部分（确认无其他调用方）。
2. 把 `DeckBuilderModelTest` 里依赖这两个适配器的用例迁移到 `filterRolePoolMulti` / `filterActionPoolMulti`：
   - 单元素集合 = 单选；
   - `emptySet()` = 不限；
   - 保持「入参顺序不变」的断言。
3. 保留 `DeckPoolFilterTest` 对领域单维函数的直接覆盖；如果确认 `filterRoles` / `filterActionCards` 只被测试使用，可加 `@VisibleForTesting` 注释，或后续再决定是否合并到 Multi 实现。

**备选**：保留适配器但加 `@VisibleForTesting` + KDoc「仅测试用」，让死代码显式化；不推荐，因为多一套重复逻辑。

**优先级**：低；纯清理，不改行为。

### 4.3 D-12：pinyin4j 未走 version catalog

**现状**：`app/build.gradle.kts:136` 直接写 `com.belerweb:pinyin4j:2.5.1`；工程没有 `gradle/libs.versions.toml`。

**方法（可选基础设施项）**：

1. 新建 `gradle/libs.versions.toml`：
   ```toml
   [versions]
   pinyin4j = "2.5.1"
   [libraries]
   pinyin4j = { module = "com.belerweb:pinyin4j", version.ref = "pinyin4j" }
   ```
2. 逐步把 root/app 的插件与依赖迁进去（AGP、Kotlin、Compose BOM、material3、icons-extended 等），不要只迁 pinyin4j 一个，否则半套 catalog 更乱。
3. 跑 `gradlew help` + `testDebugUnitTest` + `assembleDebug`，确认依赖解析不变。
4. 如果不打算现在做，保留直写坐标，在 `app/build.gradle.kts` 加一行注释「待 version catalog 建立后迁移」，并在 v5 规格里登记为已知技术债。

**优先级**：低；建议和下一次构建脚本改动一起做，不为单个依赖单独开 catalog。

### 4.4 D-13：`import_not_recognized` 措辞

**现状**：中文「无法识别该分享码，请检查后重试」；v4 §3.11 示例是「无法识别该分享码」。语义同级，三语已映射。

**方法**：

- 推荐**保留现文案**，在 v5 规格里加一条「`import_not_recognized` 采用可操作的『检查后重试』措辞，与 v4 示例的差异为有意为之」，不改代码。
- 若要求逐字对齐，则改三语（简中/繁中/英），并检查是否有测试断言具体文案；改动 3 个字符串，无逻辑风险。

**优先级**：最低；纯文案口径。

### 4.5 D-14：角色槽 68dp 无直接断言

**现状**：`DRAWER_ROLE_SLOT_WIDTH_DP` 是 `DeckDrawer.kt:86` 的 `private const`；`DeckDrawerLayoutTest` 通过 body 高度算术间接锁定 68dp。

**方法**：

1. 把常量改成 `internal const val DRAWER_ROLE_SLOT_WIDTH_DP = 68f`（或 `internal val DRAWER_ROLE_SLOT_WIDTH = 68.dp`）。
2. `DeckDrawerLayoutTest` 增加 `assertEquals(68f, DRAWER_ROLE_SLOT_WIDTH_DP, 0f)`；如果高度函数在 Q11-A 中被删除，这条直接断言会成为唯一锁定点。
3. 行为零变化；只是给测试开一个 internal 口。

**优先级**：低；和 Q11 的高度测试重写一起做。

### 4.6 lint 92 warning

当前 `lint-results-debug.xml` 0 error / 92 warning；按 issue id 分布：

| issue | 数量 | 处理建议 |
|---|---|---|
| `UnusedResources` | 31 | 删除本轮 2 个死字符串后重跑；再清理确实无用的 drawable/string；不要用 baseline 一把梭 |
| `PluralsCandidate` | 18 | 区分「数量文案」与「n/m 计数」：真需要单复数的改 `plurals`；纯计数格式用 `tools:ignore` 并写理由（中文无复数，英文需要） |
| `UseKtx` | 18 | `prefs.edit().put...apply()` → `androidx.core.content.edit {}`；机械替换，逐处编译验证 |
| `VectorPath` | 7 | 图标 path 精度；用 Vector Asset 重新导出或接受并 `lint.xml` 局部忽略 |
| `IconLauncherShape` | 5 | 启动图标形状；按自适应图标规范修，或设计确认后忽略 |
| `ObsoleteSdkInt` | 5 | 删除低于 minSdk 的 `Build.VERSION` 分支 |
| `ModifierParameter` | 4 | Compose modifier 参数命名/顺序规范化 |
| `UnusedAttribute` | 2 | 按提示删除或迁移属性 |
| `GradleDependency` | 1 | 依赖版本提示；和 D-12 一起处理 |
| `ScopedStorage` | 1 | 存储路径检查；确认是否误报 |

**目标**：保持 0 error；warning 降到 20 以下；对确实不修的设计类问题（IconLauncherShape/VectorPath）在 `lint.xml` 写「为什么忽略」，不把真实问题埋进 baseline。

**优先级**：低；建议作为独立清理轮，不和 UI 语义改造混在一起。

---

## 5. 决策点（请逐条补充/选择）

> 报告已冻结。Q5 已由用户确认；其余未单独回复的项按「推荐」列执行；施工中若发现与代码现实冲突，在实施记录中登记，不回写本报告。

| 编号 | 问题 | 选项 | 推荐 |
|---|---|---|---|
| Q1 | 满编后点未选牌，除了删红字，还要不要别的反馈？ | A 保留淡化 + 静默 no-op（保留涟漪/长按详情）；B 直接 `enabled = false`（无涟漪，长按详情也会丢）；C 轻震动 | A |
| Q2 | 排序菜单选中项的底色 | A `surfaceContainerHighest` + 保留勾选；B 只加底色、去掉勾选；C `secondaryContainer` + 勾选 | A |
| Q3 | 清除筛选的图标与文案 | A `FilterAltOff`，contentDescription 保持「清除」；B `FilterAltOff`，三语文案改成「清除全部筛选条件」；C `FilterListOff` / `DeleteSweep` | A（若要更明确读屏选 B） |
| Q4 | 双态切换入口 | A ⋯ 菜单可勾选项「行动牌平铺」（本轮已定）；B 抽屉标题行第 4 个图标；C 行动牌小节标题右侧控件 | A |
| Q5 | 平铺态的默认与持久化（已确认） | A 默认**平铺**（= 默认不合并/菜单默认勾选）+ 写入 SharedPreferences；B 默认平铺、仅本次会话；C 默认**合并**（勾选项默认不勾选） | A（用户 2026-12-07 已确认） |
| Q6 | 平铺态怎么「清空同名牌」 | A 只支持逐张 −1（接受点 2–3 次）；B 长按弹小菜单「详情 / 全部移除」；C 其他 | A（最简）；若你常清同名牌选 B |
| Q7 | 平铺态的高度 | A 自然行数（牌少时抽屉短）；B 固定 5 行占位（和导出图同构，能看出还差几张） | A |
| Q8 | 平铺态的顺序 | A 按 id 升序展开（同名牌相邻，与合并/分享码一致）；B 按入组顺序 | A |
| Q9 | 加载进度条 | A **保留 + 抽屉条固定 4dp 槽位**（显示/隐藏不改高度）；B 保留 + 抽屉条覆盖层（内容区恒定加 4dp padding）；C 保留原条件插入（会推下方 4dp） | A |
| Q10 | Bottom Sheet 结构 | A TabRow 提到 Scaffold 外；B 保留结构、公式减 48dp；C 测量 Tab 实际高度 | A |
| Q11 | 展开态高度 | A 恒定铺满 Tab 以下（空牌组也铺满）；B 内容驱动、封顶到 Tab 以下（v4 口径） | A（语义最清楚；B 保留 v4 的留白） |
| Q12 | 展开态圆角 | A 展开即变平（恒定铺满时最简单）；B 仅顶边贴 Tab 时变平（内容驱动时需要）；C 保持 28dp | A |
| Q13 | 展开贴顶时的阴影 | A `sheetShadowElevation = 0dp`，靠 Tab divider 分界；B 保留默认 1dp | B（先看默认效果；若出现「一条脏线」再改 0） |
| Q14 | Tab 切换卡顿的缓存策略 | A 先做 C0 抽屉切片 + C1 图片预热 + C3 key 收窄，复测不达标再上 C2 双网格保活；B 直接上 C2 双网格保活；C 只把数据搬进 ViewModel 缓存（当前 `remember` 已缓存，预计无效） | A（分阶段，风险最低） |
| Q15 | 阵营 chip 排序 | A 硬编码官方 13 项（含「至冬」预留）；B 运行时解析 Wiki `ch_ext.filter`；C 保持当前拼音序 | A |

---

## 6. 若批准后的实施顺序与验收

### 阶段 1：小改动包（1–5 条）

1. 删除满编提示（UI/枚举/状态/三语/闸门）。
2. 排序图标 tint 恒定，删 `active`。
3. 排序菜单选中项加 `surfaceContainerHighest` 背景，保留勾选。
4. 筛选清除改 `FilterAltOff`，关闭保持 X。
5. 阵营 chip 改官方 13 项顺序，补「至冬」三语文案；当前 12 项可见，至冬由 available 自动隐藏。

验收：`testDebugUnitTest` 全绿；三语键集合仍全等；源码闸门更新；K30 截图 3 张（排序菜单选中态、筛选头部、阵营顺序）。

### 阶段 2：双态展示（5 条）

1. 新增 `DeckActionLayout`（默认 `Flat`）、`actionTiles` 纯函数、`action_card_layout` 持久化。
2. `ActionStackGrid` 支持平铺；高度参数改为 tile count。
3. ⋯ 菜单加「行动牌平铺」可勾选项（5 字），放在「导出卡组图」后、分隔线前；选中态 `surfaceContainerHighest` 背景 + 勾选，未选中普通背景。
4. 单测 + 源码闸门（默认勾选、5 字文案、无角标）。
5. 真机复测合并/平铺 + 重启保留。

验收：首次进入默认平铺且菜单勾选；合并/平铺各一张真机图；平铺无角标、6 列、点一张少一张；重启保留选择；30 张平铺仍 5 行。

### 阶段 3：Sheet 与加载条（6–7 条）

1. TabRow 外提（或按 Q10 选 B/C）。
2. 展开态高度按 Q11；圆角动画按 Q12；阴影按 Q13。
3. 加载条保留：抽屉条改固定 4dp 槽位（或覆盖层）；卡池条维持覆盖层。
4. 重写 `DeckDrawerLayoutTest` / 源码闸门。

验收：展开顶边 = Tab 底（像素级）；搜索框和列表完全被盖住；圆角为 0；收起态 peek 仍 96dp；`resolving` / `poolLoading` 切换前后，下方第一个内容节点 `bounds.top` 不变；满编 30 张抽屉内部可滚动。

### 阶段 4：Tab 切换性能（8 条）

1. C0：`DeckDrawerUiState` 切片；收起态不 compose 抽屉内容；lambda 固定。
2. C1：卡池 `AppImage` 关 crossfade；稳定 memory/disk cache key；空闲预取下一 Tab 首屏。
3. C3：拆开「仅看已选」的 `remember`；`contentType` 区分角色/行动牌。
4. 按 1.3 的方法复测；若 janky > 8% 或 p95 > 20ms，再上 C2 双网格保活。

验收：Tab 切换 janky ≤ 8%、p95 ≤ 20ms；不改横向滑动手势；两个 Tab 的滚动位置、选中态、长按详情、读屏节点无回归。

### 阶段 5：遗留项（4 节）

1. D-14 常量开 internal + 直接断言（随阶段 3 做）。
2. D-10 删除单维适配器、迁移断言。
3. D-4 抽 `DeckEditSession` + 事务测试。
4. lint 92 → 目标 <20；D-12 catalog 视情况。

验收：测试数不低于现有 1000；lint 0 error；`assembleDebug` 成功；K30 冒烟无回归。

---

## 7. 证据索引

- 现状截图：`.task/evidence/v65/v65-01-limit-hint.png`、`v65-02-expanded-077.png`、`v65-03-sort-menu.png`、`v65-04-filter-header.png`
- 帧统计：`.task/evidence/v65/v65-06-tab-switch-gfxinfo.txt`（Tab 切换 vs 同 Tab 连点）
- 官方阵营顺序：`.task/evidence/v65/v65-05-wiki-camp-order.txt`；源 URL `https://act-api-takumi-static.mihoyo.com/common/blackboard/ys_obc/v1/home/content/list?app_sn=ys_obc&channel_id=231` → `children[id=233].ch_ext.filter`
- 源码：
  - `DeckPool.kt:272-283`（TabRow）、`:308-312`/`:500-527`（排序）、`:351-366`（红字）、`:452-458`（进度条）
  - `DeckPool.kt:195-234`（筛选/搜索/分组的 `remember`）、`:397-451`（单网格换数据）、`:95-109`（阵营常量）
  - `DeckBuilderViewModel.kt:96/111/323/346/405/412-418/577`（提示）、`:511-548`（角色重算）、`:475-502`（目录加载）、`:243`（selectTab）
  - `DeckDrawer.kt:67/73/106-109/181`（高度）、`:194-195`（抽屉进度条）、`:508-546`（行动牌网格）、`:552-576`（SlotCell）、`:350-389`（⋯ 菜单）
  - `DeckBuilderRoute.kt:107`（deckbuilder_ui prefs）、`:145-161`（整页 state 传抽屉）
  - `DeckFilterSheet.kt:64-84`（筛选头部）、`:191-215`（MultiTextFilterSection 按 available 过滤）
  - `DeckBuilderModel.kt:147-152`（roleMetaOf 解析阵营）、`:158-202`（buildWikiIndex）
  - `ApiModels.kt:360-377`（WikiChannelNode.chExt / WikiCardEntry.ext）
  - `CardsquareModels.kt:26-32`（CardsquareRole 无阵营字段）、`:70-75`（common_conf 无阵营字段）
  - `AppImage.kt:47-53`（ImageRequest + crossfade 300）
  - `DeckImageExport.kt:374`（按张数展开）、`:265-271`（5 行预留）
  - `CardsquareRepository.kt:83-99`（行动牌池缓存）
- 测试：
  - `DeckDrawerLayoutTest.kt`（0.77 字面量）
  - `DeckBuilderSourceGateTest.kt:194/203`（高度/提示闸门）
  - `DeckBuilderModelTest.kt:233-251/448-469`（单维/多维筛选）
  - `DeckPoolFilterTest.kt`（领域单维筛选直接覆盖）
- 规格：`docs/superpowers/specs/2026-12-06-deck-builder-feedback-2.md`（v4，只读）
- 上一轮报告：`.task/progress/V64-fix-report.md`、`.task/progress/V63-accept.md`、`.task/evidence/v63/static-review.md`

---

## 8. 本轮未做的事

- 未改任何 `.kt` / `.xml` / 构建脚本；未改 v4 规格。
- 未安装新包、未清数据、未改动 K30 上的牌组（仅做了截图、Tab 切换、菜单/筛选面板的打开关闭；满 30 点未选牌本来就不会改牌组）。
- 未做 Compose UI 测试/Robolectric；上述方案仍以 JVM 纯函数 + 源码闸门 + 真机截图/`gfxinfo` 为主。
- 官方阵营顺序只核对了米游社 Wiki 公开接口的 `ch_ext.filter`，未改任何线上数据；「至冬」当前没有角色条目，所以本轮只能验证 12 项可见顺序，至冬的前后位置用常量单测锁定。
