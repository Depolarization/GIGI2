# 卡牌详情「标准 / 自行巧局」双页改造施工报告（v69 · 已冻结）

- 日期：2026-12-08
- 状态：**已冻结（Q2/Q3 已拍板）**；施工以本报告为准，不再改设计口径
- 施工状态：**已完成**；`testDebugUnitTest` 1032 项全过、`lintDebug` 通过、`assembleDebug` 通过，并已在 K30 真机完成验收
- 施工前复核：行动牌 h1 后按 rich_text 全量复核，80/80 有自巧效果；旧「33 张为空」统计已修正（见 1.4）
- 对象：`D:\AndroidStudioProjects\GIGI`（Android / Jetpack Compose，包名 `com.gigi.tcg`，versionName 1.0.4）
- 基线：v68 已交付（详情页 Tab 记忆 / 统计与玩家弹窗跳详情 / 组牌器首开 shimmer）；工作区为 V64–V68 未提交状态
- 性质：调研 + 设计 + 施工口径；已按冻结口径施工完成并完成真机验收。
- 取证：米游社 Wiki 公开接口（列表 + 详情 + 更新记录）全量/抽样抓取 + K30 真机现状复现 + 当前工作区源码
- 本地样本：`D:\AndroidStudioProjects\GIGI\.task\research\v69\`（可复查、可重跑）

---

## 0. 结论速览

| # | 问题 | 结论 |
|---|---|---|
| 1 | 为什么自行巧局技能缺失 | **不是 UI 漏渲染，是解析器只取第一个「卡牌技能」模块**。官方同一个 entry_page 里有两套机制模块，第二套被 `parseSkills()` 整体丢弃。 |
| 2 | 官方数据是否可靠 | 角色牌 150 张中 **62 张**有第二套实技能；这 62 张与图鉴「特殊模式/自行巧局」标签集合**完全相等（双向差集 0）**。 |
| 3 | 页面结构怎么改 | **移除卡面页**；详情只保留最多两个顶部页签：**标准 / 自行巧局**。每页依次为「卡面头部 → 基础信息 → 技能 / 效果」。没有自巧数据的卡只有标准一页，不显示空页签。 |
| 4 | 两页卡面怎么处理 | 两页顶部使用同一个 `CardFaceHeader`（同一张标准卡面），右下角是**类似技能图标角标的下载按钮**；点击后打开与旧卡面页完全相同的卡面下载对话框，共用同一个 `coverDialog`。 |
| 5 | 图鉴筛选联动 | 图鉴「特殊模式 = 自行巧局」时，跳详情带 `initial_tab=1`，直接落自行巧局页；无自巧数据则回退标准页，不 toast。 |
| 6 | 行动牌要不要一起做 | **已拍板：同批做**。官方行动牌页面用 `<h1>自行巧局</h1>` 作为分隔，可以可靠识别；行动牌与角色牌一样移除卡面页，标准 / 自行巧局双页，基础信息沿用标准。 |
| 7 | 更新记录能不能做 | **不能查看历史版本的具体内容**。官方接口只有日期、编辑者、改动模块；`version_desc` 全空，没有版本快照/diff。按本轮口径，**不显示更新记录**。 |
| 8 | 主要边界 | 5 张角色有自巧技能但缺第二套基础信息，自巧页头部回退为「卡名 + 继承 chips + 该模式暂无基础信息」；完全无自巧数据时**隐藏页签、下方单页不可切换**。63 张角色为占位块；29 张无 h1 行动牌无自巧。 |
| 9 | 改造前证据 | 真机截图：`.task/research/v69/ui-10.png`（改造前赛索斯详情只显示标准技能）。 |

**一句话**：角色牌与行动牌都移除卡面页，改成「标准 / 自行巧局」双页；两页共用同一张卡面和同一套下载事件；无自巧数据时隐藏页签并锁定单页；更新记录因看不到具体历史内容，不做。

---

## 1. 官方数据源取证

### 1.1 接口与频道

| 用途 | 接口 |
|---|---|
| 图鉴列表 | `https://act-api-takumi-static.mihoyo.com/common/blackboard/ys_obc/v1/home/content/list?app_sn=ys_obc&channel_id=231` |
| 卡牌详情 | `https://act-api-takumi-static.mihoyo.com/hoyowiki/genshin/wapi/entry_page?app_sn=ys_obc&entry_page_id=<id>&lang=zh-cn` |

- 两者都是公开接口，无需登录；加 `User-Agent: Mozilla/5.0` 即可，本轮连续请求 150 + 79 + 61 次未触发限流。
- 列表 `channel_id=231` 下有三个子频道：**233 角色牌（150 张）**、**234 行动牌（584 张）**、**235 魔物牌（61 张）**。
- 233 / 234 的筛选器含分组 **「特殊模式」→「自行巧局」**；235 魔物牌无此筛选项。
- 详情接口即使传 `lang=en-us`，模块名与模块正文仍返回中文（实测 501424）；因此解析常量与筛选值不会因界面语言漂移。

### 1.2 角色牌：同一页里有两套机制模块

以**卡维（501424）**为例，`modules` 顺序：

| # | name | id | 内容摘要 |
|---|---|---|---|
| 1 | 基础信息 | 131 | 生命 12、充能 2；元素：草 / 武器：双手剑 / 阵营：须弥 / 获取方式 |
| 2 | 卡牌技能 | 132 | 旋规设矩（普攻）/ 画则巧施（战技）/ 繁绘隅穹（爆发） |
| 3 | 召唤物 | 133 | 标准模式召唤物 |
| 4 | 卡牌故事 | 134 | — |
| 5 | 基础信息 | 6496 | 生命 8、充能 2；**充能：2点 / 攻击：2**（无元素、武器、阵营） |
| 6 | 卡牌技能 | 6497 | 旋规设距（普攻，life=0）/ 繁绘隅穹（爆发，life=0）/ 画巧则施（被动） |
| 7 | 召唤物 | 6498 | 自巧模式召唤物 |
| 8 | （空） | 6537 | `collapse_panel`，正文 `<h1>自行巧局</h1>` |
| 9 | 天赋牌 | 8550 | — |
| 10 | （空） | 8551 | — |

关键点：

- **模块 `name` 完全同名，没有模式标签**；只能按「出现序号」成组：第 1 个基础信息 + 第 1 个卡牌技能 = 标准，第 2 个 = 自行巧局。
- 第 8 个 `<h1>自行巧局</h1>` 出现在**第二套模块之后**，所以「h1 的位置」在角色牌上不能当分组依据；它只说明这一页有自巧段。
- 第 5 个基础信息带 `common_img` / `gold_img`（与第 1 个同图、不同上传批次），卡面不需要额外处理。
- 第二套技能 `life` 多为 0（自巧没有骰费），`energy` 仍表示充能；例如神里绫华（5373）自巧技能 life=0/3/0、生命 8。

**占位页**（凯亚 5375、迪奥娜 5356）长这样：

| # | name | 内容 |
|---|---|---|
| 1 | 基础信息 | 正常标准数据 |
| 2 | 卡牌技能 | 正常标准技能 |
| 3 | 基础信息 | **life=0；attr 只有「充能：」「攻击：」，且 value 都为空** |
| 4 | 卡牌技能 | **只有一条 `tab_name="默认标题"`、`skill_type` 为空** |

⇒ 判「有没有自巧数据」时，**不能只看「有第二个攻击键」，必须要求攻击值非空**，否则 63 张占位卡会全部误判。

### 1.3 角色牌全量统计（150 张）

| 项 | 数量 | 说明 |
|---|---:|---|
| 角色牌总数 | 150 | 频道 233 |
| 带「特殊模式/自行巧局」标签 | 62 | `ext.c_233.filter.text` 含该字符串 |
| 第二套「卡牌技能」为实数据 | 62 | 有非空、且非「默认标题」的技能 |
| 第二套为占位块 | 63 | 只有「默认标题」 |
| 根本没有第二套技能模块 | 25 | — |
| 标签集合 ↔ 实数据集合 | **完全相等** | 双向差集均为 0 |

62 张实数据卡的细分：

| 项 | 数量 | 备注 |
|---|---:|---|
| 有第二套「基础信息」 | 57 | — |
| 其中属性含「攻击」且值非空 | 56 | 攻击值实测为 1–5 的整数 |
| 没有第二套「基础信息」 | 5 | 赛索斯 505320、艾梅莉埃 504779、阿蕾奇诺 504516、克洛琳德 503960、希格雯 503428 |
| 第二套有「基础信息」但无「攻击」 | 1 | **莱依拉 500457**：life=15、属性为元素/武器/阵营/充能（官方录入不一致） |
| 第二套仍含「普通攻击」类型 | 26 | 自巧并非一律删普攻 |
| 两套技能名集合完全相同 | 4 | 克洛琳德 / 瑶瑶 / 香菱 / 菲谢尔（数值不同） |
| 两套技能名集合不同 | 58 | 多数角色差异明显 |

自巧基础信息的生命分布：6（4 张）、8（28）、10（12）、12（9）、15（1，莱依拉）、16（3）——**不存在「统一 8 血」的规律**，必须按卡读取。

典型差异：

- **卡维**：标准 3 技能（life=1/3/3、有骰费）；自巧 3 技能（life=0/0/0，含被动、描述为自动战斗口径）。
- **神里绫华**：标准 4 技能；自巧 3 技能（无元素战技）。
- **嘉明**：标准 3 技能；自巧 2 技能（无普攻）。
- **甘雨**：标准 4 技能；自巧 3 技能，且多一个「自行：蓄力强化」被动。

### 1.4 行动牌：h1 分隔才是可靠信号

行动牌总 584 张，带自行巧局标签 79 张。本轮抓取 79 张带标签 + 30 张随机未标记，共 109 个详情样本。

以**失冕的宝冠（505682）**为例：

| # | name | id | 内容 |
|---|---|---|---|
| 1 | 基础信息 | 1 | 装备牌 / 圣遗物 / 花费 0 |
| 2 | 效果描述 | 2 | 标准：我方触发燃烧反应后：敌方当前出战角色下次受到的伤害 +1… |
| 3 | 卡牌故事 | 3 | — |
| 4 | （空） | 6632 | `collapse_panel`，正文 `<h1>自行巧局</h1>` |
| 5 | （空） | 6633 | `collapse_panel`，空段落（立本这里是「强力支援」标题） |
| 6 | 效果描述 | 6634 | 自巧：攻击力 +1。我方触发燃烧反应后：所附属角色攻击力 +1。 |

109 个样本的结构统计：

| 项 | 数量 |
|---|---:|
| 出现 `<h1>自行巧局</h1>` 分隔 | 80 |
| 其中 h1 后第一个非空 rich_text（不限模块名） | **80** |
| 其中 h1 后效果为空 | **0** |
| 没有 h1、且只有一个效果 | 29 |
| 没有 h1、却有两个效果 | **0** |

⇒ **不能按「效果模块数量 ≥ 2」判自巧**（会把普通多段文本误判）；要按「h1 分隔之后的第一个非空 rich_text」取。

**施工前复核修正**：旧统计只把 name=`效果描述` 的模块当作第二效果，漏掉了 `强力支援` 等自定义模块，曾误判「33 张带标签但自巧段为空」。按原始 JSON 全量复核后，80 张有 h1 的行动牌**全部**有非空自巧效果；0 张为空。解析器必须按 rich_text 是否存在取，不能按模块名取。

三个值得注意的例子：

- **立本 5455**：带标签；第二段效果在 h1 之后，是自巧口径（进度/奇货匣），但文本不含「攻击力」——说明不能靠关键词判自巧。
- **赌徒的耳环 5424**：**不带标签**，但页面有 h1 与自巧效果（攻击力 +2、治疗自身 2 点）。
- **老章 500023 / 元素共鸣：交织之冰 5377**：第二效果在 `强力支援` 模块，非空；旧统计只看 `效果描述` 会漏掉，现已修正。

⇒ 行动牌同样必须**按数据判定**，标签只用于图鉴筛选；「带标签」不等于「一定有自巧效果」，但本轮 79 张带标签样本全部有 h1 与非空自巧效果；真正没有自巧的是 29 张无 h1 样本。

### 1.5 追加取证：更新记录为什么不做

官方卡牌页有独立的「更新记录」页面：

`https://baike.mihoyo.com/ys/obc/content/<entry_page_id>/upgrade-records`

页面标题是「更新记录」，表格列为 **编辑者 / 更新内容 / 更新时间**；前端请求：

`https://act-api-takumi-static.mihoyo.com/hoyowiki/genshin/wapi/entry_page/history?app_sn=ys_obc&entry_page_id=<id>&lang=zh-cn&page_num=1&page_size=20`

返回字段只有：

| 字段 | 含义 |
|---|---|
| `updated_at` | 更新时间，Unix 秒字符串 |
| `editor_name` / `editor_avatar` | 编辑者昵称 / 头像 |
| `update_module_names` | 本次改动过的模块名（基础信息 / 卡牌技能 / 天赋牌 / 效果描述 / 强力支援 等） |
| `version_desc` | 版本说明；**150 张角色牌 + 79 张行动牌样本全为空** |

**不能查看历史版本具体是什么**：

- 接口不返回历史版本的正文快照，也没有 revision id / diff / 调整前 → 调整后字段；
- 官方页面只把 `update_module_names` 拼成「更新内容」，没有点进某个历史版本的入口；
- 因此只能知道「某天某人改过『卡牌技能』模块」，不知道「改成了什么」。
- 150 张角色牌全部有记录（1–15 条，均值 6.8）；79 张行动牌样本 2–7 条；`version_desc` 非空数为 0。
- 按本轮口径：**无法查看具体历史内容，就不显示更新记录**。报告中不再设计更新记录 UI、模型、文案与测试；不再保留 Q6/Q7；「来自官方 Wiki 的词条更新记录…」说明文本也随整块一起取消。

### 1.6 取证结论

1. **角色牌**：第二套「卡牌技能」= 自行巧局技能；用「第二个技能块里有真实技能」判定，62/62 命中，占位块 63 张全部排除。
2. **行动牌**：h1「自行巧局」分隔之后的首个非空 rich_text（不限模块名）= 自巧效果；无 h1 即无自巧段。
3. 标签与数据在角色牌上 1:1，在行动牌上不一致；**实现一律以数据为准**。
4. **双模式本身**不需要新增网络请求，现有 `entry_page` 一次返回全部模式；更新记录因无法查看具体内容，不接入。

---

## 2. 工程现状与根因

### 2.1 解析器只取第一套

`app/src/main/java/com/gigi/tcg/domain/CardDetailParser.kt`：

- `parse()` 取**第一个**「基础信息」，失败返回 null。
- `parseSkills()` 取 `modules.firstOrNull { it.name == "卡牌技能" }`，且只解 `components.firstOrNull()`。
- `parseEffect()` 顺序找**第一个**非空「效果描述」就返回。
- `CardDetail` 只有单份 `info / element / skills / effect`，`isAction = skills.isEmpty() && effect != null`。

⇒ 卡维、赛索斯们的第二套技能块被整体忽略；行动牌的第二段效果同样被忽略。

### 2.2 UI 只有单份数据，且卡面单独占一页

`CardDetailScreen.kt` 现状：

- `HorizontalPager` 固定 2 页：第 0 页 `CoverTab`（卡面），第 1 页 `DetailTab`（技能 / 效果）；
- 顶部 `TabRow` 是「卡面 / 技能（效果）」；
- `CoverTab` 底部是整行「下载」按钮，走 `CardDownloads.coverDialog(info)`；
- `DetailTab` 只渲染 `detail.info`、`detail.skills` / `detail.effect`，没有模式概念。

`CardBasicInfoHeader.kt` 现状：

- 左侧 88 × 151 缩略图，右侧卡名 / 徽章 / 属性 chips；
- `BadgeData` 只有 `Life / Energy / Cost / Plain`；
- 角色只出「生命 > 0」「充能 > 0」，**没有「攻击力」徽章**；
- `chipTexts()` 跳过 类型/花费/充能/获取方式，没有跳过「攻击」。

`CardDetailViewModel.download()` 现状：

- 技能图标下载靠 `detail.skills.firstOrNull { it.iconUrl == option.url }?.name` 反查文件名；
- 多模式后必须跨模式查，否则自巧技能图标会丢名字。

### 2.3 图鉴入口不带模式

`CardWikiRoute`：

- `WikiPage` 里 `selections` 是 `rememberSaveable` 的本地 Map；
- 点击卡片只 `viewModel.openCard(contentId)`；
- `GigiNavHost` 只给详情传 `initial_tab`（v68，组牌器用）；
- 图鉴入口固定 `cardDetailRoute(it)`（默认卡面页）。

⇒ 即使筛选了自行巧局，详情也不知道该优先显示自巧。

### 2.4 真机复现

K30、v68 包：

- 图鉴 → 角色牌 → 特殊模式「自行巧局」→ 列表首屏出现赛索斯、艾梅莉埃、水形幻人（截图 `.task/research/v69/ui-5.png`）。
- 点赛索斯 → 详情「技能」页只显示**标准** 4 技能：王家苇箭术 / 古仪·鸣砂掣雷 / 秘仪·瞑光贯影 / 黑鸢的密喻（截图 `ui-10.png`）。
- 官方页里赛索斯自巧 3 技能：王家苇箭术（life=0）/ 秘仪·瞑光贯影（life=4）/ 黑鸢的密喻（被动）——完全没上屏。

---

## 3. 方案设计

### 3.1 数据模型（兼容式，尽量不动既有调用点）

```kotlin
/** 一个模式下的完整详情；自巧可能缺基础信息 */
data class CardModeDetail(
    val info: CardBasicInfo?,
    val element: CardElement,
    val skills: List<CardSkill>,
    val effect: CardEffect?,
) {
    val isAction: Boolean get() = skills.isEmpty() && effect != null
}

data class CardDetail(
    val info: CardBasicInfo,
    val element: CardElement,
    val skills: List<CardSkill>,
    val effect: CardEffect?,
    /** 自行巧局；null = 这张卡没有可展示的第二模式 */
    val autoChess: CardModeDetail? = null,
) {
    val isAction: Boolean get() = skills.isEmpty() && effect != null
    val hasAutoChess: Boolean get() = autoChess != null
}
```

- `autoChess` 带默认值 `null`：现有 `CardDetail(...)` 构造点、`CardDetailCacheTest` 和所有 `detail.info/skills/effect/isAction` 断言**无需改动**。
- 不把 `CardDetail` 改成 `modes: List<...>`：那会逼着 9 处构造与 19 处断言一起改，收益为零。
- 标准模式字段保持在顶层，自巧只作为附加块；UI 用「当前页」选择读哪一份。

### 3.2 解析规则

`parse()` 先按模块名分组（保持原顺序）：

```text
basics  = modules.filter { name == "基础信息" }
skills  = modules.filter { name == "卡牌技能" }
effects = modules.filter { name == "效果描述" }
```

**标准模式**：第 1 个 basics + 第 1 个 skills + 第 1 个非空 effects（与现有行为完全一致）。

**角色牌自巧**：

- 取第 2 个「卡牌技能」块；
- 有效条件：块内至少一条技能满足 `tab_name` 非空、`skill_type` 非空、`tab_name != "默认标题"`；
- 基础信息取第 2 个「基础信息」（可能为 null）；
- 元素取 `elementOf(info2)`，若为 `Unknown` 则回退标准模式的 element（卡维等 56 张自巧基础信息没有「元素：」）；
- `effect = null`（角色牌没有效果模块）。

**行动牌自巧（已拍板同批做）**：

- 在模块里找正文匹配 `<h1[^>]*>\s*(?:自行巧局|Automatic Artistry)\s*</h1>` 的分隔模块；
- 自巧效果 = 该分隔之后**第一个非空 rich_text**（不限定模块名；实测可能是「效果描述」，也可能是「强力支援」）；
- 若为空、或与标准效果文本完全相同 ⇒ 无自巧；
- 基础信息沿用标准（行动牌只有一个基础信息），element 沿用标准。

**忽略**第三套及以后模块（当前数据不存在，防御未来）。

判定验算：

| 卡 | 第二块内容 | 结果 |
|---|---|---|
| 卡维 501424 | 3 条真实技能 | 有自巧 |
| 凯亚 5375 | 「默认标题」+ 空类型；攻击值为空 | 无自巧 |
| 赛索斯 505320 | 3 条真实技能，无第二套基础信息 | 有自巧（info=null） |
| 莱依拉 500457 | 2 条真实技能；基础信息 life=15、无攻击 | 有自巧（攻击徽章不显示） |
| 失冕的宝冠 505682 | h1 之后有非空效果 | 有自巧效果 |
| 立本 5455 | h1 之后有非空效果（不含「攻击力」） | 有自巧效果 |
| 运筹帷幄 5481 | 无 h1 | 无自巧 |
| 元素共鸣：交织之冰 5377 | h1 后 `强力支援` 模块非空 | 有自巧效果 |
| 海乱鬼·炎威 5584 | 第二个技能块是空 list | 无自巧 |

### 3.3 页面结构：移除卡面页，改为标准 / 自行巧局双页

**方案对比**：

| 方案 | 形态 | 结论 |
|---|---|---|
| **A** | 删除 `CoverTab`；顶部只保留「标准 / 自行巧局」两个页签；每页 = 卡面头部 + 基础信息 + 技能 / 效果 | **本轮采用** |
| B | 单页内「标准 / 自行巧局」双段切换（上一版） | 否决：用户已明确要独立自巧页 |
| C | 三页签：卡面 / 标准 / 自行巧局 | 否决：卡面页要移除 |
| D | 单页上下堆叠两套内容 | 否决：页面过长，模式对比弱 |

**页面顺序**（两页完全同构）：

```text
[顶部 TabRow：标准 / 自行巧局]   ← 仅当 autoChess != null 时显示
┌ 标准页 / 自行巧局页 ─────────────────
│ CardFaceHeader（卡面 + 右下下载角标）
│ CardBasicInfoHeader（卡名 / 徽章 / chips）
│ SectionLabel（技能 / 效果）
│ CardSkillCard ×N 或 CardEffectCard ×1
└──────────────────────────────────────
```

- **完全没有自巧数据**（`autoChess == null`）：只有标准页，**不渲染 TabRow，也不创建 HorizontalPager**；下方始终是标准页，无法切页。
- 5 张「有自巧技能、但缺第二套基础信息」的角色仍算有自巧数据，显示双页；自巧页头部走回退（见 3.5）。
- 有自巧数据：两页均可左右滑动或点页签切换。
- 不再有「卡面」页签，也不再保留旧的全屏卡面预览。

### 3.4 卡面头部与下载按钮（两页共用）

**`CardFaceHeader`**：

- 位于每页 `LazyColumn` 第一个 item，水平居中；卡面宽 **168dp**、按官方 7:12 比例（高约 288dp），最大不超过 200dp；圆角 `shapes.medium`（12dp），底色 `surfaceContainerHighest`。
- 图片取 `detail.info.commonImg ?: detail.info.goldImg`；两页都用**标准 info 的卡面**，不用自巧 info（自巧可能没有基础信息）。
- 使用 `ContentScale.Fit`，保证整张卡面可见；空 URL 时显示灰底占位，下载角标隐藏/禁用。
- 卡面下方与基础信息卡间距 16dp。

**下载角标**：

- 视觉：**28dp 圆形**，`surface` 底 + 1dp `outline` 边框，`Icons.Outlined.Download` 16dp，tint `onSurfaceVariant`；位于卡面右下角，向内缩进 8dp。
- 交互：外层 **48dp 触控区**（与技能图标角标同思路），点击/无障碍聚焦都命中；`contentDescription = 下载卡面：<卡名>`。
- 视觉语言对齐 `CardSkillCard` 的技能图标角标（20dp 圆 + 1dp outline + Download），只是按卡面尺寸放大到 28dp。
- **事件完全一致**：点击调用 `openDownload(coverDialog)`；`coverDialog = CardDownloads.coverDialog(detail.info)` 在 `CardDetailContent` 层只创建一次，两页共用同一个 lambda 和同一个对话框状态。
- 旧的整行「下载」按钮和 `CoverTab` 一起删除；页面底部不再出现下载按钮。

**`CardBasicInfoHeader` 调整**：

- 删除左侧 88 × 151 缩略图，避免同页出现两张卡图；卡面统一由 `CardFaceHeader` 承担。
- 改为全宽 `OutlinedCard` + `Column`：卡名 → 徽章 FlowRow → chips FlowRow；16dp 内边距，卡名 `titleMedium`，徽章/chips 间距 6dp。
- 这样标准页和自巧页的头部结构完全一致，只是数据不同。

### 3.5 基础信息与技能列表

**标准页**：

- `CardBasicInfoHeader(info = detail.info, isAction = detail.isAction)`；
- 角色：生命 / 充能徽章；行动牌：类型 / 花费徽章；
- 技能 / 效果内容与现有 `DetailTab` 一致。

**自行巧局页（角色）**：

- `CardBasicInfoHeader(info = detail.autoChess.info, fallbackName = detail.info.name, extraChips = 标准身份 chips, emptyHint = 无 info 时的提示, isAction = false)`；
- 有 info：徽章顺序 **生命 → 攻击力 → 充能**；攻击力从 `attr["攻击"]` 读整数，新增三语文案 `攻击力 %1$d`。
- 属性 chips：自巧 info 通常没有元素/武器/阵营；从标准 info **继承身份 chips** 后去重。
- `chipTexts()` 增加跳过「攻击」，避免「攻击力 2」徽章 + 「2」chip 双份。
- 5 张无第二套基础信息（赛索斯等）：显示卡名 + 继承 chips + 一行弱化说明「该模式暂无基础信息」；**不复用标准生命/充能**，不显示数值徽章。
- 莱依拉：按官方原样生命 15、充能 2，不显示攻击徽章；不臆造。
- 技能列表渲染 `autoChess.skills`；费用沿用 `costsFor()`，life=0 自然不产元素骰徽章；空列表走「暂无技能数据」。

**自行巧局页（行动牌，已拍板同批做）**：

- 基础信息沿用标准 info（行动牌只有一套），不显示「该模式暂无基础信息」；
- 只替换效果卡为 `autoChess.effect`；卡面仍用标准 info；
- 29 张无 h1 的行动牌：`autoChess == null`，不显示自行巧局页签，也不创建 pager。

**页内滚动**：

- `standardListState` / `autoListState` 提升到 `CardDetailContent`，由两个模式页共用同一组状态；切换页签不丢滚动位置。
- 卡面头部随列表滚动，不做折叠/吸顶；避免与顶部 TabRow 争手势。

### 3.6 顶栏、翻页与 Tab 记忆

**顶栏**：

- `TabRow` 位于现有 TopAppBar 下方、Pager 上方；不新增第二层标题栏。
- 复用现有 `DetailTabs` 的 `TabRow` + `SecondaryIndicator` 连续插值实现（与图鉴 / 排行 / 统计同构），高 48dp。
- 标题：
  - 标准页：`标准`（`cover_tab_standard`）
  - 自巧页：`自行巧局`（`cover_tab_auto`）
- 仅 `detail.autoChess != null` 时渲染；只有标准页时整条 TabRow 不出现。

**Pager 与初始页**：

- `CardDetailScreen` 的加载 / 错误态不创建 pager；进入 `Content` 后才创建，确保页数已知。
- `hasAuto = detail.autoChess != null`；**没有自巧数据时根本不创建 `HorizontalPager`**，只渲染标准 `ModePage`。
- 有自巧数据时才创建 2 页 pager，`pageCount = 2`。
- `resolveInitialPage(requested, hasAuto, remembered)`：
  - `requested == 1 && hasAuto` → 1（图鉴含「自行巧局」筛选，强制优先自巧页）；
  - `requested == 0` → 0（图鉴不含自巧筛选，强制优先标准页）；
  - `remembered == 1 && hasAuto` → 1（本次启动用户最后停在自巧页，其他入口沿用记忆）；
  - 其他（-1 且无记忆、1 但无自巧、记忆为 0/空）→ 0。
- 初始页在 `rememberPagerState` 创建时确定，**不做「先 0 后 LaunchedEffect 跳 1」**，避免首帧闪标准页。
- 左右滑动与点击页签都走现有 `animateScrollToPage`；不引入新的手势。

**Tab 记忆**：

- `CardDetailTabMemory` 继续保存本次启动最后停留页，但索引语义改为 **0 = 标准，1 = 自行巧局**。
- 图鉴带自行巧局筛选：导航显式 `initial_tab=1`，落自巧页；该页 settle 后照常写入记忆。
- 图鉴不含自行巧局筛选：导航显式 `initial_tab=0`，即使上次停在自巧页也先落标准页；settle 后写 0。
- 其他入口（统计 / 玩家弹窗 / 卡组详情 / 组牌器）：`initial_tab=-1`，由 `resolveInitialPage` 读本次启动记忆；冷启动无记忆 → 标准页。
- 没有自巧数据的卡：始终写 0，不会留下不可达的 1。

### 3.7 图鉴联动与路由

- `ROUTE_CARD_DETAIL` **继续使用现有 `initial_tab`**，不新增 `initial_mode`；`0 = 标准，1 = 自行巧局，-1 = 读本次启动记忆`。
- `cardDetailRoute(contentId, initialTab = -1)` 保持「只有 ≥0 才拼 query」的规则。
- 图鉴 `WikiPage` 从当前页 `selections` 判定是否含「自行巧局」筛选（兼容中文「自行巧局」/英文「Automatic Artistry」），把 `autoMode` 随卡片点击上抛。
- `CardWikiViewModel.openCard(contentId, autoMode)`，`pendingCardId` 扩成 `pendingOpen(contentId, autoMode)`。
- `GigiNavHost` 图鉴入口：
  - `autoMode == true` → `cardDetailRoute(id, 1)`；
  - `autoMode == false` → `cardDetailRoute(id, 0)`（强制标准页，覆盖上次记忆）；
- 其他入口（统计 / 玩家弹窗 / 卡组详情 / 组牌器）继续 `cardDetailRoute(id)`（`-1`），由详情页读记忆；冷启动无记忆落标准页。
- 若筛选自巧但该卡无自巧数据：`resolveInitialPage` 回退 0，只显示标准页；不 toast、不显示空页签、不创建 pager。

### 3.8 行动牌扩展（已拍板同批做）

- 解析与页面复用同一套 `autoChess` 与双页结构；
- 行动牌自巧只换「效果」文本，基础信息沿用标准；
- 只有 h1 之后有非空 rich_text 时才多一页；29 张无 h1 的行动牌不显示自巧页；
- 图鉴行动牌页的自行巧局筛选同样传 `initial_tab=1`；
- **结论：行动牌与角色牌同批做**，不再另开一轮。

### 3.9 三语文案

| key | 简中 | 繁中 | EN |
|---|---|---|---|
| `cover_tab_standard` | 标准 | 標準 | Standard |
| `cover_tab_auto` | 自行巧局 | 自行巧局 | Automatic Artistry |
| `cover_badge_atk` | 攻击力 %1$d | 攻擊力 %1$d | ATK %1$d |
| `cover_mode_no_info` | 该模式暂无基础信息 | 此模式暫無基礎資訊 | No basic info for this mode |
| `cd_download_card_face` | 下载卡面：%1$s | 下載卡面：%1$s | Download card face: %1$s |

- `cover_tab_skills` / `cover_tab_effect` 继续作为页内章节标题，不删。
- `cover_tab_cover` 随卡面页删除，不再使用。
- 旧的 `cover_mode_standard` / `cover_mode_auto` 不再需要（页签用 `cover_tab_*`）。
- 更新记录相关文案全部不做。

### 3.10 下载与缓存

- 卡面下载：两页的卡面角标都调用同一个 `CardDownloads.coverDialog(detail.info)`，走现有 `MediaDownloadDialog` 和 `CardDetailViewModel.download()`；保存逻辑、权限申请、成功/失败 toast 与旧卡面页**完全一致**。
- 技能图标下载：`CardDetailViewModel.download()` 的技能名反查改为**跨模式**——在 `detail.skills + detail.autoChess.skills` 里按 `iconUrl` 查；实测两模式图标 URL 不同批次，不会互相覆盖，任一命中即可。
- `CardDetailCache` 仍按 `contentId + lang` 缓存整个 `CardDetail`；双模式不增加请求，缓存结构不变。
- 不新增更新记录请求；详情页仍然只有一条 `entry_page` 请求。

---

## 4. 边界与回退

| 场景 | 行为 |
|---|---|
| 卡有第二套技能，但全是「默认标题」占位（凯亚/迪奥娜等 63 张） | 不建自巧，不显示自行巧局页签 |
| 卡没有第二套技能模块（25 张） | 同上 |
| 卡有自巧技能、没有第二套基础信息（5 张） | 显示自行巧局页；头部只留卡名/继承 chips + 「该模式暂无基础信息」 |
| 莱依拉第二套基础信息无攻击 | 自巧头部显示生命 15、充能 2，无攻击徽章 |
| 行动牌无 h1（29/109 样本） | 不建自巧，不显示自行巧局页签 |
| 行动牌未带标签、但有 h1（赌徒的耳环 / 异想零落的圆舞） | 按数据建自巧（标签不作为判据） |
| 从图鉴带自巧筛选进入，但该卡无自巧 | 单页标准；不 toast、不显示空页签、不创建 pager |
| 图鉴不带自巧筛选 | 显式 `initial_tab=0`，即使上次停在自巧页也先落标准页 |
| 非图鉴入口（组牌器 / 统计 / 玩家弹窗 / 卡组详情） | `initial_tab=-1`，读本次启动记忆；冷启动无记忆→标准；有自巧才显示页签 |
| 组牌器首次进入 / 之后进入 | 冷启动后首次标准；之后按本次启动最后停留页（`CardDetailTabMemory`） |
| 用户在自巧页退出，再从组牌器进另一张卡 | 若该卡有自巧，按记忆打开自巧；无自巧则标准并写回 0 |
| 卡面无图 / `coverDialog == null` | 灰底占位；下载角标隐藏或禁用，不打开空对话框 |
| 同一张卡两页的卡面下载 | 共用同一个 `coverDialog` 和 `onDownload`，不产生两个对话框状态 |
| 自巧技能 life=0 | `costsFor()` 不产元素骰徽章，只保留充能（若有） |
| 自巧元素 Unknown | 回退标准模式元素，正文关键词仍按元素着色 |
| 官方未来改成三套模块 | 只识别前两套；第三套忽略（测试锁定） |
| 更新记录 | 不显示；官方只能看到日期/编辑者/改动模块，看不到具体历史内容 |

---

## 5. 影响面清单

| 文件 | 改动 |
|---|---|
| `domain/CardDetailParser.kt` | 新增 `CardModeDetail`、`CardDetail.autoChess`；模块成组；角色/行动两套自巧解析；攻击值读取；元素回退 |
| `ui/screens/carddetail/CardDetailScreen.kt` | **删除 `CoverTab` 与卡面页签**；加载/错误/内容分层；`Content` 内按 `autoChess` 动态创建 1/2 页 pager；顶部标准/自行巧局页签；每页卡面 + 信息 + 技能；共用卡面下载对话框；每模式独立 `LazyListState` |
| `ui/screens/carddetail/CardFaceHeader.kt` | 新增卡面头部：168dp 7:12 卡面 + 右下 28dp 下载角标 + 48dp 触控区 |
| `ui/screens/carddetail/CardBasicInfoHeader.kt` | 删除 88×151 缩略图；改为全宽卡名/徽章/chips；新增 `info: CardBasicInfo?` + `fallbackName` / `extraChips` / `emptyHint`，支持「该模式暂无基础信息」；新增攻击力徽章；`chipTexts` 跳过攻击 |
| `ui/screens/carddetail/CardDetailTabMemory.kt` | 索引语义改为 0=标准、1=自行巧局；注释与 v68 闸门同步 |
| `ui/navigation/GigiNavHost.kt` | 图鉴自巧筛选带 `initial_tab=1`、非自巧带 `0`；其他入口 `-1` 读本次启动记忆；不新增 `initial_mode` |
| `ui/screens/cardwiki/CardWikiRoute.kt` | `onOpenCard(id, autoMode)`；筛选判定；中文/英文自巧标签兼容 |
| `ui/screens/cardwiki/CardWikiViewModel.kt` | `openCard(contentId, autoMode)`；`pendingOpen` |
| `res/values{,-en,-zh-rTW}/strings.xml` | 新增 5 条文案 ×3；删除 `cover_tab_cover`；旧 `cover_mode_standard/auto` 不需要 |
| 测试 | `CardDetailParserTest` 扩充；`CardDetailEntryGateTest` 调整路由/记忆闸门；新增页面解析/入口纯函数测试 |

不改：详情 `entry_page` 请求与 `CardDetailCache` 结构；技能图标下载链路；Tab 指示器几何；组牌器其他逻辑；更新记录不接入。

---

## 6. 测试计划

### 6.1 Fixtures（真实接口裁剪，放 `app/src/test/resources/carddetail/`）

| fixture | 覆盖点 | 期望 |
|---|---|---|
| 卡维 501424 | 双模式 + 第二套基础信息 | 标准 3 技能；自巧 3 技能；自巧 life=8、攻击=2、充能=2；element 回退草 |
| 凯亚 5375 | 占位块 | `autoChess == null` |
| 赛索斯 505320 | 有自巧技能、无第二套基础信息 | `autoChess != null`、`autoChess.info == null`、3 技能 |
| 莱依拉 500457 | 自巧基础信息无攻击 | info.life=15、攻击徽章数据为空、element=冰 |
| 失冕的宝冠 505682 | 行动牌双效果 | 标准效果含「伤害+1」；自巧效果含「攻击力+1」；两者不同 |
| 立本 5455 | h1 后效果不含攻击力 | 自巧效果非空且与标准不同 |
| 运筹帷幄 5481 | 单效果行动牌 | `autoChess == null` |
| 元素共鸣：交织之冰 5377 | h1 后 `强力支援` 非空 | `autoChess != null` |
| 海乱鬼·炎威 5584 | 第二个技能块为空 list | `autoChess == null` |
| 赌徒的耳环 5424 | 未标记但有 h1 | `autoChess != null` |

### 6.2 单元测试

- `CardDetailParserTest`：标准字段全部保持原断言；新增「第二块成为 autoChess，不混入标准」「占位不建自巧」「5 张缺 info2」「攻击值解析」「行动牌 h1 规则」「空自巧段不建」；原「重复卡牌技能模块只取第一个」改名为「第二块作为自巧变体，不混入标准」并补 `autoChess` 断言。
- 新增 `CardDetailPageTest`（纯函数）：
  - `pageCount(hasAuto)`：true → 2，false → 1；
  - `resolveInitialPage(requested, hasAuto, remembered)`：`1 + hasAuto` → 1；`0` → 0；`-1 + remembered=1 + hasAuto` → 1；`-1 + remembered=null/0` → 0；`1 + !hasAuto` → 0；
  - `isAutoModeSelection(selections)`：中文「自行巧局」/英文「Automatic Artistry」→ true，`""`/其他 → false；
  - `cardDetailRoute(id, tab)`：无参数不拼 query、`tab=1` 拼 `?initial_tab=1`、`tab=0` 拼 `?initial_tab=0`。
- `CardDetailEntryGateTest`：
  - 保留 v68 的组牌器记忆闸门，但改为 `-1` 入口由详情页读记忆，不再写死 `?: 1`；
  - 更新「其他入口不许带 initialTab」为「图鉴仅自巧筛选带 1、非自巧带 0；其他入口 -1」；
  - 新增「详情页无 `CoverTab` / 无 `cover_tab_cover`」「无自巧数据不创建 Pager/TabRow」「无自巧单页不覆盖 `CardDetailTabMemory`」「标准页与自巧页复用同一个 `ModePage` / `CardFaceHeader` 调用点，且共用 `onDownloadCover`」「卡面角标与旧卡面页使用同一个 `CardDownloads.coverDialog`」源码闸门。
- `CardDetailCacheTest`：默认参数下不改。
- 三语 key 对齐由现有 `LocaleStringsTest` 自动覆盖。

### 6.3 K30 真机验收（已执行，2026-12-08）

设备：Redmi K30（`2162f16c`，1080×2400，Android 11）。安装包：`app-debug.apk`（25,935,273 B，SHA-256 `B7D1A29FCC1CA34E9E5283107CCC0A37BF88848906D270066C4B4B865266B563`）。

| # | 验收项 | 结果 | 证据 |
|---|---|---|---|
| 1 | 图鉴 → 角色牌 → 特殊模式「自行巧局」→ 赛索斯 | **通过**。直接落自行巧局页；双页签存在且「自行巧局」选中；卡面右下下载角标可见；头部显示「该模式暂无基础信息」；技能区显示自巧技能。 | `v69-final-01-sethos-auto.png` |
| 2 | 切换「标准 / 自行巧局」 | **通过**。点击标准页显示生命 10 / 充能 4 与标准技能；再切回自巧页正常。修复后紫色指示条随选中页落到右半。 | `v69-53b-cold-standard.png`、`v69-final-01-sethos-auto.png` |
| 3 | 卡面下载角标 | **通过**。点击弹出「下载卡面」对话框，与旧卡面页一致；两页共用同一 `onDownloadCover` 与 `coverDialog`，源码闸门锁定。 | `v69-30-download-dialog.png` |
| 4 | 自巧技能图标下载 | **通过**。赛索斯自巧技能「王家苇箭术」图标可弹出「下载图标」对话框；文件名走跨模式反查。 | `v69-34-skill-download-dialog.png` |
| 5 | 图鉴 → 行动牌 → 自行巧局 → 失冕的宝冠 | **通过**。双页签存在且选中自巧；自巧效果为「攻击力+1 / 触发燃烧后攻击力+1」。 | `v69-final-02-crown-auto.png` |
| 6 | 无自巧数据的卡不显示页签 | **通过**。法尔伽、叶洛亚、行动牌升华赞歌均为单页，无 TabRow、无空页签，页面不可切换。 | `v69-final-03-varuna-single.png`、`v69-37-yeluoya.png`、`v69-36-yeluoya-standard.png` |
| 7 | 初始页优先级 | **通过（单测）**。图鉴自巧 `1` + 有自巧 → 自巧；图鉴非自巧 `0` → 标准；其他入口 `-1` → 本次启动记忆，冷启动标准；无自巧永远标准。 | `CardDetailPageTest` / `CardDetailEntryGateTest` |
| 8 | 本次启动记忆（设备） | **通过**。冷启动从统计打开赛索斯 → 标准页；切到自行巧局后退出，打开无页签的玛拉妮，再打开赛索斯 → 仍落自行巧局。无自巧单页不再写记忆，避免覆盖用户上一次页选择。 | `v69-53b-cold-standard.png`、`v69-54-mara-single.png`、`v69-55-memory-after-single.png` |
| 9 | 构建回归 | **通过**。`testDebugUnitTest` 106 个 suite / 1032 项，0 失败 0 跳过；`lintDebug` 通过；`assembleDebug` 通过。 | Gradle 输出 |

**施工中修正**：无自巧单页原先会 `remember(0)`，导致用户看过一张无页签卡后，再进有自巧卡被强制拉回标准页。已改为单页不写记忆，由 `CardDetailEntryGateTest` 反向闸门锁定，并在 K30 用「赛索斯 → 玛拉妮 → 赛索斯」验证。

---

## 7. 风险

| 风险 | 影响 | 缓解 |
|---|---|---|
| 官方模块顺序变化 | 自巧被误配/丢失 | 只按「第二个同名块」取；占位块/空 list 双重校验；fixture 锁定 |
| 官网把 h1 文案改掉 | 行动牌自巧消失 | 标准效果不受影响；h1 正则集中一处，便于改；测试覆盖 |
| 5 张缺第二套基础信息 | 自巧头部信息少 | 明确提示，不复用标准数值 |
| 莱依拉数据异常 | 生命 15 看起来怪 | 按官方原样展示；不臆造 |
| 行动牌 h1 后被误判为无自巧 | 自巧页缺失 | 按 h1 后第一个非空 rich_text 取（不限模块名）；fixture 锁死立本 / 老章 / 5377 / 失冕的宝冠 |
| 标签与数据不一致 | 误判 | 一律按数据，不按标签 |
| 移除卡面页后卡面存在感下降 | 视觉体验 | 每页顶部 168dp 卡面头部；K30 目视确认，必要时降到 144dp |
| 卡面头部 + 基础信息把技能推到首屏以下 | 首屏信息密度 | 卡面 168dp、信息卡紧凑布局；技能页允许滚动；K30 检查首屏至少露出第一张技能卡 |
| 两页重复加载同一张卡面 | 内存/闪烁 | 同一 URL 走 Coil 内存缓存；`CardFaceHeader` 无状态复用 |
| 删除缩略图后基础信息卡变形 | 布局回归 | 全宽 Column + FlowRow；K30 检查长卡名、13 阵营 chips |
| 动态 pager 初始页闪 0 | 图鉴自巧进入时先显示标准 | pager 在 `Content` 内按 `resolveInitialPage` 一次创建；禁止 `LaunchedEffect` 跳页 |
| 卡面下载事件与旧页不一致 | 用户感知回归 | 两页共用 `coverDialog` + `onDownload`；K30 单页点击 + 源码闸门锁定共用调用点 |
| Tab 记忆索引变化 | 组牌器打开错页 | `-1` 入口由 `resolveInitialPage(requested, hasAuto, remembered)` 读记忆；无自巧页不写记忆；K30 验证冷启动标准与切页后保持 |
| 行动牌 h1 后误取到非效果模块 | 自巧效果错位 | 只取 h1 后第一个非空 rich_text 作为效果；fixture 锁死立本/失冕的宝冠/空段样本 |

---

## 8. 拍板结果（已冻结）

| # | 决策 | 结论 |
|---|---|---|
| **Q2** | 行动牌是否同批做自行巧局页？ | **同批做**。行动牌与角色牌一样移除卡面页；标准 / 自行巧局双页；基础信息沿用标准；h1 后无非空效果则不建自巧页。 |
| **Q3** | 5 张无第二套基础信息的角色，自巧页头部怎么显示？ | **有自巧技能就显示页；头部用卡名 + 继承身份 chips + 「该模式暂无基础信息」**，不复用标准生命/充能。**完全没有自巧数据**（无第二套技能/效果）时隐藏页签、单页锁定。 |

**补充拍板（本轮新增）**：

| 事项 | 结论 |
|---|---|
| 无自巧数据 | 隐藏「自行巧局」页签；不创建 pager，下方页面不可切换 |
| 初始页优先级 | 图鉴筛选含自行巧局 → 自巧页（`1`）；图鉴不含 → 标准页（`0`）；其他入口 → 读本次启动记忆，冷启动无记忆 → 标准页 |
| 本次启动记忆 | `CardDetailTabMemory` 0=标准、1=自行巧局；用户切页 settle 后写入；无自巧单页不写记忆，避免覆盖上一次选择 |
| 卡面页 | 角色牌、行动牌全部移除；两页共用 `CardFaceHeader` + 旧卡面下载事件 |
| 更新记录 | 官方只能看到日期/编辑者/改动模块，看不到历史版本具体内容；整块不做，说明文本一起取消 |

**已移除 / 已关闭的决策点**：

| 原问题 | 处理 |
|---|---|
| Q1 图鉴自巧筛选落哪一页 | 已无卡面页；图鉴自巧直接 `initial_tab=1`，非自巧 `initial_tab=0` |
| Q4 是否做模式记忆 | 做；0=标准、1=自行巧局；其他入口 `-1` 读记忆 |
| Q5 筛选自巧但无数据 | 无自巧数据就没有自行巧局页签，回退标准页，不 toast、不创建 pager |
| Q6 更新记录口径 | 官方接口无法查看历史版本具体内容；按本轮要求不做 |
| Q7 是否显示编辑者 | 更新记录整体不做，问题消失 |

---

## 9. 附录

### 9.1 本地样本与脚本

`D:\AndroidStudioProjects\GIGI\.task\research\v69\`

- `wiki-list.json`：231 频道全量列表（593 KB）
- `role-<id>.json` ×150：角色牌详情
- `act-<id>.json` ×109：79 张带标签 + 30 张随机未标记行动牌
- `mon-<id>.json` ×61：魔物牌详情（本轮补抓，验证无自巧误判）
- `entry-<id>.json`：卡维/凯亚/迪奥娜/神里绫华/嘉明/水形幻人/赛索斯/克洛琳德/霜役人/失冕的宝冠/运筹帷幄/立本/赌徒的耳环 等定点样本
- `role-structure.csv` / `all-role-structure.csv`：角色牌结构统计
- `action-effects.csv`：行动牌效果段统计
- `role-ids.txt` / `act-ids.txt`：标签集合
- `history-501424.json` / `history-5373.json` / `history-505682.json` / `history-role-all.csv`：更新记录取证样本（仅用于证明「看不到具体历史内容」，不参与 UI 设计）
- `js-upgrade-records.js`：官方 Wiki「更新记录」前端 chunk（24,246 B，用于核对表头、分页参数与格式化口径）

### 9.2 交付与验收截图（K30，2026-12-08）

最终交付 3 张（`.task/evidence/v69/`）：

- `v69-final-01-sethos-auto.png`：图鉴「自行巧局」筛选 → 赛索斯详情，直接落自行巧局页，双页签 + 卡面下载角标 + 「该模式暂无基础信息」。
- `v69-final-02-crown-auto.png`：行动牌「自行巧局」筛选 → 失冕的宝冠展示自巧效果「攻击力+1」。
- `v69-final-03-varuna-single.png`：图鉴角色牌非自巧筛选 → 法尔伽无 TabRow、标准单页。

补充验收图：

- `v69-13-tap-standard.png`：赛索斯标准页（生命 10 / 充能 4）。
- `v69-30-download-dialog.png`：卡面右下角标弹出的「下载卡面」对话框。
- `v69-34-skill-download-dialog.png`：自巧技能图标弹出的「下载图标」对话框。
- `v69-36-yeluoya-standard.png`：行动牌升华赞歌无页签单页。
- `v69-37-yeluoya.png`：角色牌叶洛亚无页签单页。
- `v69-53b-cold-standard.png`：冷启动从统计进入赛索斯，落标准页。
- `v69-54-mara-single.png`：中途打开无页签的玛拉妮，单页且不可切换。
- `v69-55-memory-after-single.png`：再打开赛索斯，仍按本次启动记忆落自行巧局页。

历史现状图（2.4 节引用）：`ui-5.png`（自行巧局筛选结果）、`ui-9.png`（旧卡面页）、`ui-10.png`（旧技能页仅标准 4 技能）。

### 9.3 复现口径

- 角色牌自巧：`modules` 中第 2 个 `卡牌技能`，存在 `tab_name` 非空且非「默认标题」的技能。
- 行动牌自巧：存在正文匹配 `<h1[^>]*>\s*自行巧局\s*</h1>`（英文 `Automatic Artistry`）的模块；取其后**第一个非空 `rich_text`**，不限模块名（可为 `效果描述`、`强力支援` 等）；与标准效果相同则不建自巧页。
- 标签只用于图鉴筛选，不参与详情判定。
- 更新记录：`entry_page/history?entry_page_id=<id>&page_num=1&page_size=20`；官方页面为 `baike.mihoyo.com/ys/obc/content/<id>/upgrade-records`；该接口无历史正文/diff，故不接入。

---

## 10. v70 增量（2026-12-09）

### 10.1 卡面主体点击下载（已施工、已烟测）

- 范围：`CardFaceHeader` 的外层卡面 `Box` 增加 `clip(MaterialTheme.shapes.medium)` + 条件 `clickable`；点击主体与右下角下载角标共用同一个 `onDownload`。
- 语义：主体 `onClickLabel = cd_download_card_face`，右下角标仍保留独立 48dp 触控区与 `contentDescription`，两者不争抢点击。
- 源码闸门：`CardDetailEntryGateTest` 要求 `CardFaceHeader.kt` 中 `.clickable(onClick = { onDownload?.invoke() })` 恰好出现 **2 次**（主体 + 角标），且主体带 `onClickLabel`。
- 构建：`testDebugUnitTest`、`lintDebug`、`assembleDebug` 通过；APK 25,935,273 B，SHA-256 `98519FE82AFC1EF7B24A7A167E16D11E072413DB184A67C2A19B6CAB48439DBA`。
- K30 烟测：图鉴 → 角色牌 → 法尔伽详情，点卡面主体与点右下角标均弹出同一个「下载卡面」对话框（`v70-04-body-dialog.png` / `v70-05-icon-dialog.png`）。

### 10.2 胜冠之试「角色荣誉」数据格式（已取样，2026-12-09）

**样本**：K30 当前登录账号的「26年10月上」旬（`schedule id=87`）`win_cnt=5`，`honor_character` 返回 3 条；同账号其余 8 个旬均为 `[]`。原始响应：`.task/evidence/v70/honor-probe/record-87.json`。

已确认接口与调用方式：

| 用途 | 接口 | 鉴权 / 参数 |
|---|---|---|
| 旬列表 | `gcg/challenge/schedule` | Cookie only；`server` + `role_id` |
| 单旬战绩 | `gcg/challenge/record` | Cookie only；`server` + `role_id` + `schedule_id` |

**元素 schema**（`honor_character[]`）：

| 字段 | 类型 | 含义 | 备注 |
|---|---|---|---|
| `id` | Int | 角色牌 ID | 与 `deck_list[].deck.avatar_cards[].id` 完全一致 |
| `name` | String | 角色名 | 与同一副牌的 `avatar_cards[].name` 一致 |
| `card_face` | String | 卡面图 URL | 与 `avatar_cards[].image` 一致 |
| `card_icon` | String | 角色图标 URL | 与 `avatar_cards[].icon` 一致 |
| `kill_cnt` | Int | 击破数 | 可为 0；不要因 0 隐藏角色 |
| `max_damage` | Int | 最强一击 | 单次最高伤害 |
| `damage_value` | Int | 造成伤害（总伤） | 角色维度累计 |
| `hurt_value` | Int | 承受伤害（总承伤） | 角色维度累计 |
| `hornor_cnt` | Int | 胜冠牌次数 | 官方拼写就是 `hornor`，不是 `honor`，反序列化必须照抄 |

**本次 5 胜样本的 3 条数据**：

| 角色 | id | kill_cnt | max_damage | damage_value | hurt_value | hornor_cnt |
|---|---:|---:|---:|---:|---:|---:|
| 玛薇卡 | 1315 | 0 | 3 | 33 | 7 | 2 |
| 丽莎 | 1409 | 5 | 8 | 51 | 36 | 1 |
| 夏沃蕾 | 1313 | 1 | 3 | 11 | 15 | 1 |

精简样本（只保留 `honor_character`）：`.task/evidence/v70/honor-probe/honor-character-87.json`；同目录 CSV 可直接查看/比对。

单条原始 JSON（丽莎，URL 保留完整）：

```json
{
  "id": 1409,
  "card_face": "https://act-webstatic.mihoyo.com/hk4e/e20200928calculate/item_icon/67c7f6fc/73baa5a79c03aeede2067163a149c6d6.png?x-resource-process=image/resize,m_fixed,h_275,w_160",
  "card_icon": "https://act-webstatic.mihoyo.com/hk4e/e20200928calculate/item_icon/67c7f716/eb92bc78cae5afece11956d43e724b53.png",
  "kill_cnt": 5,
  "max_damage": 8,
  "damage_value": 51,
  "hurt_value": 36,
  "hornor_cnt": 1,
  "name": "丽莎"
}
```

**结构结论**：

- `honor_character` 是数组，元素顺序与「5 胜那副牌」的 `deck.avatar_cards` 顺序一致；本次 3 条正好对应 `deck_list[0].win_cnt=5` 的玛薇卡 / 丽莎 / 夏沃蕾。
- `honor_character` 为空数组是正常状态：非 5 胜旬、无荣誉记录、或旧旬均可能为空；UI 必须整块隐藏，不能显示空卡片。
- `hornor_cnt` 不是队伍胜场：本次 3 人合计 4，而队伍 `win_cnt=5`，说明它是角色维度的累计次数，不能拿 `win_cnt` 顶替。
- `id`、`card_face`、`card_icon` 与 `deck_list[].deck.avatar_cards[]` 同名属性逐字一致，详情跳转可优先用 `id` / `name` 关联本地角色牌索引，图片直接用 `card_face` / `card_icon`。
- `GcgChallengeRecordData.honorCharacter` 已收敛为 `List<GcgHonorCharacter>?`；九个字段全部可空，单条缺字段按 `null` 降级，不影响单旬战绩主体。

**拍板与施工（2026-12-09，已批准、已施工、K30 已验收）**：

- **位置**：放在「胜场 N」文本之后、「战绩牌组」之前；标题「角色荣誉」复用 `MySectionTitle`。
- **空态**：`record?.honorCharacter.orEmpty()` 为空时整块不渲染，不出现空标题、空卡片；非 5 胜旬与无荣誉旬均走此路径。
- **单卡布局**：左侧 72dp 宽 `card_face`（7:12，失败/空串回退 `card_icon`），右侧角色名 + 5 行指标。指标顺序固定为「击破数 / 最强一击 / 造成伤害 / 承受伤害 / 胜冠牌次数」，数值右对齐；`kill_cnt=0` 照常显示 `0`，不隐藏角色。
- **点击**：整张荣誉卡 `clickable`，语义 `onClickLabel = card_detail_title`；点击卡面或指标区均触发同一回调。`honor.id` 是游戏内角色牌 ID，不能直接当 Wiki `entry_page_id`，因此按 `honor.name` 走现有 `MyViewModel.requestOpenCard(name)` → `wikiCardIndex` → `pendingCardContentId` → `onOpenCard(contentId)`；索引未就绪时 VM 暂存牌名，加载完成后补发。
- **路由**：`GigiNavHost` 的 `ROUTE_MY_CHALLENGE` 传入 `onOpenCard = { navController.navigate(cardDetailRoute(it)) }`，即「其他入口」口径：`initial_tab=-1`，按本次启动详情页记忆，冷启动标准页。
- **返回保持**：`selectedIndex` / `lastUid` 从普通 `remember` 改为 `rememberSaveable`。否则进详情压栈会销毁页面组合，返回后被拉回最新旬；本轮 K30 已验证「10月上 → 丽莎详情 → 返回」仍停在 10月上。
- **数据模型**：`GcgHonorCharacter` 九个字段全部可空，`hornor_cnt` 按官方拼写保留；`honorCharacter` 从 `List<JsonElement>?` 收敛为 `List<GcgHonorCharacter>?`，单条缺字段不会拖垮整旬战绩。
- **代码点**：`ApiModels.kt`、`MyChallengePage.kt`（`ChallengeBody` / `HonorCharacterRow` / `HonorMetric`）、`GigiNavHost.kt`、三语 `strings.xml`。
- **测试**：`GcgEndpointsUrlTest` 新增真实 5 胜字段解析；`MyChallengeDockTest` 新增空数组隐藏、点击牌名、索引预装、`rememberSaveable` 源码闸门。

**K30 验收（2026-12-09）**：

| # | 验收项 | 结果 | 证据 |
|---|---|---|---|
| 1 | 26年10月上（`schedule_id=87`，5 胜） | **通过**。胜场 5 下方直接出现「角色荣誉」，玛薇卡 / 丽莎 / 夏沃蕾 三条，卡面与 5 项指标和接口逐字一致；玛薇卡 `kill_cnt=0` 正常显示。 | `v71-final-01.png` |
| 2 | 滚动查看完整指标与牌组 | **通过**。丽莎、夏沃蕾 5 项指标完整；下方「玛薇卡 / 丽莎 / 夏沃蕾 胜场 5」牌组正常衔接，无重叠、无空块。 | `v71-final-02.png` |
| 3 | 点击角色卡面进详情 | **通过**。点丽莎卡面进入「卡牌详情」，标准页卡面、生命 10、雷元素/法器/蒙德、卡牌技能正常；卡面右下下载角标仍在。 | `v71-final-03.png` |
| 4 | 详情返回保留选中旬 | **通过**。返回后仍为 `2026-10-01 ~ 2026-10-16`、胜场 5、角色荣誉区块。 | `v71-back.png` |
| 5 | 无荣誉旬整块隐藏 | **通过**。26年12月上（胜场 0）仅显示「该旬暂无战绩」，无「角色荣誉」标题与空卡片。 | `v71-challenge.png` |

构建：`testDebugUnitTest` 106 个 suite / 1034 项，0 失败 0 跳过；`lintDebug` 通过；`assembleDebug` 通过。APK 25,938,221 B，SHA-256 `8D46483E3AFACFC67CE7EC8B282DCB0585EA2EB77E8356B3C3E1BE64373214FA`。
