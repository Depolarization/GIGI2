# 组牌器第二轮反馈评估与改造报告

- 日期：2026-12-06
- 版本：v4（并入第三轮 1–5 条：导入框去粘贴、标题行单行、筛选头部去计数、抽屉高度 +10%、角色区居中放大）
- 状态：第三轮口径已全部确认，可进入实施（本报告不改代码）
- v4 修正：作废 v3 的「两行小标题」「筛选面板头部结果数」「导入框粘贴按钮」；抽屉最大展开从 0.6 提高到 0.7，角色区单独居中放大，行动牌网格不动。排序、提示分级、拼音、undo/redo 规则不变。
- 范围：`D:\AndroidStudioProjects\GIGI` 组牌器前端、导出图、分享码面板；不改官方牌组规则
- 现有基线：P0/P1/P2 已完成，`compileDebugKotlin` / `testDebugUnitTest` / `lintDebug` / `assembleDebug` 全绿，K30 已验收

## 0. 结论摘要

这轮 15 组反馈，方向全部成立；第二轮补充又增加了 5 个设计点：行动牌默认排序、角色排序、筛选多选、筛选面板重设计、提示体系。第三轮再收 5 个执行细节：导入框去粘贴、标题行保持单行、筛选面板头部去计数、抽屉最大高度 +10%、角色区居中放大。没有需要推翻的方向，主要工作量集中在四块：角色筛选扩维 + 多选、默认/首字母排序、抽屉 undo/redo stack、抽屉视觉重排。

结合工程代码，有 4 个事实需要先校正：

1. **角色池当前不是约 200，而是 148。** 2026-12-06 实测 `roles` 接口返回 148 个角色；图鉴角色频道有 150 条，其中 147 条与卡池同名直接匹配，另 3 条是「芙宁娜·芒」「芙宁娜·荒」「焚尽的炽炎魔女」。「芙宁娜」在组牌器里是一个角色，两个形态的武器/阵营完全相同，可以安全合并；「焚尽的炽炎魔女」不在 148 个组牌角色里。最终 148/148 都能拿到筛选元数据，不需要按 200 做逐角色请求。布局仍可按 200 留余量，但筛选选项不要硬编码 200。
2. **角色筛选不是官方没有数据，而是组牌器只接了元素。** `CardsquareRole` 确实只有 `element`，但图鉴列表的每条角色 `ext.c_233.filter.text` 已经带「元素/武器/阵营/特殊模式」；现有 `loadRoleWikiIndex()` 已经请求了这份列表，只是只取了 `contentId`。把同一份响应扩成「名称 → contentId + filterTags」，即可零额外网络拿到武器/阵营。实测 6 种武器、12 个阵营。
3. **导出图顶部文案其实已经默认正确。** `DeckImageExport.kt` 的默认值就是「出战阵容」「出战牌组」，卡组名在右下角；问题只在 `DeckBuilderRoute` 把 `roleLabel` 覆盖成了三个角色名。改一处调用即可，不需要重写渲染器。
4. **导出提示的底部样式工程里已经有了。** 主壳 `GigiNavHost` 的 `showExportResult` 早就是「底部 Snackbar + 查看 → 相册」，`DeckBuilderRoute` 也一直收到 `onShowExportResult` 参数，只是 P1 改成了顶部自定义 banner，参数反而闲置。把导出结果接回 `onShowExportResult` 即可同时得到底部、动画、无关闭图标，且与「我的卡组」一致。

优先级建议：

| 优先级 | 项目 | 理由 |
|---|---|---|
| 高（先做） | F3 点击循环、F4 菜单标题、F5 取消自动跳 Tab、F7 满 30 常驻行、F10 导出提示、F12 分享图标题、F13 移除提示清理 | 都是小改动，直接解决高频操作与视觉噪音 |
| 中高 | F1 搜索框统一、F6 搜索行合并、F8 筛选面板重设计、F14 抽屉标题/视觉、S1 排序、S2 多选 | UI 结构/排序逻辑/抽屉重排，影响面较大，但方向已明确 |
| 中 | F2 角色筛选扩维、F15 undo/redo | 数据链路清楚，但要处理图鉴双形态、空选项、多语言和异步重算 |
| 低 | F11 分享码说明 | 纯文案 |

## 1. 反馈整理

| 编号 | 反馈 | 现在的实际行为 | 期望 |
|---|---|---|---|
| F1 | 搜索框应与卡牌图鉴一致 | 组牌器用 `OutlinedTextField`（约 56dp、24dp 圆角、描边）；图鉴用 `BasicTextField`（48dp、胶囊、`surfaceContainerHigh`、20dp 图标） | 视觉、圆角、底色、图标尺寸、清空按钮一致 |
| F2 | 角色筛选指标过少，且应支持多选 | 角色筛选只有「元素」；所有维度都是单选 | 增加「武器」「阵营」；每个维度「不限」单选，其余 chip 可多选（见 S2） |
| F3 | 手牌点击应循环 0→1→2→1→0 | 池内点击只 +1；到 `max` 弹「这张牌最多带两张」；只能去抽屉 −1 | 池内点击可加、可减、可清零；满 30 时也能先减 |
| F4 | 菜单不要「还差 N 名角色/行动牌」标题 | `DropdownMenu` 顶部有缺口文案 + 分割线 | 菜单无标题，第一项就是「导入分享码」 |
| F5 | 选满 3 角色不要自动跳行动牌 | `toggleRoleCard` 在 `roleIds.size == 3` 时把 `poolTab` 设为 `Actions` | 留在角色池，用户自己切 Tab |
| F6 | 筛选/排序并入搜索行，两个 Tab 都要排序 | 搜索框一行 + 筛选/排序一行；角色没有排序 | 一行放下搜索 + 筛选 +（角色/行动牌）排序；菜单「默认 / 首字母」（见 S1） |
| F7 | 满 30 不要常驻「行动牌已满 30 张」 | 网格底部有常驻 `Text` | 删除常驻行；计数放在标题行紧贴「当前牌组」；点击满 30 时仍给内联短提示 |
| F8 | 角色筛选的「查看 N 张结果」按钮不必要，面板头部也不要结果数 | 筛选实时生效，底部按钮只是 `onDismiss`；头部原本无计数 | 删除底部按钮；筛选面板头部不再显示结果数/已筛选，状态由筛选图标 tint 表达；面板按 S4 重设计 |
| F9 | 角色/行动牌「仅看已选」不应共享 | 一个 `onlySelected` 布尔同时作用于两池 | 两个独立开关，切换 Tab 后各自保留 |
| F10 | 导出提示应在底部、有动画、无关闭图标；其他提示按内容定形态 | 自定义 `ExportBannerBar` 在顶部，无动画，右侧 X | 只有导出回主壳底部 Snackbar；其余提示按 S3 矩阵分级 |
| F11 | 分享码说明不要写字符数 | 「68 字符 · 复制后可在官方牌组工具导入」 | 去掉「68 字符」，只留用途说明 |
| F12 | 分享图顶部应固定「出战阵容」「出战牌组」，右下角放卡组名 | 渲染器默认正确，但组牌器把 `roleLabel` 覆盖成三个角色名 | 顶部固定文案；右下角继续用三角色名作卡组名 |
| F13 | 移除手牌后的「已移除 + 撤销」提示没必要 | `lastRemoval` + `UndoBar` + `showUndo`；角色/单张/整叠各一条 | 删除逐次移除提示；用常驻 undo/redo 取代 |
| F14 | 标题行计数不要下移；保持左右并紧贴「当前牌组」，undo/redo 放菜单左侧 | 标题行 48dp，右侧两个 `CountChip`，整行 `clickable` 有波纹 | 单行标题；`当前牌组` 后紧接角色/行动牌计数；右侧 `undo → redo → ⋯`；标题始终是常量 |
| F15 | 菜单左侧加 undo/redo，用 stack 记录操作 | 只有 `lastRemoval`，且只记录移除；没有 redo | 完整草稿历史栈；按钮按可 undo/redo 着色/置灰，disabled 无波纹（见 S5） |

### 1.1 第二轮已确认口径

1. 「事件牌张数」按 **行动牌总数** 算，计数写在标题行「当前牌组」右侧，文本为「角色 3/3」「行动牌 n/30」。
2. 角色池以 **148** 为准，不按 200 做数据；布局只留 200 的余量。
3. 提示分级：只有 **导出卡组图** 明确使用主壳底部 Snackbar；其他提示按内容决定，见 S3。
4. undo/redo 覆盖全部草稿变更（加/减/清叠/角色/导入/清空）；只存内存，不跨进程。
5. 特殊模式不是组牌器范围，角色筛选只做普通模式的元素/武器/阵营。
6. 「查看 N 张结果」删除；筛选面板头部也不显示结果数/已筛选，按 S4 重设计，不保留底部按钮。
7. 撤回「标题栏去波纹」：保留点击展开抽屉和默认波纹；undo/redo/menu 保留按钮波纹；不可用时置灰并自然无波纹。
8. 排序菜单统一为「默认 / 首字母」；角色和行动牌都要排序；筛选除「不限」外全部支持多选，见 S1/S2。
9. `默认` 已确认：角色元素分区；行动牌「天赋 → 装备 → 支援 → 事件」，区内旧→新；天赋牌不分区、置顶，内部也按推出时间旧→新。

新增 5 个补充设计点：

| 编号 | 补充点 |
|---|---|
| S1 | 行动牌/角色默认排序与「首字母」拼音排序 |
| S2 | 筛选多选语义（「不限」单选，其余可多选） |
| S3 | 全量提示清单：哪些必要、用什么形态 |
| S4 | 筛选面板重设计（替代「查看 N 张结果」所在区域） |
| S5 | undo/redo 的可用性、颜色与 disabled 波纹 |

### 1.2 第三轮已确认口径（v4）

1. 导入对话框**移除输入框右侧的粘贴按钮**，不再主动读剪贴板；粘贴交给系统键盘/长按输入。本地预校验只保留「不是 68 字符」。
2. 标题行保持**单行**：`当前牌组` 常量 + 角色/行动牌计数紧贴其右，计数仍横向并排；右侧依次 `undo → redo → ⋯`。不再做「当前牌组」下方的小标题。
3. **筛选面板头部不显示「当前 N 张 · 已筛选」**；是否处于筛选状态只看搜索框右侧筛选图标的 tint 双态。
4. 抽屉最大展开高度从容器高的 **0.6 提高到 0.7**（约 +10 个百分点），peek 高度 96dp 不变；内容不足时仍按自然高度。
5. 抽屉里「角色牌」「行动牌」两个分区标题**居中**；三张角色卡作为一组**居中对齐**，角色卡宽度从 56dp 增到 68dp（约 +20%，高度同比）；下方行动牌 6 列网格的尺寸和左右对齐**不变**。

## 2. 工程现状核对

### 2.1 角色数据与筛选

- `CardsquareModels.kt` 的 `CardsquareRole` 只有 `element`、`hp`、`skillCost`，没有武器/阵营。
- `DeckBuilderModel.kt` 的 `DeckCard.toRoleRef()` 只映射 `id + element`；`filterRolePool(pool, elementId)` 也只接受元素。
- `DeckFilterSheet.kt` 角色分支只渲染 `ELEMENT_FILTER_OPTIONS`。
- `DeckBuilderViewModel.loadRoleWikiIndex()` 已经调用 `fetchCardWikiListCached()`，但 `buildWikiNameIndex()` 只把标题映射到 `contentId`，丢掉了 `ext` 里的筛选标签。
- 图鉴列表的 `WikiCardEntry.ext` 形如：

```text
元素/水元素 / 武器/单手剑 / 阵营/枫丹 / 特殊模式/自行巧局
```

- 实测：150 条图鉴角色；147 条与 148 个组牌角色同名；`芙宁娜·芒`、`芙宁娜·荒` 合并后覆盖 `芙宁娜`；`焚尽的炽炎魔女` 不在组牌角色中。武器 6 类、阵营 12 类。

### 2.2 搜索框

- 图鉴 `KeywordField`：`height(48.dp)`、`CircleShape`、`surfaceContainerHigh`、20dp 搜索/清空图标、`bodyLarge`、`ImeAction.Search`。
- 组牌器 `DeckPool`：`OutlinedTextField`、`RoundedCornerShape(24.dp)`、描边、默认 56dp 高、24dp 默认图标。
- 两者不是同一套视觉，F1 属实。

### 2.3 点击与抽屉

- `DeckBuilderViewModel.toggleRoleCard()` 第 286 行有 `if (after.roleIds.size == DECK_ROLE_LIMIT) _uiState.update { it.copy(poolTab = PoolTab.Actions) }`，F5 属实。
- `addActionCard()` 先判断单牌上限，再判断 30 张；到上限只发 `CardLimitReached`，从不减，F3 属实。
- `DeckDrawer` 标题行 `Row.clickable(onClick = onExpand)`，整行有波纹；右侧两个 `CountChip`；菜单顶部有缺口文案，F4/F14 属实。
- 抽屉内容高度上限 `DRAWER_EXPANDED_HEIGHT_FRACTION = 0.6f`，peek 96dp；角色槽宽 `56dp`，角色/行动牌小节标题左对齐，角色行从左边开始排；行动牌固定 6 列，尺寸与左右 padding 不变。第三轮要求的高度、居中和角色卡放大都还没有。
- `DeckImportDialog` 输入框右侧有 `ContentPaste` 图标按钮，点击读剪贴板；非法内容用 `LocalToast` 提示。第三轮要求移除整个按钮和这条剪贴板路径。
- `lastRemoval` 只记录最近一次移除；`undoLastRemoval()` 只补回移除，不覆盖加牌、导入、清空，F15 属实。

### 2.4 筛选与反馈

- `DeckFilterSheet` 的「查看 N 张结果」按钮 `onClick = onDismiss`，没有提交动作；筛选本身就是实时写 state，F8 属实。
- `state.onlySelected` 是单个布尔，两个池共用；`DeckFilterSheet` 的角色/行动分支都读写它，F9 属实。
- 满 30 的 `Text` 在 `DeckPool` 网格底部，F7 属实。
- 导出：`DeckBuilderRoute` 自己维护 `exportBanner`，`ExportBannerBar` 在 `content` 顶部；`onShowExportResult` 参数没有被使用。主壳 `GigiNavHost.showExportResult` 已经是底部 `ToastController.showWithAction` + `ToastHost`，F10 属实且已有现成方案。
- 分享码说明在 `strings.xml`：`68 字符 · 复制后可在官方牌组工具导入`，F11 属实。

### 2.5 导出图

- `DeckImageExport.buildDeckImageSpec` 默认 `roleLabel = "出战阵容"`、`actionLabel = "出战牌组"`，`title` 在右下角。
- `DeckBuilderRoute` 传入 `roleLabel = deckTitle.takeIf { it != entryLabel }`，覆盖了默认值；F12 属实，但只需改调用点。
- `DeckExport.kt` 的 `roleLabel` 参数和注释也固化了「组牌器传三名角色名」的口径，需要一起收口。

## 3. 逐条评估

| 编号 | 判断 | 可行性 | 改动面 | 关键说明 |
|---|---|---|---|---|
| F1 | 合理 | 高 | 小 | 抽 `CompactSearchField` 共用；不要复制第三份样式 |
| F2 | 合理，需补数据链路 | 高 | 中 | 用图鉴 `ext` 的 filter tags；每个维度 Set 多选；不要逐角色请求 `CardBasicInfo` |
| F3 | 合理 | 高 | 小 | 纯函数 `cycleAction`；满 30 的边界要写进测试 |
| F4 | 合理 | 高 | 小 | 删菜单 header/分割线；缺口信息由标题行计数承担 |
| F5 | 合理 | 高 | 小 | 删一行自动切 Tab；注意可发现性，不加自动跳转 |
| F6 | 合理 | 高 | 中 | 搜索 + 筛选 + 排序（角色/行动牌都有）；省约 48–56dp |
| F7 | 合理 | 高 | 小 | 删常驻行；保留满 30 点击的内联短提示 |
| F8 | 合理 | 高 | 中 | 删底部按钮；头部只保留标题 + 清除 + 关闭，不显示结果数/已筛选；面板按 S4 重设计 |
| F9 | 合理 | 高 | 小 | 两个布尔；筛选图标按当前 Tab 的双态着色，不显示数量 |
| F10 | 合理 | 高 | 小 | 回接 `onShowExportResult`，不要新写动画；其他提示按 S3 |
| F11 | 合理 | 高 | 小 | 三语文案同步；加「不含 68」测试 |
| F12 | 合理 | 高 | 小 | 删 `roleLabel` 覆盖；渲染器默认值已正确 |
| F13 | 合理 | 高 | 小中 | 与 F15 一起做；不要保留两套撤销语义 |
| F14 | 合理 | 高 | 中 | 单行标题 + 紧贴计数 + 右侧 undo/redo/menu；角色区居中放大；保留整行点击波纹 |
| F15 | 合理 | 中 | 中大 | 快照栈足够；异步角色重算要定义事务边界；disabled 无波纹 |

### 3.1 F1 搜索框统一

合理。建议抽一个 `ui/components/CompactSearchField.kt`：

```kotlin
CompactSearchField(
    value = query,
    placeholder = stringResource(R.string.deckbuilder_search_hint),
    onValueChange = ...,
    onClear = ...,
    trailing = { /* 组牌器：结果数 */ },
)
```

参数只保留 value / placeholder / onValueChange / onClear / trailing / modifier。图鉴和组牌器都调用它；图鉴保持 48dp、胶囊、`surfaceContainerHigh`、20dp 图标，组牌器自然一致。组牌器的结果数放在 `trailing`，不要另起一行。

风险：图鉴页有源码闸门和既有视觉验收，抽组件后要回归图鉴搜索、清空、IME Search。若不想动图鉴，可先只让组牌器复制同一组常量，但这是重复代码，不推荐长期保留。

### 3.2 F2 角色筛选扩维

合理，而且是本轮最值得做的数据改造。

现状不是「官方没有数据」，而是组牌器只接了元素。推荐链路：

1. `loadRoleWikiIndex()` 改为构建 `RoleWikiMeta(name, contentId, tags)`。
2. `tags` 取 `ext.c_233.filter.text`，按 `/` 拆成 `武器/弓`、`阵营/蒙德` 这样的字符串集合。
3. 名称归一沿用 `stripTitleSuffix`；对 `芙宁娜` 增加别名兜底：当精确名不存在时，找 `name + "·"` 开头且武器/阵营一致的图鉴条目，合并 tags。
4. `DeckPool` 过滤角色时同时看 `element`、`weaponTag`、`campTag`：每个维度内部 OR，不同维度 AND；「不限」= 该维度空集。
5. 筛选选项从当前 `rolePool` 的 tags 动态生成，只显示有角色的选项，避免出现「其他武器」这种恒空 chip（`焚尽的炽炎魔女` 不在 148 个组牌角色里）。
6. 图鉴加载失败时，武器/阵营 section 隐藏，保留元素筛选；不要阻塞组牌。

选项数量：6 种武器、12 个阵营；加「不限」后 7 + 13 个 chip。角色筛选面板会变成「元素 / 武器 / 阵营 / 仅看已选」，仍可滚动。多选后同一维度可同时选「弓 + 法器」，结果取并集；再叠加「蒙德」时取交集。

三语问题：图鉴返回的是中文标签。首版可以直接显示图鉴标签（与卡名一致），但要接受英文/繁中界面出现中文筛选词；更稳的做法是加一份 `标签 → string resource` 映射，未知标签回落原文。6 + 12 个资源不算多，建议做映射。若不做映射，报告里要明确这是可接受的本地化缺口。

不建议逐角色请求 `CardBasicInfo.attr`：148 次请求不可接受，且图鉴列表已经免费提供同一信息。

### 3.3 F3 手牌点击循环

合理。建议在 `DeckRules` 增加纯函数，而不是在 Composable 里写分支：

```kotlin
fun cycleAction(draft: DeckDraft, actionId: Int, maxCount: Int): DeckDraft
```

语义：

| 当前张数 | 牌组未满 30 | 牌组已满 30 |
|---|---|---|
| 0 | +1 | 不变，提示「行动牌已满 30 张」 |
| 1（max=2） | +1 | −1 |
| 2（max=2） | −1 | −1 |
| 1（max=1） | −1 | −1 |

这样 0→1→2→1→0 成立；满 30 时用户仍能先把某张牌减到 0，再换牌。`CardLimitReached` 不再由池点击触发，可以删除该提示；`ActionLimitReached` 只在「0 张 + 已满 30」时保留一次内联短提示，不走底部 Snackbar。

抽屉里的点击语义保持 −1，角标清叠保持清空整叠；池里的循环是额外入口，不冲突。`n/max` 角标继续显示当前张数。

### 3.4 F4/F14 抽屉标题、菜单与视觉

F4 合理：删掉 `DropdownMenu` 顶部的缺口文案和分割线，菜单第一项就是导入；产出按钮的 disabled 状态保留，缺口信息由标题行的角色/行动牌计数承担。

F14 改为**单行标题**，不再把计数放到「当前牌组」下方：

```text
┌──────────────────────────────────────────────────────┐
│ 当前牌组  角色 3/3  行动牌 12/30        ↶   ↷   ⋯  │
└──────────────────────────────────────────────────────┘
```

- 左起依次是 `当前牌组`（`titleSmall`，常量）→ 角色计数 → 行动牌计数，三者紧贴，计数仍保持左右并排；不再把计数推到最右侧，也不新建第二行小标题。
- 计数胶囊保留，但换紧凑版：`labelSmall`、水平 padding 4–6dp、按钮间距 4dp；`done` 态仍可用容器色强调。
- 右侧固定 `undo → redo → ⋯`，三个 `IconButton` 48dp；可用时正常图标色 + 按钮波纹，不可用时 `enabled = false` + disabled alpha，点击无波纹。
- 360dp 宽度预算：标题约 56dp + 两个计数约 125dp + 间距约 8dp + 三个按钮 144dp + 左右约 20dp ≈ 353dp，单行可放下；320dp 或大字体时计数降级为 `3/3` / `30/30`，全称放进 `contentDescription`，标题不省略、不换行。
- **`当前牌组` 始终是常量**，不随筛选、搜索、排序、Tab 切换或计数变化；只有两个计数数值更新。计数取 `draft.roleIds.size` 与 `draft.actionIds.size`，是牌组总数，不是当前筛选结果数。
- **保留整行 `clickable(onClick = onExpand)` 和默认波纹**；按钮区自己消费点击，不触发整行展开。
- 不再用 `indication = null`；不要为了「只有菜单按钮有波纹」把 undo/redo 的交互反馈也去掉。

#### 3.4.1 抽屉高度与内容排布

- `DRAWER_EXPANDED_HEIGHT_FRACTION` 从 `0.6f` 改为 `0.7f`：最大展开总高度从屏幕可用高度（`BottomSheetScaffold` 容器高）的约 60% 提到 70%，即增加约 10 个百分点；`DRAWER_PEEK_HEIGHT = 96.dp` 不变，内容不足时仍按 `drawerBodyHeightDp` 的自然高度，不强行撑满。
- 「角色牌」「行动牌」两个 `DeckSectionTitle` 改为 `fillMaxWidth()` + `TextAlign.Center`，左右 padding 保留 16dp。
- `RoleSlots` 的 `Row` 改为整行居中：`Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)`；三张角色卡（含空槽）作为一组居中，不再从左边开始排。
- 角色槽宽从 `56dp` 改为 `68dp`（约 +21%，按「约 20%」取整），高度继续按 275:160 卡面比例算；三张卡总宽约 220dp，在 360dp 宽度下左右各余约 54dp。空槽与实卡同宽同高。单个角色槽含牌名的高度从约 112dp 增到约 133dp（+20dp 左右），正好由 0.7 的高度增量吸收。
- 下方 `ActionStackGrid` 保持 6 列、`weight(1f)`、6dp 间距、左右 16dp padding，卡面尺寸与行对齐不变；只改上方角色区和两个分区标题，不把行动牌网格一起放大。
- `drawerBodyHeightDp` 的角色槽高度会随 68dp 自动增加；最大高度由 0.7 封顶，内容多时仍滚动。`DeckDrawerLayoutTest` 的 56dp/0.6 断言要同步改。
- 视觉目标与导出图一致：导出图本来就是分区标题居中、三张角色卡居中、行动牌 6 列；抽屉这次只把角色区补齐，行动牌区维持现状。

### 3.5 F15 undo/redo stack

合理，但这是本轮唯一需要认真设计状态机的地方。

推荐用「草稿快照栈」，不要做命令 diff：

```kotlin
class DeckHistory(private val limit: Int = 50) {
    private val undo = ArrayDeque<DeckDraft>()
    private val redo = ArrayDeque<DeckDraft>()
    fun record(before: DeckDraft)
    fun undo(current: DeckDraft): DeckDraft?
    fun redo(current: DeckDraft): DeckDraft?
    fun canUndo(): Boolean
    fun canRedo(): Boolean
}
```

`DeckDraft` 只有 3 个角色 id + 最多 30 个行动牌 id，50 份快照不到几 KB，快照比命令模式简单且不会漏字段。

事务规则：

- 加牌、减 1、清叠、加/移角色、导入、清空：记录 before，清空 redo。
- 角色变化后的 `reloadActionsForRoles` 自动剔除：`record = false`，因为它是同一次用户操作的后续；否则一次点角色会产生两步 undo。
- undo/redo 本身：不记录，直接应用快照；把当前状态推入另一侧栈。
- 导入/清空在 `busy` 时禁用 undo/redo；角色池 `resolving` 时也禁用，避免异步剔除和快照交错。
- 新操作清空 redo；筛选、搜索、排序、切 Tab 不算草稿操作，不清 redo。
- 历史只存在 ViewModel 内存，不落盘；进程被杀后草稿还在，但 undo/redo 清空。若要求跨进程保留，需要把历史写进 DraftStore，成本和风险都更高，默认不做。

UI：菜单左侧放 undo、redo 两个 `IconButton`，顺序 `undo → redo → ⋯`；`enabled = canUndo && !busy && !resolving`（redo 同理）。可用时用正常 `onSurface`/主色和按钮波纹；不可用时 `enabled = false`，图标用 `onSurface.copy(alpha = 0.38f)` 一类的 disabled 色，Material 默认不再响应点击，也不会出现波纹。导出中 spinner 可以放在 undo 左边或菜单内，不遮挡按钮。

与 F13 的关系：删除 `lastRemoval`、`Removal`、`undoLastRemoval()`、`UndoBar` 和三条移除 toast；只保留历史栈。这样不会出现「Snackbar 撤销」和「按钮 undo」两套语义。

### 3.6 F6 搜索行合并

合理。当前搜索框 56dp + 上下 4dp，筛选/排序行 40dp + 上下 4dp，合计约 112dp；合并后一行 48dp + 上下 4dp，约 56dp，能还给卡池约 48–56dp。

推荐布局：

```text
[ 搜索牌名…            结果数  × ] [筛选] [排序]
```

- 搜索框 `weight(1f)`，48dp 高；结果数只在有搜索/筛选时显示，放在清空按钮左侧。
- 筛选：`IconButton`，不挂 `BadgedBox`、不显示数字；只用图标 tint 做双态（无筛选 `onSurfaceVariant`，有筛选主色），点击打开 `DeckFilterSheet`；内容描述「筛选」。
- 排序：角色牌和行动牌都有；`IconButton` + `DropdownMenu`，当前排序用主色 tint 表示，菜单里用勾选表示「默认 / 首字母」。
- 360dp 宽：左右各 12dp 后 336dp；两个 48dp 按钮 + 8dp 间距，搜索约 224dp，足够放下「搜索牌名」和清空。
- 如果希望当前排序一眼可见，可把排序换成 76dp 的 `TextButton("默认 ▾")`，搜索仍有约 196dp；两种都可行，默认用图标省空间。

注意：F1 的统一搜索框是 48dp，不要再套 `OutlinedTextField` 的 56dp 最小高度；否则合并后仍然偏高。

### 3.7 F10/S3 导出与提示体系

F10 的导出部分合理，且不需要新造轮子。直接：

1. 删除 `DeckBuilderRoute` 的 `exportBanner` 状态、`ExportBannerBar`、顶部对齐布局和 5 秒自动关闭。
2. `exporter` 的 `onResult` 改回调 `onShowExportResult(message, uris)`。
3. 主壳现有 `GigiNavHost.showExportResult` 已经用 `ToastController.showWithAction`，由 `ToastHost` 在底部渲染 Snackbar；有 Material 动画、无关闭 X、`Short` 时长、`查看` action 打开相册。
4. 删除 `ExportBannerBar` 和相关 import；`onShowExportResult` 从「闲置参数」恢复为唯一出口。

导出是全页唯一明确允许覆盖底部区域的提示：此时卡组已经成形，用户确认过抽屉里的内容才点导出，短暂盖住底部不影响操作。其他提示全部走内联/对话框/按钮状态，不回主壳底部，按 S3 的内容分级决定。

### 3.8 F12 分享图

合理，而且改动很小：

- `buildDeckImageSpec` 的默认 `roleLabel = "出战阵容"`、`actionLabel = "出战牌组"` 保持不动。
- `DeckBuilderRoute` 不再传 `roleLabel = deckTitle...`；`deckTitle` 继续传给 `title`，用于右下角卡组名。
- `DeckExport.kt` 删除/停用 `roleLabel` 覆盖参数的注释口径，避免下一个人又传角色名。
- 加测试：`buildDeckImageSpec` 不传 `roleLabel` 时，布局的角色分区标题是「出战阵容」，行动分区是「出战牌组」；标题仍是三角色名。

这样顶部固定文案、右下角卡组名的版式与游戏内参考图一致。

### 3.9 S1 排序体系（行动牌默认排序 + 角色排序 + 首字母）

这是第二轮新增的核心设计点。

#### 3.9.1 数据源实测

- 行动牌接口（`POST /event/cardsquare/actions`，角色组合凯亚/迪奥娜/甘雨）返回 **313** 张。字段只有 `basic.item_id/name/icon/wiki_url/max_cnt`、`card_tag`、`card_type`、`skill_value` 等，**没有发布时间/上架时间字段**。
- 返回顺序不是随机：313 张按 `card_type` + `card_tag[0]` 分成 18 段；例如装备牌下先是标签 6 的 3 张，然后武器 49、圣遗物 60、其他 10；支援牌下是场地/伙伴/道具/元素幻变；事件牌下是场地/元素共鸣/事件等。它已经是「按类型/标签聚簇」的官方顺序。
- 行动牌图鉴频道 `channel_id=234` 有 584 条，313 张行动牌名称 **313/313 全部能匹配**；列表按新到旧排列，`content_id` 随新条目递减，可作为「发布时间」的近似 rank。图鉴字段没有可靠 `article_time`（实测为 `"0"`），所以只能把列表顺序/contentId 当代理，不能当官方时间戳。
- 角色接口返回 **148** 个，按元素聚簇（冰/水/火/雷/风/岩/草，含第二段魔物角色），同样没有发布时间字段。图鉴 `channel_id=233` 有 150 条，按新到旧排列；147 条精确匹配 + 芙宁娜双形态合并 = 148/148 覆盖。
- 因此有三条技术路线：

| 路线 | 做法 | 数据成本 | 优点 | 风险 |
|---|---|---|---|---|
| A. 保留接口顺序 | `Default` 直接保持 roles/actions 返回顺序 | 0 | 与官方接口同源；已按元素/类型聚簇；无维护 | 不能严格保证「推出时间」，接口顺序不是纯时间 |
| B. 图鉴 rank 排序 | 角色按元素分区、行动牌按确认的 card_type 分区，组内按图鉴 contentId/list rank **旧→新** 排 | 0 额外网络（图鉴树已在拉） | 最接近「分区 + 推出时间」；313/313、148/148 覆盖 | 图鉴顺序是编辑顺序，非官方时间戳；已确认旧→新和分区层级 |
| C. 手工发布时间表 | 维护 600+ 张牌的日期 | 高 | 可精确 | 版本更新即过期，不建议 |

已确认按「类型分区 + 推出时间」做，**直接采用 B**：用图鉴列表顺序反转为「旧→新」的 release rank；图鉴数据异常时降级 A（接口顺序，至少不混杂）。B 的 313/313、148/148 覆盖已经验证，风险是图鉴顺序是编辑顺序，不是官方时间戳。不要把 C 作为产品方案。

#### 3.9.2 默认排序的分区（已确认）

- 角色 `默认`：元素分区（沿用接口的元素顺序），区内按图鉴 release rank **旧→新**；`首字母` 时不分区，直接 A-Z。
- 行动牌 `默认`：**角色天赋牌最前**（不受 type 分区限制）→ **装备牌** → **支援牌** → **事件牌**；每个区域内按 release rank **旧→新**。
- 天赋牌识别：`card_type == 2 && card_tag.contains(6)`；当前凯亚/迪奥娜/甘雨组合的 3 张「唯此一心」「猫爪冰摇」「冷血之剑」正好对应 3 个角色天赋。它们从装备区抽出，放在最前，不重复出现。
- 天赋牌内部顺序：已确认也按 **推出时间旧→新**，不再按角色槽；同时间再按 `item_id` 兜底。
- 区内时间方向已确认 **旧→新**；图鉴列表本身是新→旧，取 rank 时需要反转，不要直接照抄列表顺序。实现上优先用图鉴列表序号反转作为 rank，`contentId` 只做 tie-break，避免不同频道编号规则差异。图鉴未匹配到的牌放在该区末尾，按 `item_id`/名称兜底，不能丢牌。
- 当前 `DeckSort` 的 `Cost/Name/Type` 三种会被替换成 `Default/Initial` 两种；`Type` 的旧行为和 `Cost` 的旧行为不再作为菜单项保留。
- 数据加载要注意：现有 `loadRoleWikiIndex()` 是角色池路径触发的，行动牌默认排序如果走 B，不能等角色池才拉图鉴。把图鉴索引（233/234）提到组牌器初始化或共用缓存，行动牌池加载时直接复用；图鉴失败则整体降级 A，不阻塞牌池。
- 「默认就是现有的排序」已确认不是当前 app 的「花费」；按「类型分区 + 推出时间」实现。

#### 3.9.3 首字母排序实现

工程当前没有拼音库（`DeckBuilderModel.kt` 明确写「不引 ICU 拼音库」）。数据源也查过：`cardsquare/roles`、`cardsquare/actions`、`common_conf` 的字段只有 `name`/`item_id`/`icon` 等；图鉴 233/234 条目只有 `title`/`ext`/`summary`/`alias_name`，其中 `alias_name` 全为空，`ext` 是元素/武器/阵营/花费标签，**没有 pinyin/romaji/name_en/拼音首字母字段**。因此没有稳定拼音数据可复用，确定使用 **pinyin4j 2.5.1**（Maven Central，jar 约 324KB，minSdk 24 可用）；如果在意体积，可换 TinyPinyin，但要注意其正式坐标在 JCenter/JitPack 的可用性，pinyin4j 更稳。

算法：

1. 从牌名左侧开始，跳过引号、括号、空白、数字等非汉字字符，找到第一个汉字。例：「女士」→ 女；「邪龙」的苏醒 → 邪。
2. 用 `PinyinHelper.toHanyuPinyinStringArray(char)` 取第一个读音，取首字母并大写。女士 → N；邪 → X；甘雨 → G；凯亚 → K。
3. 没有汉字时，回落到第一个拉丁字母（大写）；没有字母则归到 `#`，排在 A-Z 之后。
4. 同一首字母内，按完整拼音（去声调）再按原名排序，避免大量同名次导致顺序抖动。
5. 结果按牌名缓存（`Map<Int, String>` 或 `Map<String, String>`），148 + 313 个名字一次计算，开销可忽略。
6. 已知多音字不保证正确（如「重云」可能被读成 Z 而不是 C）。首版接受；需要时加一个极小的 `name → initial` override 表，不要为这件事引入大型 NLP 库。

测试至少覆盖：女士→N、邪龙→X、甘雨→G、凯亚→K、迪奥娜→D、芙宁娜→F、纯英文名、数字开头、引号开头。

#### 3.9.4 UI

- 行动牌和角色牌的搜索框右侧都放两个按钮：`筛选`、`排序`；角色牌也有排序。
- 排序按钮点开 `DropdownMenu`，只有「默认」「首字母」两项；当前项打勾/主色。
- 默认排序如果要在视觉上「划区域」，在 `LazyVerticalGrid` 里用 `item(span = { GridItemSpan(maxLineSpan) })` 插全宽分区标题：**天赋 → 装备 → 支援 → 事件**；搜索/筛选后空区隐藏，首字母模式可只排序不加标题，避免 26 个标题把列表拉长。
- 搜索框宽度 360dp 下约 224dp；两个 48dp 按钮 + 8dp 间距，仍能放下「搜索牌名」和清空。
- 结果数保留在搜索框 trailing，不要另起一行。

### 3.10 S2 筛选多选

合理，且会影响所有筛选维度。新语义：

- 每个维度有一个「不限」chip；选中它 = 该维度清空（`Set` 为空）。
- 其他 chip 可多选：同一维度内 OR，不同维度之间 AND。
- 点「不限」时清空该维度其他选择；点任一具体 chip 时自动取消「不限」。
- 再次点已选 chip 取消它；取消到空集时「不限」自动选中。
- 适用于：元素、武器、阵营、类型、标签、花费。`仅看已选` 仍是独立布尔，不参与多选。
- 例：花费选 0 和 1 → 花费为 0 或 1；再选类型「事件牌」→ 花费(0|1) AND 类型=事件。

状态建议：

```kotlin
val elementFilters: Set<Int> = emptySet()
val weaponFilters: Set<String> = emptySet()
val campFilters: Set<String> = emptySet()
val typeFilters: Set<Int> = emptySet()
val tagFilters: Set<Int> = emptySet()
val costFilters: Set<Int> = emptySet()
```

`emptySet()` 即「不限」。**不显示数字 badge**；筛选图标只做双态：无筛选时用 `onSurfaceVariant`，任一维度或 `onlySelected` 生效时用主色 tint（等价于合适的 `colorFilter`）。这样搜索行更干净，也避免多选后 badge 数字含义不清。筛选面板头部不再显示结果数或「已筛选」，是否处于筛选态只看这个图标。

多选后可能出现空结果（跨维度 AND 矛盾），沿用现有空态文案即可；不要自动纠正用户选择。

### 3.11 S3 提示清单与形态

当前组牌器的提示分四类：全局 Toast/Snackbar、抽屉内联行、导出 banner、按钮状态。逐个判断：

| 事件 | 是否必要 | 建议形态 | 理由 |
|---|---|---|---|
| 导出卡组图成功 | 必要 | 主壳底部 Snackbar +「查看」 | 卡组已确认成形，允许覆盖底部；与「我的卡组」一致 |
| 导入成功 + 剔除名单 | 不需要 | 无提示；只展开抽屉并更新内容 | 已确认成功不提示；剔除名单也不弹，避免高影响操作后再叠一条 Toast |
| 导入失败/无法识别 | 必要 | 导入对话框内联错误（保留输入） | 用户正在输入，错误应贴近输入框；具体原因见下方 |
| 接口失败 | 必要 | 卡池顶部内联错误 + 重试 | 需要知道失败原因；现有内联行可复用，不覆盖底部 |
| 角色已满 3 | 必要 | 卡池角色网格顶部内联短提示 | 没有可见变化，必须解释为什么点不进去；不占底部 |
| 行动牌满 30（0 张时点） | 必要 | 卡池行动牌网格顶部的内联短提示 + 淡化 | 同上；只在真的不能加时提示，不覆盖底部 |
| 角色变更自动剔除 N 张 | 必要 | 抽屉内一行一次性说明 | 牌突然消失需要解释；有 undo 可回滚 |
| 清空成功 | 不需要 | 无 | 牌组已空，状态可见；确认框已经足够 |
| 单牌到上限 | 不需要 | 无 | 循环点击后不再触发；角标已显示 n/max |
| 单张/整叠/角色移除 | 不需要 | 无 | 标题行计数即时变化；undo/redo 常驻 |
| 分享码生成 | 不需要 | 打开面板 | 面板本身就是结果 |
| 复制分享码 | 不需要 | 按钮变「已复制」 | 状态已在按钮上 |
| 卡池过期/失败 | 必要 | 现有内联行 + 重试 | 已在网格上方，保留 |
| 资料补全失败 | 必要 | 现有抽屉内联重试 | 保留 |
| 首次展开手势提示 | 一次性 | 现有内联提示 | 保留 |

导入成功不再弹任何提示；确认后关闭对话框、展开抽屉并更新内容即可。服务端剔除的名单也不额外提示，避免高影响操作后再叠一条 Toast。成功仍需要一个内部事件触发「展开抽屉/回到第一张」，可以保留 `DeckNotice.Imported` 但不再生成文案，或换成独立的成功回调；不要连展开动作一起删。

导入框本身先做减法：**移除输入框右侧的粘贴按钮**，不再调用 `LocalClipboardManager`，也不再维护「剪贴板为空」提示；粘贴交给系统键盘/长按输入。这样输入框恢复为单行输入 + 取消/导入，错误只围绕输入内容本身。

导入失败则可以拿到具体原因，建议在对话框内联分四类显示：

1. **本地预校验**：输入去空白后不是 68 字符 → 输入框下方提示「分享码应为 68 个字符」；不再用 `LocalToast`。
2. **本地牌组不合法**：`DeckImportInvalid` 已有三个枚举，可直接映射成具体文案：
   - `TOO_MANY_ROLES` → 「角色超过 3 名」
   - `TOO_MANY_ACTIONS` → 「行动牌超过 30 张」
   - `TOO_MANY_COPIES` → 「单牌张数超过上限」
3. **无法识别**：空牌组（68 个相同字符这类假码）或服务端 `retcode=-501111`。实测后者 `message` 是「无法识别，请重新输入」，简中可以直接透传；英文/繁中建议按 `retcode` 走固定三语文案，避免中文服务端消息串语言。`DeckImportResult.NotRecognized` 用「无法识别该分享码」。
4. **网络/限流/验证码**：`ApiError.kind` 区分网络、限流、CAPTCHA，沿用现有 `apiErrorText` 的三语映射。

拿不到的部分：服务端 decode 成功时只回 `has_filter` + `filter_type`（失效牌 / 不符合角色要求两类），**没有逐张牌的具体原因**；导入成功又不提示，所以这部分不展示。

实现上把 `DeckNotice.ImportRejected(invalid: Boolean)` 扩成带 `DeckImportInvalid?` 或直接带 `errorText`；`DeckImportDialog` 增加 `errorText` / `importing` 参数，确认后不立刻关闭，失败时把错误显示在输入框下方，用户改码或取消再关闭。

结论：**主壳底部覆盖式提示只保留导出**；导入成功零提示，导入失败在对话框内联具体原因，接口失败和满 3/满 30 用卡池内联短提示；清空、单牌上限、单卡移除都删掉。这样既满足「只有导出回底部」，也不会出现「每次点牌都弹一条」的噪音。

生命周期：导出 Snackbar 用 `Short`；满 3/满 30 的内联短提示 2–3 秒或下一次操作后消失；接口错误保留到重试成功；导入失败留在对话框直到用户修改/取消。

### 3.12 S4 筛选面板重设计

「查看 N 张结果」不能简单删掉留白；这一版直接取消底部 footer，不再换一套信息结构。筛选是否生效由搜索框右侧的筛选图标 tint 表达，面板头部只保留标题、清除和关闭。推荐：

```text
┌──────────────────────────────────────────────┐
│ 筛选                            清除     ×   │
├──────────────────────────────────────────────┤
│ 元素   [不限] [冰] [水] [火] ...             │
│ 武器   [不限] [单手剑] [弓] ...              │
│ 阵营   [不限] [蒙德] [璃月] ...              │
│ 仅看已选  [开关]                             │
│ （内容可滚动）                               │
└──────────────────────────────────────────────┘
```

- 头部固定：标题 + 「清除」文字按钮 + 关闭 X；不再让整个 Column 滚动把头部卷走。
- **头部不显示结果数，也不显示「已筛选」**；是否处于筛选状态只由搜索框右侧筛选图标的 tint 双态表达。`DeckFilterSheet` 的 `resultCount` 参数和对应调用一起删掉。
- 主体滚动放所有 section；底部不再放「查看 N 张结果」。
- 「清除」清空当前 Tab 的所有筛选 + 仅看已选；没有筛选时禁用/低调。
- 关闭方式：X、系统返回、下滑；已确认不保留底部「完成/查看 N」按钮，也不留空白 footer。
- 颜色/排版与现有 ModalBottomSheet 一致，不引入新弹窗体系。

### 3.13 S5 undo/redo 状态

- `canUndo/canRedo` 由 history 栈推导，放进 `DeckBuilderUiState` 触发重组。
- 可用：正常图标色 + `IconButton` 波纹；不可用：`enabled=false` + disabled alpha，点击无波纹、无动作。
- `busy` 或 `resolving` 时两个按钮都禁用，避免和导入/角色重算交错。
- 按钮本身不做「长按提示」；内容描述用「撤销 / 重做」，无障碍不做额外适配。
- 颜色不要只靠 alpha 区分；可用 `onSurfaceVariant` vs `onSurface.copy(alpha=0.38f)`，确保深色模式也清楚。

### 3.14 F11/F13/F7/F8/F9/F5

这些是低风险收口，建议一起做：

- F11：三语 `deckbuilder_share_code_hint` 去掉「68 字符 ·」，保留「复制后可在官方牌组工具导入」。
- F13：删除 `showUndo`、`UndoBar` 和三条移除提示（`ExportBanner` 归 F10 处理）；移除后靠标题行计数变化和 undo 按钮反馈。
- F7：删除 `DeckPool` 满 30 的常驻 `Text`；保留 `dimmed` 和点击时的内联短提示。
- F8：`DeckFilterSheet` 删除底部 `Button`、`deckbuilder_filter_apply` 三语文案和 `resultCount` 参数；按 S4 重做头部（标题 + 清除 + 关闭）与滚动主体，不再显示结果数。
- F9：`DeckBuilderUiState` 增加 `roleOnlySelected` / `actionOnlySelected`；`setOnlySelected` 拆成两个；`resetPoolFilters` 两个都清；`DeckFilterSheet` 按当前 Tab 传值。
- F5：删 `toggleRoleCard` 的自动切 Tab 一行；第 4 个角色仍给 `RoleLimitReached`。

## 4. 推荐施工顺序

### 阶段 A：低风险收口

1. F10 导出回接 `onShowExportResult`，删除顶部 banner。
2. F4 菜单去标题；F7 删满 30 常驻行；F11 分享码说明。
3. F5 删自动跳 Tab；F3 加 `cycleAction` 纯函数并替换池点击。
4. F9 拆 `onlySelected`。
5. F12 删 `roleLabel` 覆盖；F13 删逐次移除提示和 `UndoBar`。
6. 删除清空成功、单牌上限等噪音提示；导出之外的提示先保持现状，阶段 E 统一收口。

这一阶段不改数据链路，适合先出一版真机包验证手感。

### 阶段 B：搜索行、标题与排序

1. 抽 `CompactSearchField`，图鉴和组牌器共用；回归图鉴搜索。
2. `DeckPool` 搜索行合并筛选/排序；角色、行动牌都有排序按钮。
3. `DeckSort` 改为 `Default/Initial`；按已确认的 B 方案实现默认排序（图鉴 rank、旧→新、天赋置顶），并用 pinyin4j 实现首字母排序。
4. `DeckDrawer` 改单行标题：`当前牌组` + 紧贴的两个紧凑计数 + 右侧 `undo → redo → ⋯`，**保留整行波纹**；不再做两行小标题。
5. 抽屉视觉同步：`DRAWER_EXPANDED_HEIGHT_FRACTION` 0.6→0.7；两个分区标题居中；角色卡 56→68dp 且三张居中；行动牌 6 列网格保持原尺寸/对齐。
6. 删除旧「花费/名称/类型」文案，更新源码闸门和单测。

### 阶段 C：角色筛选扩维 + 多选 + 面板重设计

1. `RoleWikiMeta` + tags 解析；芙宁娜别名；147/148 → 148/148 覆盖。
2. 动态生成武器/阵营选项，过滤空选项；映射三语标签。
3. 所有筛选状态改为 `Set`；「不限」与具体 chip 互斥，同维度 OR、跨维度 AND；拆两个 `onlySelected`。
4. `DeckFilterSheet` 按 S4 重做：固定头部（标题 + 清除 + 关闭，无结果数）+ 滚动主体，删除底部「查看 N」。
5. 单测：甘雨（冰/弓/璃月）、迪奥娜（冰/弓/蒙德）、凯亚（冰/单手剑/蒙德）、芙宁娜（水/单手剑/枫丹）；多选/不限/跨维度组合。

### 阶段 D：undo/redo

1. `DeckHistory` 纯类 + 单测（record/undo/redo/redo 清空/上限）。
2. `setDraft(recordHistory)` 事务化；角色重算 `record=false`；busy/resolving 禁用。
3. `DeckDrawer` 标题行加 undo/redo；可用性/颜色/波纹按 S5。
4. 单测/源码闸门：加牌 → 减牌 → undo → redo；清空 → undo；导入 → undo；角色变更自动剔除 → undo 恢复。

### 阶段 E：提示体系收口

1. 按 S3 矩阵改导入成功/失败、接口失败、角色满 3、行动牌满 30、自动剔除说明。
2. 导入对话框移除粘贴按钮/剪贴板读取；导入成功零提示，只展开抽屉；导入失败留在对话框内并显示具体原因；全局底部只保留导出 Snackbar。
3. 删除 `LocalToast` 中不再使用的 key 和 `deckbuilder_import_paste` / `deckbuilder_clipboard_empty` / `deckbuilder_filter_with_count` / `deckbuilder_filter_apply` 三语文案；补源码闸门。
4. 全量回归 + K30 冒烟 + 截图。

## 5. 文件清单

| 文件 | 改动 |
|---|---|
| `ui/screens/deckbuilder/DeckPool.kt` | 搜索行合并；角色/行动牌筛选+排序按钮；F7；F9 分 Tab；默认/首字母排序调用；不再向筛选面板传 `resultCount` |
| `ui/screens/deckbuilder/DeckFilterSheet.kt` | 武器/阵营 section；多选 Set；固定头部（标题/清除/关闭，无结果数）；删「查看 N」和 `resultCount`；onlySelected 分 Tab |
| `ui/screens/deckbuilder/DeckBuilderViewModel.kt` | F5；F9 字段；F3 调用；F15 history；筛选 Set；S3 提示收口；`ImportRejected` 带具体原因，成功不弹提示 |
| `ui/screens/deckbuilder/DeckBuilderModel.kt` | `RoleWikiMeta`/tags/别名；筛选 Set + 多选谓词；默认排序；首字母排序/拼音缓存 |
| `domain/deck/DeckRules.kt` | `cycleAction` 纯函数 |
| `ui/screens/deckbuilder/DeckDrawer.kt` | 单行标题 + 紧贴计数（常量标题）；undo/redo/menu；0.7 最大高度；分区标题居中；角色卡 68dp 居中；行动牌网格不动 |
| `ui/screens/deckbuilder/DeckBuilderRoute.kt` | F10 回接；删 banner/undo bar/移除提示；F12 调用；S3 提示改内联 |
| `ui/screens/deckbuilder/DeckImportDialog.kt` | 移除粘贴按钮/剪贴板读取；长度与具体错误都内联显示；确认后不立即关闭；成功由外部展开抽屉 |
| `ui/screens/deckbuilder/DeckShareCodeSheet.kt` + `strings.xml`×3 | F11；新增「默认/首字母」「筛选/清除」等文案；删 `deckbuilder_filter_apply` / `deckbuilder_filter_with_count` / `deckbuilder_import_paste` / `deckbuilder_clipboard_empty` |
| `ui/export/DeckImageExport.kt` / `DeckExport.kt` | F12 口径/注释/测试 |
| `ui/components/CompactSearchField.kt`（新） | F1 共用搜索框 |
| `ui/screens/cardwiki/CardWikiRoute.kt` | F1 改用共用搜索框 |
| `gradle/libs.versions.toml` + `app/build.gradle.kts` | 新增 pinyin4j 2.5.1 |
| 测试 | `DeckRulesTest`、`DeckBuilderModelTest`、`DeckBuilderSourceGateTest`、`DeckDrawerLayoutTest`、`DeckImageExportTest`、新增 `DeckHistoryTest`、`DeckSortTest` |

不做：应用内无障碍、图片 `ACTION_SEND`、本地分享码编解码、逐角色 `CardBasicInfo` 请求、历史落盘。

## 6. 验收清单

### JVM / 构建

- `cycleAction` 0→1→2→1→0；max=1 的 0→1→0；满 30 + count>0 可减；满 30 + count=0 no-op。
- 角色筛选：元素/武器/阵营单条件、组合条件、多选 OR、跨维度 AND、「不限」互斥；空选项不显示；芙宁娜别名覆盖。
- onlySelected：两个 Tab 独立；切换后保持；reset 两个都清。
- 搜索：trim、忽略大小写、清空；搜索行高度 ≤48dp。
- 抽屉尺寸：`DRAWER_EXPANDED_HEIGHT_FRACTION=0.7f`；`drawerContentHeightDp(800, 1000)=512dp`（0.7×800−48）；角色槽 68dp，`drawerBodyHeightDp` 同比增加；三张角色卡 3×68+2×8=220dp，在 360dp 内容宽度内居中。
- 标题行：`当前牌组` 文案常量；计数紧贴标题；360dp 下单行不换行；undo/redo/menu 顺序固定。
- 筛选面板：头部没有 `resultCount`，`DeckFilterSheet` 不再接收结果数；筛选图标双态 tint 仍生效。
- 导入框：源码闸门确认没有 `ContentPaste` / `LocalClipboardManager` / `deckbuilder_import_paste` / `deckbuilder_clipboard_empty`；长度错误内联。
- 排序：`Default` 行动牌为天赋置顶（不分区）→装备→支援→事件，区内旧→新；角色为元素分区、区内旧→新；`Initial` 女士→N、邪龙→X、甘雨→G、凯亚→K、迪奥娜→D、芙宁娜→F；英文/数字/引号兜底；同字母 tie-break 稳定。
- 天赋牌：唯此一心、猫爪冰摇、冷血之剑在最前，按推出时间旧→新，装备区内不重复出现；三人池 3 张天赋全覆盖。
- 历史：add/remove/clear/import/角色重算；undo/redo；新操作清 redo；上限 50；busy/resolving 禁用。
- 导入错误：TOO_MANY_ROLES/ACTIONS/COPIES 各自文案；-501111 显示「无法识别，请重新输入」；网络/限流/CAPTCHA 走 `apiErrorText`；成功不弹提示，只展开抽屉。
- 导出图：默认分区标题「出战阵容」「出战牌组」；title 仍是三角色名。
- 三语键集合全等；分享码说明不含「68」；删掉 `deckbuilder_filter_apply` / `deckbuilder_filter_with_count` / `deckbuilder_import_paste` / `deckbuilder_clipboard_empty` 后所有 locale 同步；新增排序/筛选文案三语齐全。
- `compileDebugKotlin` / `testDebugUnitTest` / `lintDebug` / `assembleDebug` 全绿。

### K30 真机

1. 搜索行：48dp 胶囊、筛选/排序同排；角色和行动牌都有排序；卡池多出约半行到一行；切换角色/行动牌不跳版。
2. 排序：行动牌默认天赋牌在最前，随后装备→支援→事件，各区内旧→新、不混杂；切「首字母」后「女士」在 N 区、「邪龙」在 X 区；角色同样可切。
3. 角色筛选：元素/武器/阵营三段可用；「不限」与具体 chip 互斥；同时选花费 0+1 可筛出并集；跨维度 AND 正确；实时生效，无「查看 N」；筛选图标无 badge，未筛选/已筛选双态着色；面板头部**没有**结果数/已筛选，只有标题、清除、关闭。
4. 点击循环：同一张牌 0→1→2→1→0；满 30 时 count>0 可减，count=0 提示；角标同步。
5. 选满 3 角色不自动跳；第 4 个给提示。
6. 满 30 无底部常驻行；标题行紧贴显示「角色 3/3」「行动牌 n/30」；「当前牌组」不随筛选/排序/Tab 变化。
7. 菜单无「还差」标题；标题文字/空白点击有波纹且展开抽屉；undo/redo 在菜单左侧，可用有波纹，不可用置灰且点击无波纹。
8. 移除手牌不再出 Snackbar；undo/redo 可回滚加牌/减牌/清空/导入；按钮禁用态正确。
9. 导出提示在底部、有进入/退出动画、无 X；「查看」能打开相册；其他提示不出现底部覆盖，导入成功零提示。
10. 导入框没有右侧粘贴按钮；长度错误在输入框下方内联；失败不关框。
11. 抽屉最大展开比上一版多约一屏 10% 高度；「角色牌」「行动牌」标题居中，三张角色卡居中且卡面约大 20%；行动牌 6 列大小/对齐不变。
12. 分享图顶部固定「出战阵容」「出战牌组」，右下角三角色名；分享码说明无字符数。
13. 截图 5 张：搜索行 + 排序菜单、多选筛选面板、循环 + undo/redo、抽屉展开（高度/居中角色）、导出底栏/分享图。

## 7. 已确认口径

第二轮补充的 1–16 条与第三轮 1–5 条全部确认，不再留有阻塞问题：

1. 「事件牌」= 行动牌总数，计数紧贴标题行「当前牌组」右侧，写「角色 3/3」「行动牌 n/30」。
2. 角色按 148 动态数据，200 只留布局余量。
3. 只有导出卡组图明确回主壳底部 Snackbar；其他提示按 S3 分级。
4. undo/redo 覆盖全部草稿变更，只存内存，不落盘。
5. 不做特殊模式；角色筛选只做元素/武器/阵营。
6. 「查看 N 张结果」删除；筛选面板头部也不显示结果数/已筛选，按 S4 重设计，不保留底部按钮。
7. 保留标题点击展开和默认波纹；`undo → redo → ⋯` 固定在右侧，可用有波纹，不可用置灰无波纹。
8. `默认` = 类型分区 + 推出时间，不是当前花费，也不是接口原顺序。
9. 行动牌按 3 个 `card_type` 大区：**装备 → 支援 → 事件**；角色天赋牌放最前，不受分区限制。
10. 每个区域内部按推出时间 **旧→新**。
11. 数据路线用 B：图鉴 rank；图鉴列表本身新→旧，排序时反转。
12. 筛选按钮**不显示 badge**；只用图标 tint 双态表示是否生效，`onlySelected` 也算激活态。
13. 导入成功**不弹任何提示**；只关闭对话框、展开抽屉并更新内容，剔除名单也不额外提示。
14. 导入失败在导入对话框内联具体原因，保留输入；能拿到的原因见 S3，拿不到逐张剔除原因就不展示。
15. 拼音数据源没有稳定的 pinyin/romaji 字段，使用 pinyin4j；多音字先接受近似，发现具体错名再加小 override。
16. 天赋牌内部也按推出时间 **旧→新**，不再按角色槽顺序。
17. 导入框**移除粘贴按钮**，不主动读剪贴板；粘贴交给系统键盘/长按。
18. 抽屉最大展开从 0.6 提到 **0.7**，约多一屏 10%；peek 96dp 不变。
19. 抽屉「角色牌」「行动牌」分区标题居中；三张角色卡居中、卡面 56→68dp（约 +20%）；行动牌 6 列网格尺寸/对齐不变。
20. 「当前牌组」是常量，不随筛选、搜索、排序、Tab 或计数变化。

补充说明：8–11 只影响 `默认`；`首字母` 始终是全局 A-Z，不分区。


## 8. 附录：数据证据

- 组牌角色接口：`https://api-takumi.mihoyo.com/event/cardsquare/roles`，2026-12-06 返回 148 个角色。
- 图鉴角色频道：`https://act-api-takumi-static.mihoyo.com/common/blackboard/ys_obc/v1/home/content/list?app_sn=ys_obc&channel_id=231`，返回 150 条。
- 名称匹配：147 条精确匹配；`芙宁娜` 对应 `芙宁娜·芒`、`芙宁娜·荒` 两形态（水/单手剑/枫丹，一致）；`焚尽的炽炎魔女` 不在组牌角色池；合计覆盖 148/148。
- 武器：单手剑、法器、弓、其他武器、双手剑、长柄武器（6 类）。
- 阵营：稻妻、镀金旅团、枫丹、寰宇劫灭、璃月、蒙德、魔物、纳塔、挪德卡莱、圣骸兽、须弥、愚人众（12 类）。
- 行动牌接口：`POST https://api-takumi.mihoyo.com/event/cardsquare/actions`，凯亚/迪奥娜/甘雨组合返回 313 张；空角色池 307 张。313 张按 `card_type` + `card_tag[0]` 连续分成 18 段；装备牌含标签 6 的 3 张、武器 49、圣遗物 60、其他 10；支援牌含场地 37、伙伴 35、道具 8、元素幻变 10；事件牌含场地/元素共鸣/事件等 101。接口无发布时间字段。
- 图鉴行动牌频道：`channel_id=234`，584 条；313 张行动牌名称 313/313 全部匹配；列表新→旧，`content_id` 随新条目递减；`article_time` 实测为 `"0"`，只能把列表顺序/contentId 当发布时间代理。
- 拼音：工程当前无拼音库；pinyin4j 2.5.1 在 Maven Central 可用，jar 约 324KB；TinyPinyin 也可用但坐标稳定性不如 pinyin4j。
- 拼音数据源核查：`cardsquare/roles` 字段只有 `basic.name` 等；`cardsquare/actions` 只有 `basic.name`/`card_tag`/`card_type` 等；`common_conf` 只有元素/类型/标签/花费的中文名；图鉴 233/234 条目字段为 `title`/`ext`/`summary`/`alias_name` 等，`alias_name` 实测 795 条全为空，`ext` 不含拼音。没有稳定拼音字段，故不依赖数据源。
- 导入错误实测：合法 68 字符码 → `retcode=0`、3 角色/30 张；截短 1 位 → `retcode=-501111`、`message="无法识别，请重新输入"`；68 个 A → `retcode=0` 但 `role_cards/action_cards` 都为空。服务端不返回逐张牌的错误原因；成功时只有 `has_filter`/`filter_type`。
- 现有代码证据：`DeckBuilderViewModel.kt` 第 286 行自动切 Tab；`DeckPool.kt` 搜索框/筛选行/满 30 行；`DeckFilterSheet.kt` 角色只有元素、`onlySelected` 单布尔、底部 apply 按钮、头部无结果数；`DeckDrawer.kt` 标题行右侧计数、`DRAWER_EXPANDED_HEIGHT_FRACTION=0.6f`、角色 56dp 左对齐、行动牌 6 列；`DeckImportDialog.kt` 右侧 `ContentPaste` 按钮；`DeckBuilderRoute.kt` 顶部 `ExportBannerBar` 与闲置的 `onShowExportResult`；`DeckImageExport.kt` 默认分区标题且分区标题/角色卡居中；`GigiNavHost.showExportResult` 的底部 Snackbar 链路。

