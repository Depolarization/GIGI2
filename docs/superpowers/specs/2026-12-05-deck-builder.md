# 组牌器（卡牌广场官方接口版）设计

日期：2026-12-05
状态：分期计划已获用户批准（2026-12-05）；本文为施工契约，实现与验收都以本文为准
范围：GIGI 新增「组牌器」二级页——选牌、分享码导入 / 生成、卡组图导出

---

## 1. 背景与目标

GIGI 目前没有组牌器：不能选牌、不能解析分享码、也不能生成分享码。米哈游官方牌组工具
（卡牌广场网页 `bbs-lineup-qskp`）的分享码编解码与卡牌数据**全部在服务端**，前端没有本地算法。
本功能直接调用同一套服务端接口，口径与官方工具一致：

- **逻辑参考官方网页**（接口、请求体、校验顺序、剔除规则）；
- **交互参考 gitcg-tool**（卡池 + 底部抽屉、点击循环加牌、满员置灰、聚合 ×N）；
- **视觉沿用 GIGI 现有 Material 3 主题**，不新增色板。

不在范围：本地分享码编解码算法、AI 组牌、牌组库、图片分享（ACTION_SEND 图片 / FileProvider）、发版执行。

## 2. 接口事实（2026-12-05 匿名实测，两轮共 76 次请求，全部直连成功）

基址 `https://api-takumi.mihoyo.com/event/cardsquare/`。**不带 Cookie、不需要 DS、不需要任何 `x-rpc-*` 头**，
`User-Agent: okhttp/4.12.0` 即可；响应 `application/json`，支持 gzip。**不做本地化**（`lang=en / en-us / zh-tw` 仍返回中文）。

| 接口 | 方法 | 请求体 / 参数 | 响应 `data` |
|---|---|---|---|
| `common_conf` | GET | 无 | `role_element[7]`、`action_type[3]`、`action_tag[10]`、`action_cost[8]`，元素形如 `{id, name}` |
| `roles` | GET | 无 | `roles[148]`：`{basic:{item_id,name,icon,icon_small,wiki_url:"",max_cnt}, element, hp, skill_cost}` |
| `actions` | POST | `{"cost_id":null,"tag_id":null,"type_id":null,"role_ids":[…]}`（空字段可省略） | `actions[…]`：`{basic:{…}, card_tag:[5], skill_element, skill_value, skill_element2, skill_value2, energy_cost, card_type}` |
| `decode_card_code` | POST | `{"code":"<68 字符>"}` | `{role_cards:[角色对象], action_cards:[行动牌对象，含重复], has_filter, filter_type}` |
| `encode_card_code` | POST | `{"action_cards":[id…30], "role_cards":[id…3]}` | `{code}` |

### 2.1 `actions` 的服务端过滤（决定获取策略）

- `role_ids: []` → 307 张通用牌；`role_ids: [甘雨]` → 多 1 张甘雨天赋；`[甘雨, 迪奥娜]`（双冰）→ 再多 2 张冰元素共鸣；
  `[甘雨, 迪卢克]` → 不出现共鸣。全部 148 个角色 → 489 张。
- 天赋牌记录 `card_tag: ["6","2"]`，**没有任何字段指明属于哪个角色**；共鸣牌 `card_tag: ["105", …]`。
  ⇒ **天赋 / 共鸣的合法性只能由服务端判定**。
- **策略（与官方网页一致）**：按「当前已选角色组合」请求 `actions`，缓存键 = 排序去重后的角色 id 串。
  角色每变一次发一次请求；拿不到该组合的缓存时行动牌池只能显示错误态 + 重试。

### 2.2 本地筛选规则（已用服务端 21 组筛选结果逐一验证）

| `common_conf` 筛选 id | 本地判定 |
|---|---|
| 标签 1 武器 / 2 圣遗物 / 4 料理 / 5 道具 / 6 伙伴 / 7 场地 / 10 秘传 | `card_tag[0]` 依次为 `"3"` / `"4"` / `"101"` / `"102"` / `"103"` / `"104"` / `"7"` |
| 标签 3 天赋 / 8 元素共鸣 | `card_tag[0]` 为 `"6"` / `"105"`（仅在有对应角色时由服务端返回） |
| 标签 9 其他标签 | `card_tag[0]` 为其余任何值（实测 `11`、`708`、`409`、`2`、空串） |
| 类型 2 装备牌 / 5 事件牌 / 6 支援牌 | `card_type` 同值 |
| 花费 1–6（花费 0–5） | `skill_value + 1`；花费 6 为 id 7；id 8「其他花费」当前无牌 |

多组筛选为 AND。筛选名与卡名接口只给中文 ⇒ **筛选项名由 GIGI 自带三语映射（按 id）**，卡名保持接口原文。

⚠️ **证据覆盖的边界**（静态验收 G5 指出）：21 组真值里 `tag3` / `tag8` / `cost7` / `cost8` 在通用池上都是**空集**（空比对，只能证明「本地也没多出牌」）。
「花费 6 → id 7」「其它花费 → id 8」是由 `action_cost` 的配置名（1–7 = 花费 0–6，8 = 其他花费）外推，不是实测——夹具里最大花费只到 5。
天赋 / 共鸣的真值在带角色的探测里另有 4 张牌（`roleFiltered`）：共鸣两组等值；天赋因两次探测的并集只能断言包含。
⇒ **V58 开放「花费」「天赋」筛选前，必须补测**：带对应角色请求 `actions`，分别用 `cost_id=7`、`cost_id=8`、`tag_id=3` 与本地规则比对。

### 2.3 `decode` 的行为（GIGI 必须本地校验）

- 68 个 `A` → `retcode 0` + **空牌组**（不报错）；随机 68 字符 → 会被解成一堆垃圾牌。⇒ **服务端不做合法性校验。**
- 合法码截成 67 字符 → `retcode -501111`「无法识别，请重新输入」；空串 → `-400005`「参数错误」。
- 只剔除两类：未知 id（**静默**剔除，`has_filter=false`）、与角色不匹配的天赋 / 共鸣（`has_filter=true, filter_type="FT_INVALID_GROUP"`）。
  `FT_INVALID_ITEM` 对应「已剔除失效的卡牌」。**不校验同名牌张数上限**（30 张同名牌原样返回）。
- 返回的 `role_cards / action_cards` 是**完整卡牌对象**（同 `roles` / `actions` 的结构），行动牌含重复。⇒ 导入无需再查目录。

### 2.4 分享码内的顺序（11 份样本全部吻合）

- 行动牌：**id 升序**（重复牌相邻）。乱序 `encode` 后 `decode` 返回的仍是升序。
- 角色：玩家自定的阵容顺序（不是 id 升序）。
- 按原顺序 `encode` 得到的码与原码**逐字相同**。⇒ GIGI 生成前把行动牌按 id 升序排好，角色保持选择顺序。

### 2.5 其它

- 行动牌 `basic.wiki_url` 形如 `https://baike.mihoyo.com/ys/obc/content/5406/detail?…`，其中数字与米游社大百科
  `entry_page_id` **同源**（抽查 3 张，页面名逐字一致）⇒ 可直接跳 GIGI 的 `cardwiki/detail/{content_id}`。
  **角色牌的 `wiki_url` 为空**，只能按名称查图鉴索引兜底。
- 卡图 `basic.icon`：原图 PNG 420×720 约 600KB；追加 `?x-oss-process=image/resize,m_fixed,h_275,w_160`
  → PNG 160×275 约 87KB。⇒ 卡池、抽屉、导出统一用缩略图，共用 Coil 缓存。
- `max_cnt`：2 为常规；1 为秘传（`card_tag[0]=="7"`，当前 15 张）。

## 3. 总体结构与文件归属

新增（包 `com.gigi.tcg`）：

| 文件 | 职责 | 期 |
|---|---|---|
| `data/model/CardsquareModels.kt` | 官方 DTO（全字段可空；放 `data.model` 以命中现有 R8 keep 规则） | V57 |
| `data/api/CardsquareApi.kt` | 端点常量与 URL 拼装 | V57 |
| `data/cache/CardsquareDiskCache.kt` | 目录磁盘缓存（新 DataStore 文件 `cardsquare_cache`） | V57 |
| `data/cache/DeckDraftStore.kt` | 草稿持久化（SharedPreferences，只存 id） | V57 |
| `data/repo/CardsquareTransport.kt` | 传输抽象 + `MihoyoClient` 适配 | V57 |
| `data/repo/CardsquareRepository.kt` | `commonConf / roles / actionCards / decodeCode / encodeCode` + 双层缓存 | V57 |
| `domain/deck/DeckDraft.kt` | 草稿模型 | V57 |
| `domain/deck/DeckRules.kt` | 选牌规则（纯函数） | V57 |
| `domain/deck/DeckImport.kt` | 导入校验（纯函数） | V57 |
| `domain/deck/ShareOrder.kt` | 分享码内行动牌排序 | V57 |
| `domain/deck/DeckPoolFilter.kt` | 卡池本地筛选（纯函数）+ 筛选 id 常量 | V57 |
| `domain/deck/CardsquareLinks.kt` | 缩略图 URL、`wiki_url` 解析 | V57 |
| `ui/screens/deckbuilder/DeckBuilderViewModel.kt` | 状态与事件 | V57 起 |
| `ui/screens/deckbuilder/DeckBuilderRoute.kt` | 页面骨架（`BottomSheetScaffold`） | V57 |
| `ui/screens/deckbuilder/DeckDrawer.kt` | 抽屉：计数行 / 角色槽 / 行动牌聚合 / 操作栏 | V57 |
| `ui/screens/deckbuilder/DeckImportDialog.kt` | 分享码输入对话框 | V57 |
| `ui/screens/deckbuilder/DeckBuilderModel.kt` | 卡牌资料归一（`DeckCard`）、decode → 草稿映射、提示形态；纯函数，JVM 单测直调 | V57 |
| `ui/screens/deckbuilder/DeckBuilderTiles.kt` | 卡面 / 角色空位 / 张数角标小件（卡池与抽屉共用） | V57 |
| `ui/screens/deckbuilder/DeckPool.kt` | 卡池：分段 Tab + 筛选下拉 + 网格 + 卡池 tile | V58 |
| `ui/screens/deckbuilder/DeckExport.kt` | 导出卡组图的动作与在途状态（复用 `buildDeckImageSpec` / `exportDeckImage`） | V59 |

既有文件的最小改动：

- `data/api/MihoyoClient.kt`：公开数据 GET / POST + 免 Cookie 标记；**`get()` 签名与行为不动**。
- `data/ServerApi.kt`、`app/build.gradle.kts`：卡牌广场基址走 `BuildConfig`（项目规则：域名只进 BuildConfig）。
- `di/AppContainer.kt`：挂载仓库与草稿存储。
- `ui/screens/my/MyRoute.kt`：加一个回调参数 + 一行 `EntryRow`。
- `ui/navigation/GigiNavHost.kt`：路由常量、`MY_SUBPAGE_TITLES` 加一行、一个 `composable`。
- 三份 `strings.xml`：前缀 `deckbuilder_`（无障碍描述用 `cd_deckbuilder_`）。

🔴 明确**不碰**：`MyDecksPage.kt`、`MyViewModel.kt`、`CardWikiRoute.kt`（被多处源码闸门测试逐字断言）。
图鉴的筛选下拉、卡片 tile 都是 private，组牌器按工程惯例在新包内自绘，不做跨文件抽取。

## 4. 数据层契约

### 4.1 `MihoyoClient`（V57）

```kotlin
/** 公开数据请求标记（V57）：带此 tag 的请求不注入 Cookie、不读凭据。 */
internal class PublicDataTag

// 公开数据 GET / POST：信封解析与退避重试复用 get() 那一套；请求体为 JSON；永不带 Cookie
suspend inline fun <reified T> getPublic(url: String, serializer: KSerializer<T> = serializer()): T
suspend inline fun <reified T> postPublic(url: String, body: JsonObject, serializer: KSerializer<T> = serializer()): T
```

- `execute()` 加两个默认参数（请求体、是否公开数据）；`requestEnvelope / requestWithBackoff` 透传请求体。
- `cookieInterceptor`：请求带 `PublicDataTag` 时既不调 `credentials.cookieHeader` 也不写 `Cookie` 头。
- `retcode != 0 || data == null` → 抛 `ApiError(API_ERROR_KIND_RETCODE, …, retcode)`，文案兜底同 `get()`。
  唯一有意差异：`retcode == 0` 但 data 缺失时服务端 message 是成功文案（实测 `"OK"`），不透传，按 `接口返回 retcode=0` 兜底（否则用户看到「导入失败：OK」）。判定集中在 `publicDataOrThrow`（非 inline 真身 `getPublicData / postPublicData` 供传输适配器调用；`get()` 签名与行为不动）。

### 4.2 DTO（`data/model/CardsquareModels.kt`）

```kotlin
@Serializable data class CardsquareBasic(item_id, name, icon, icon_small, wiki_url, max_cnt)   // 全可空
@Serializable data class CardsquareRole(basic: CardsquareBasic?, element: Int?, hp: Int?, skill_cost: Int?)
@Serializable data class CardsquareRolesData(roles: List<CardsquareRole>?)
@Serializable data class CardsquareActionCard(basic: CardsquareBasic?, card_tag: List<String>?, skill_element: String?,
    skill_value: Int?, skill_element2: String?, skill_value2: Int?, energy_cost: Int?, card_type: Int?)
@Serializable data class CardsquareActionsData(actions: List<CardsquareActionCard>?)
@Serializable data class CardsquareFilterOption(id: Int?, name: String?)
@Serializable data class CardsquareCommonConfData(role_element, action_type, action_tag, action_cost: List<CardsquareFilterOption>?)
@Serializable data class CardsquareDecodeData(role_cards: List<CardsquareRole>?, action_cards: List<CardsquareActionCard>?, has_filter: Boolean?, filter_type: String?)
@Serializable data class CardsquareEncodeData(code: String?)
```

### 4.3 仓库（`data/repo/CardsquareRepository.kt`）

```kotlin
interface CardsquareTransport {
    suspend fun <T> get(url: String, serializer: KSerializer<T>): T
    suspend fun <T> post(url: String, body: JsonObject, serializer: KSerializer<T>): T
}

class CardsquareRepository(transport, diskCache: CardsquareDiskStore, json: Json, now: () -> Long = System::currentTimeMillis) {
    data class Catalog<T>(val data: T, val stale: Boolean = false)
    suspend fun commonConf(force: Boolean = false): Catalog<CardsquareCommonConfData>
    suspend fun roles(force: Boolean = false): Catalog<CardsquareRolesData>
    suspend fun actionCards(roleIds: Collection<Int>, force: Boolean = false): Catalog<CardsquareActionsData>
    suspend fun decodeCode(code: String): CardsquareDecodeData          // 不缓存
    suspend fun encodeCode(roleIds: List<Int>, actionIds: List<Int>): String   // 不缓存；body 原样保持入参顺序
}
```

缓存策略（目录三件套共用）：**内存 1 小时 → 磁盘 6 小时内直接用 → 否则请求网络并双层回写 →
网络失败回落磁盘上任意年龄的旧数据并标 `stale=true` → 磁盘也没有才抛错**。`force=true` 跳过内存与磁盘。
`CancellationException` 照抛。`actionCards` 的缓存键为 `actionCacheKey(roleIds)`（排序去重后逗号拼接，空为 `none`），
磁盘最多保留 16 条、内存最多 12 条（LRU）。`encodeCode` 在 `retcode==0` 但 `code` 缺失时抛 `ApiError(kind=network)`。

`CardsquareDiskStore { get(key): CardsquareDiskEntry?(rawJson, savedAt); put(key, rawJson); remove(key); keys() }`，
真身 `CardsquareDiskCache`（DataStore Preferences，文件名 `cardsquare_cache`，内容键 `gigi:cardsquare:<key>:data`、
时间键 `gigi:cardsquare:<key>:time`，读写异常按未命中处理）。

### 4.4 草稿存储（`data/cache/DeckDraftStore.kt`）

`DeckDraftStore(context)`：`load(): DeckDraft`、`save(draft: DeckDraft)`、`clear()`。
SharedPreferences 文件 `gigi_deckbuilder`，键 `draft_role_ids` / `draft_action_ids`（整数的英文逗号串）。
只存卡牌 id，不含账户数据；损坏 / 非法内容一律回落空草稿。

## 5. domain 契约（纯 Kotlin，禁止 `import android|androidx`）

```kotlin
// DeckDraft.kt
data class DeckDraft(val roleIds: List<Int> = emptyList(), val actionIds: List<Int> = emptyList())  // actionIds 含重复
data class ActionStack(val id: Int, val count: Int)

// DeckRules.kt
const val DECK_ROLE_LIMIT = 3; const val DECK_ACTION_LIMIT = 30; const val DECK_DEFAULT_MAX_COPIES = 2
fun toggleRole(draft, roleId): DeckDraft           // 已选→移除；未满 3→追加到末尾；已满→不变
fun toggleAction(draft, actionId, maxCount): DeckDraft  // 该牌已达上限→清空该牌；牌组未满 30→+1；已满且未选→不变
fun removeOneAction(draft, actionId): DeckDraft     // 移除一张
fun removeAllOfAction(draft, actionId): DeckDraft
fun actionCount(draft, actionId): Int
fun actionStacks(draft): List<ActionStack>          // 按 id 升序，与分享码同序
fun reconcileActions(draft, selectableIds: Set<Int>): DeckDraft   // 剔除不在可选集合内的行动牌
fun isDeckComplete(draft, maxCountOf: (Int) -> Int): Boolean      // 3 个互不相同的角色 + 30 张 + 每种不超上限

// DeckImport.kt
data class ImportCard(val id: Int, val maxCount: Int?)
enum class DeckImportInvalid { TOO_MANY_ROLES, TOO_MANY_ACTIONS, TOO_MANY_COPIES }
sealed class DeckImportResult { Ok(draft); NotRecognized; Invalid(reason) }
fun importDeck(roleIds: List<Int>, actionCards: List<ImportCard>): DeckImportResult
// 角色去重后为空 → NotRecognized；>3 角色 / >30 张 / 任一种超过 maxCount(默认 2) → Invalid；否则 Ok（可以不满编）

// ShareOrder.kt
fun sortActionIdsForShare(ids: List<Int>): List<Int>   // 升序

// DeckPoolFilter.kt
object CardsquareFilterIds { TAG_WEAPON=1 … TAG_LEGEND=10; TYPE_MODIFY=2 / TYPE_EVENT=5 / TYPE_ASSIST=6; COST_ZERO=1 … COST_OTHER=8 }
data class RoleRef(id: Int, element: Int?)
data class ActionCardRef(id: Int, cardType: Int?, primaryTag: String?, cost: Int?)
fun actionTagId(primaryTag: String?): Int        // 规则见 §2.2
fun costFilterId(cost: Int?): Int                // 0..6 → cost+1；其余 → 8
fun filterRoles(roles, elementId: Int?): List<RoleRef>
fun filterActionCards(cards, typeId: Int?, tagId: Int?, costId: Int?): List<ActionCardRef>

// CardsquareLinks.kt
fun cardThumbUrl(icon: String?): String?         // 空白→null；已带查询串→原样；否则追加缩略参数
fun wikiContentId(wikiUrl: String?): Long?       // /content/(\d+)/
```

以上函数均为 `internal` 顶层函数，每个都有 JUnit4 单测。`DeckPoolFilterTest` 用
`app/src/test/resources/cardsquare/filter_truth.json`（服务端筛选真值，只含 id 与编码）逐条比对。

## 6. UI 设计

### 6.1 入口与导航

- 入口：「我的」页「资产」分区，「我的卡组」下方一行「组牌器」（`EntryRow`）。
- 路由 `my/deckbuilder`：底部导航自动归属「我的」；加入 `MY_SUBPAGE_TITLES` 后顶栏标题与返回箭头自动出现。

### 6.2 页面布局（卡池 + 底部抽屉）

```
‹  组牌器                        ← 主壳顶栏
[ 角色牌 ] [ 行动牌 ]             ← 分段按钮（V58）
[类型 ▾] [标签 ▾] [花费 ▾]         ← 筛选下拉，横向滑动（V58）
┌────┐┌────┐┌────┐┌────┐
│卡图││卡图││×2 ││卡图│            ← 卡池网格：纯卡图，比例 160:275
└────┘└────┘└────┘└────┘             角标 ×N；ⓘ 详情；不可选置灰
┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈┈
当前牌组     角色 2/3    行动牌 14/30   ← 抽屉收起态只露这一行
```

抽屉展开（约 78% 屏高，内部可滚动，操作栏固定在抽屉底部）：

```
当前牌组     角色 2/3    行动牌 14/30
┌────┐ ┌────┐ ┌ ─ ─ ┐                  ← 角色槽 ×3，空位为虚线框
│卡图│ │卡图│ │空位│
└─×──┘ └─×──┘ └────┘
┌──┐┌──┐┌──┐┌──┐┌──┐┌──┐
│×2││  ││  ││  ││  ││  │               ← 行动牌聚合（6 列，按 id 升序）
└──┘└──┘└──┘└──┘└──┘└──┘
[导入] [清空]        [生成分享码] [导出卡组图]   ← 操作栏（V57 只有前两个）
```

- `BottomSheetScaffold` + `rememberStandardBottomSheetState(skipHiddenState = true)`；收起高度复用
  `dockPeekHeightDp()`（手柄 48dp + 标题行 48dp，与胜冠之试页同一口径）。
- 展开时系统返回键先收起抽屉（`BackHandler`）。
- 抽屉内的行动牌区用「固定高度 + 可滚动 Column + 手工分行」，不放嵌套 LazyGrid（工程内 sheet 内无 LazyGrid 先例）。

### 6.3 卡池交互（V58，参考 gitcg-tool）

- 角色：点击切换选中；选满 3 个后其余置灰禁点；选满第 3 个后自动切到「行动牌」。
- 行动牌：点击 +1（角标 ×1→×2）；达到 `max_cnt` 再点清空该牌；牌组满 30 时提示且未选牌置灰。
- 当前角色组合下服务端未返回的牌（如别人的天赋）不进卡池；已选的牌在角色变化后若不再可选则自动剔除并提示。
- 详情：卡面右下角 ⓘ 按钮或长按 → 行动牌跳 `wiki_url` 的 content id；角色牌按名称查图鉴索引；都没有则不显示按钮。

### 6.4 导入对话框（V57）

`AlertDialog` + 单行 `OutlinedTextField` + 「粘贴」按钮（读系统剪贴板）+ 取消 / 导入。
输入去首尾空白后非 68 字符时「导入」禁用。结果：

| 结果 | 界面 |
|---|---|
| `Ok` 且 `filter_type == FT_DEFAULT` | 覆盖草稿，提示「导入成功」 |
| `Ok` 且 `FT_INVALID_ITEM` | 覆盖草稿，提示「导入成功！（已剔除失效的卡牌）」 |
| `Ok` 且 `FT_INVALID_GROUP` | 覆盖草稿，提示「导入成功！（已剔除不符合要求的卡牌）」 |
| `NotRecognized` | 草稿不变，提示「无法识别该分享码，请检查后重试」 |
| `Invalid` | 草稿不变，提示「分享码内容不是一副合法牌组」 |
| `retcode -501111` / 其它 `ApiError` | 草稿不变，前者同「无法识别」，其余走现有 `apiErrorText` 三语文案 |

### 6.5 产出（V59，已落地）

- 「生成分享码」：先 `canProduceDeck`（内部 `isDeckComplete`，上限走 `maxCopiesOf`；服务端 encode 不校验）→
  行动牌 `sortActionIdsForShare` 升序 → `encodeCode` → 写剪贴板 + 「我的卡组」同款的 Snackbar（带「分享」action）；
  失败走 `apiErrorText`。ViewModel 里**再判一次** `canProduce`（按钮禁用只是第一道，防状态竞态）。
- 「导出卡组图」：`draftToGcgDeck`（角色保持阵容顺序；行动牌按种类聚合、`num` = 张数）→ `buildDeckImageSpec` →
  `exportDeckImage` → 主壳 `showExportResult`（落相册 + 「查看」）。标题取三个角色名（资料未到时回落「组牌器」），
  文件名前缀「组牌器」。页脚取当前会话：`UID:<uid>` + **昵称**（昵称来自本地账户索引 `StoredAccount.nickname`，
  不发请求、不读凭据值；账户无昵称时模板回落 uid —— 极窄边界下页脚会重复 uid，已知并接受）。
  ⚠ 导出模板的版式是 V38 定稿：顶部「出战阵容 / 出战牌组」是分区标题，三名角色名在页脚右下，
  日期只进**文件名**、图上不画。
- 两个产出按钮在抽屉**第二行**，未满编（3 角色 + 30 张）时禁用并给一行 `deckbuilder_incomplete_hint`；
  导出在途时按钮位置显示环形进度。
- 「清空」的确认对话框**已在 V57 实现**（防误清；见 §6.2 操作栏），V59 不涉及。
- 三语键：V57 21 + V58 30 + V59 4 = **55 键**（V59 新增：生成分享码 / 导出卡组图 / 分享码已复制 / 未满编提示）。

### 6.6 状态与草稿

- ViewModel：`DeckBuilderViewModel(app) : AndroidViewModel` + companion `factory(app)`（同 `MyViewModel` 模式）。
- 已知卡牌资料（名称 / 缩略图 / `wiki_url` / `max_cnt`）取自 `roles`、当前组合的 `actionCards` 与 `decode` 结果的并集；
  草稿里查不到资料的 id 以「未知卡牌」占位显示。
- 草稿每次变化即落盘；重进页面恢复。草稿不随账号切换清空（不含账户数据）。
  **V58 起写盘串行化**（`persistMutex` + `NonCancellable`）：选牌高频触发，并发写同一份 SharedPreferences 会乱序。
- 一次性提示用 `SharedFlow<DeckNotice>`，UI 层用 `stringResource` 转成文案
  （带数量的提示走 `context.getString(res, count)`，组合期拿不到参数化的 `stringResource`）。

### 6.7 V58 实现补充（卡池与选牌，2026-12-05 落地）

- **布局**：卡池占主体（`LazyVerticalGrid`），角色池 **3 列**、行动牌池 **4 列**（1080px 宽下每张约 250px）；
  网格 key 走 `stableItemKey(card.id, index)`。筛选项与网格之间不插 `verticalArrangement` 之外的 Spacer。
- **筛选**：角色池只有元素；行动牌池有类型 / 标签 / 花费，三条件 AND。选项 id 全部来自 `common_conf` 实测，
  文案由 GIGI 三语自带。🔴 元素 id 的实际映射：**301 冰 / 302 水 / 303 火 / 304 雷 / 305 岩 / 306 草 / 307 风**
  （不要按元素习惯顺序猜）。筛选规则复用 `filterRoles` / `filterActionCards`，`DeckPool.kt` 不重写规则。
- **点按语义**：角色 = 选中 / 取消，满 3 个时未选中的格子变淡但**仍可点**（ViewModel 给「角色已满 3 个」提示）；
  行动牌 = +1，达 `max_cnt` 再点清空，满 30 张时未选中的格子变淡但仍可点（给「已满 30 张」提示）。
  变淡只是视觉，不做 `enabled=false`——静默无反应会被当成卡死。
- **长按**：行动牌 → 卡牌详情（`wiki_url` 的 content id）；角色牌暂无详情入口（`wiki_url` 恒空，名称索引兜底留后续）。
- **抽屉**：长按一张牌 = 减 1（角色 = 取消该角色）；点 `×N` 角标 = 清空这一叠；点卡面 = 详情（V57 行为不变）。
- **角色变化**：重取该组合的 `actionCards` → 用返回集合 `reconcileActions` 剔除草稿里不再可用的牌（天赋 / 共鸣），
  有剔除时提示「已移除 N 张…」；请求期间角色又变了则丢弃旧结果。选满第 3 个角色自动切到行动牌 Tab。
- **目录**：`loadCatalog` 一次取 roles + 当前组合的 actions，同时喂卡池与草稿卡面；失败给卡池错误态 + 重试，
  过期缓存回落时挂一行「目录数据可能不是最新」。
- **上限口径**：全工程唯一函数 `maxCopiesOf`（缺失 / 非正按 2）——点击加牌、导入校验、生成分享码前的把关三处共用。
- 三语键：V57 的 21 键 + V58 的 30 键 = **51 键**（`DeckBuilderSourceGateTest` 钉死）。

## 7. 分期与完成标准

| 期 | 内容 | 完成标准（全部满足） |
|---|---|---|
| V57 | 数据层 + domain + 入口 / 路由 / 页面骨架 / 抽屉 / 导入对话框 / 清空确认 / 草稿持久化 | 验收命令全绿；用例数只增不减；真机冒烟清单 1–5 |
| V58 | 角色池 / 行动牌池 / 筛选 / 选牌交互 / 详情跳转 | 验收命令全绿；真机冒烟清单 1–9 |
| V59 | 生成分享码 / 导出卡组图 | 验收命令全绿；真机冒烟清单 1–5 |

验收命令（JDK 21，构建前关闭 Android Studio）：

```
./gradlew :app:cleanTestDebugUnitTest :app:compileDebugKotlin :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:lintDebug
python .task/count-tests.py        # 基线：V56 = 90 类 / 830 用例 / 0 失败
```

## 8. 工程约束（实现时逐条遵守）

- `domain/` 纯 JVM；数据模型全字段可空；文本兜底用 `?.takeIf { it.isNotBlank() } ?:`。
- 域名只进 `BuildConfig`；不引入新依赖；禁止 `java.time`。
- 文案一律走资源，三份 `strings.xml` 键集相等；非 Compose 层用 `LocaleStrings`。
- 新 UI 不用 `isSystemInDarkTheme()`；语义色只作前景；`itemColors(` 三槽同给。
- `verticalArrangement` 与显式 `Spacer` 不叠加；Lazy 列表 key 用 `stableItemKey`；公开组件签名不动。
- 改动处写 V 号注释（`V57`…），中文讲清原因。注释标记：🔴 硬性规则，⚠ 注意事项。
- 提交信息 `V57：…` / `V58：…` / `V59：…`；只 add 本期文件。

## 9. 风险

1. 未公开接口可能变更或改为需登录 ⇒ 仓库层集中封装，错误走现有 `ApiError` 三语文案。
2. 每次角色变化一次网络往返 ⇒ 行动牌池保留旧列表并显示加载条；拿不到时错误态 + 重试。
3. 角色牌官方无 `wiki_url` ⇒ 名称索引可能未命中，此时不显示详情按钮。
4. 服务端不校验张数与组合法性 ⇒ 生成分享码前必须本地 `isDeckComplete`。
