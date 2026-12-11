# GIGI Windows 版 · 可行性、工作量与分期报告

> **状态：已冻结（基线 v1.0-final，2026-12-11）**。§7 五项决议已全部锁定，正文数字与分期不再调整；执行中如需偏离，只在 §8 变更记录追加，不改基线。
>
> 2026-12-11 ｜ 依据：`D:\AndroidStudioProjects\Arco` 的双平台实现与其 `docs/ARCO-Windows版移植-最终报告-2026-10-17.md`；GIGI 源码实测（所有数字可用附录 A 的命令复算）。
> 口径：**人日 = 1 名熟悉本工程的工程师 1 个工作日**，含自测，不含评审等待。凡标「实测」的都有文件/行号或命令输出支撑；标「推断」的是基于同类工程经验的估计。

---

## 0. 结论（先看这段）

**可行。比 Arco 便宜的地方比贵的地方多，净工作量与 Arco 同量级、略高。**

| 项 | 结论 |
|---|---|
| 技术底座 | **几乎同构**：Gradle 8.14.5 / Kotlin 2.1.20 / AGP 8.9.1 与 Arco 逐字相同；Arco 用的 Compose Multiplatform 1.8.2 正好匹配 GIGI 的 Kotlin 2.1.20 |
| 工作量 | **基准 72 人日**，区间 58–88；单人 14–17 周，双人 8–10 周 |
| 按 agent 流水线 | 沿用 Arco 模式（主代理拆单 + 子代理并行 + 每单验收）：**日历 3.5–4.5 周**，你本人投入约 1–2 天（裁决 + 复测） |
| 最大三块成本 | 导出图渲染重写（约 1,050 行 `android.graphics`）、GIF 动图在桌面的逐帧解码、468×3 条文案迁移 |
| 最省钱的三点 | **无 Room/KSP、无 WorkManager/后台保活、无云同步与写接口** —— 这三块恰是 Arco 移植的主要开销，GIGI 完全没有 |
| 建议分期 | P0 竖切验证（3–5 天）→ P1 底座与功能对齐（1.5–2 周）→ P2 桌面能力与交互（1.5 周）→ P3 打包发布（1 周） |
| 首个可判断的节点 | P0 结束：一个 exe 能扫码登录、看主页、播 GIF 卡面、导出一张长图。四个风险一次验完 |

**已批准的三个关键决议（2026-12-11）**

1. **图片栈全量升 Coil 3**（单栈，两端同一套）。附加约束：**加载动画不得丢失**——GIF 卡面与任何 `AppImage` 动画效果必须与 Android 版等价；Android 侧回归放到 P2 后期统一跑。
2. **导出功能首发**（长图 + 卡组图）。文件落盘参考 Arco 的现成实现：`FileDialog(SAVE)` 选路径 + `writeBytes` + 「打开所在文件夹」，不另造一套。
3. **组牌器交互按 Windows 惯例改**（点击加入 / 右键移除 / 拖拽为增强）。其余三项（导航、更新方式、首发范围）按报告建议通过。

一句话：**这不是「能不能做」的问题，是「先验哪几个风险、先做哪几块」的问题**。扫码登录必须依赖手机，桌面端真正值钱的是大屏图鉴、组牌器和统计出图——建议按这个优先级排期，而不是把手机 UI 一比一搬过去。

---

## 1. Arco 的双平台方案（拆解，可复用的部分）

### 1.1 模块结构

```
Arco/
├── app/        Android 壳：12 个 .kt（壳 + 「不移植」清单）
├── shared/     KMP：业务 + UI 全在这里（229 文件 / 35,061 行；其中 jvmSharedMain 169 / 28,908）
│   ├── commonMain/     3 文件（纯 common）
│   ├── jvmSharedMain/  与两端共享的 JVM 层（domain / data / UI / ViewModel）
│   ├── androidMain/    34 文件（Android 平台实现）
│   └── desktopMain/    23 文件 / 1,830 行（桌面平台实现）
└── desktop/    CMP 壳：1 个 Main.kt + 打包脚本 + 图标
```

关键设计：**`:desktop` 只写「窗口 + 装配」，`:shared/desktopMain` 写「平台能力」**，业务与 UI 一行不复制。

### 1.2 平台契约（35 个 expect/actual）

Arco 把平台差异收敛成 35 个 expect 声明，覆盖：凭据存储、设备 ID、路径、日志、时间基准、二维码、头像加载、文件选择器、相册、Toast、导航根、返回键、自启、保活。

> 这是**最值得抄的一层抽象**。GIGI 的平台能力比 Arco 少（没有保活/自启/云同步），预计只需 **12–15 个 expect**，但「先定契约再写实现」的顺序必须照抄。

### 1.3 打包链路（绿色免安装 ZIP）

| 环节 | 做法 | 坑（Arco 实测） |
|---|---|---|
| 产物形态 | `jpackage --type app-image` + 目录打成 ZIP | `targetFormats` 只留 `AppImage`；否则 Msi/Exe 会把 WiX 工具集拉进任务图 |
| 运行时 | jlink 精简 JRE 随包 | **默认模块清单不含 `jdk.unsupported`**，而 coroutines（及 DataStore 路径上的 protobuf-lite）引用 `sun.misc.Unsafe` ⇒ 一碰就到 `NoClassDefFoundError`，弹 AWT 错误框 |
| 体积 | `material-icons-extended` 37MB，按字节码引用裁成子集 | 必须扫**已产出的 app-image**，不是扫依赖声明；命中 0 类会让构建直接失败 |
| 依赖冲突 | 排除 Google `androidx.compose.*` 与 `*-jvmstubs` | `*-jvmstubs` 会以「同包同签名顶级函数」静默遮蔽 CMP 真实现，编译期零告警、运行期崩 |
| 签名 | 未签名 ⇒ SmartScreen 首启警告 | 唯一体验代价；买 Authenticode 证书可解 |
| 成品体积 | 68.6 MB（含 JRE） | GIGI 需按同法裁剪图标库，预计 70–85 MB |

> 打包命令必须写全三个开关：`--offline :desktop:packageGreenZip -x :downloadWix -x :unzipWix`。漏一个，插件就会无条件把 `:downloadWix` 拉进任务图、联网拉 WiX 超时，结果是**红在打包而不是测试**——Arco 为此浪费过一整轮。

### 1.4 四条用血换来的工程纪律（直接继承）

1. **禁用「文件数」当工作量代理** —— 工作量 = 平台能力数 × 每能力成本，必须分「搬迁 / 重构 / 新开发」三档报。
2. **jlink 精简运行时 ≠ 完整 JDK** —— 任何运行时模块改动，必须用**打出来的 ZIP/exe** 复验，不许用 `gradlew run` 代替。
3. **CMP 桌面窗口的 dp 就是 AWT 单位（1:1）** —— 不能乘 density；窗口尺寸必须在 `rememberWindowState` 之前裁剪进工作区。
4. **上线前两闸必须双绿** —— `verify_runtime_modules.py`（模块完整）+ `verify_no_stub_bindings.py`（无桩绑定）。

### 1.5 为什么不选其他三条路线

| 路线 | 复用率 | 代价 | 结论 |
|---|---|---|---|
| **KMP + CMP（Arco 路线）** | 业务 100%、UI 约 90% | 包体 70–85MB；平台能力要重写 | ✅ 推荐 |
| Web 前端重写（Tauri / Electron） | 只有接口定义 | 26,865 行 Compose UI 全部重写；卡面动图、导出长图另起炉灶 | ❌ 等于重做一遍 |
| Compose for Web (Wasm) | UI 可复用 | 仍处实验阶段；GIF、字体、导出渲染不可控 | ❌ |
| 安卓模拟器 / WSA 套壳 | 100% | 体验与性能不可接受，WSA 已停止支持 | ❌ |

---

## 2. GIGI 现状（实测盘点）

### 2.1 规模

| 项 | 数值 |
|---|---|
| main 源码 | **127 个 .kt / 26,865 行** |
| 单测 | **107 个文件 / 17,049 行**，其中 **104 个纯 JVM**（仅 3 个 import `android.*`） |
| 与平台耦合的文件 | **58 个 / 18,033 行**（`android.*` 46 个 + `androidx.*` 非 Compose 45 个，取并集；仅 1 个只 import `Log`） |
| UI 占比 | `ui/screens` 44 文件 / 12,979 行；`ui/dialogs` 1,523；`ui/login` 1,519；`ui/export` 1,516；`ui/components` 650；`ui/navigation` 641 |
| 页面 | 5 个一级 tab + 8 个二级/详情页（共 13 个导航目的地） |
| 文案 | 468 条 × 3 语言 = 1,404 条；代码引用 415 个键、556 处 `R.string.*`、348 处 `stringResource(...)` |
| 图片资源 | 15 个 PNG（含 5 个 `drawable-nodpi` 导出素材）+ 16 个 XML |

### 2.2 与 Arco 的差异（这决定了估算）

| 维度 | Arco | GIGI | 对工作量的影响 |
|---|---|---|---|
| 本地数据库 | Room KMP 2.8.5 + KSP | **无数据库** | 🔴 **大幅省钱**（Arco W3a 是最大单） |
| 后台/保活 | WorkManager + KeepAlive + 30 分钟 SyncTicker | **无** | 🔴 省钱 |
| 云同步/写接口 | Supabase 上行、档位、限流 | **只读公开接口** | 🔴 省钱 |
| 设置/窗口偏好 | DataStore 多张表 | 2 个 DataStore 缓存 + 2 个 SharedPreferences | 略省 |
| 导出图渲染 | 无 | **1,049 行 `android.graphics` 直画** | 🔴 **大幅加钱** |
| 动图卡面 | 无 | **GIF（Coil GifDecoder）** | 加钱 |
| 文案量 | 209 条 | 468 条 × 3 | 加钱（机械） |
| AndroidViewModel | 3 个 | **9 个**（+2 个工厂吃 `Application`） | 加钱（机械） |
| 响应式 | 无（手机竖屏） | 已有 840dp rail 断点 | 略省 |
| 手势密集 | 中 | 组牌器（拖拽/长按）+ 4 处下拉刷新 + 4 处 Pager | 加钱 |

**净结论**：GIGI 的「业务搬迁」比 Arco 便宜，「呈现层重写」比 Arco 贵。两者相抵后与 Arco 同量级，略高。

### 2.3 已确认可直接复用的资产

- `desktop/build.gradle.kts` 整份打包脚本（WiX 占位、图标子集裁剪、绿色 ZIP、`jdk.unsupported`、jvmstubs 排除）。
- `shared/build.gradle.kts` 的源集布局（`jvmSharedMain` 手建 + `dependsOn`）。
- `Main.kt` 的窗口壳（尺寸裁剪、单实例思路、图标）。
- 平台实现样板：`PlatformEnv.desktop.kt`、`ArcoLog.desktop.kt`、`QrImage`、`BackupFileIo.desktop.kt`（文件对话框）、`ImageAlbum.desktop.kt`（相册 → 文件夹）。
- 两个验收脚本（模块闸 / 桩绑定闸）与一份桌面冒烟清单模板。

另外两个 GIGI 自身的有利条件（实测）：

- **图片栈高度收敛**：15 个 `AppImage(...)` 调用点全部走同一个组件，Coil 直连只有 `AppImage.kt`、`GigiApp.kt`、`DeckImageRenderer.kt` 3 个文件 —— 换 Coil 3 只需改这 3 个文件，15 个调用点一行不用动。
- **域名与版本集中**：`BuildConfig` 实际只被 9 个字段引用，且集中在 `ServerApi`/`ServerId`/`GitHubMirror` 三处，抽成 `AppConfig` 的成本很低。

---

## 3. 工作量（三分账）

### ① 搬迁（机械，低风险）— 5–8 人日，中位 6.5

| 内容 | 规模 | 人日 |
|---|---|---|
| `domain/**` 纯逻辑（卡组规则、统计、段位、富文本解析、UID 校验） | 21 文件 / 1,634 行 | 0.5 |
| `data/api` + `data/model` + `data/repo` + `ServerApi`/`ServerId` | 12 文件 / 约 2,300 行 | 2 |
| `data/auth`（AuthManager、QrSession）网络部分 | 约 680 行 | 1 |
| `data/github`（除 UpdateDownloader） | 6 文件 / 约 890 行 | 1 |
| `i18n` 4 文件 + 语言判定 | 约 240 行 | 0.5 |
| 107 个单测随迁 + 3 个 Android 依赖测试改写 | 17,049 行 | 1.5 |

搬过去要顺手改的：`android.util.Log`（7 文件）→ expect/actual 日志；`android.util.LruCache`（1 处）→ 自建 LRU；`android.util.Base64`（1 处）→ `java.util.Base64`；`BuildConfig` 的 9 个域名/版本字段 → shared 侧 `AppConfig`。

### ② 重构（结构必须动）— 14–20 人日，中位 17

| 内容 | 实测规模 | 人日 |
|---|---|---|
| 9 个 `AndroidViewModel` → `ViewModel` + 容器注入；2 个吃 `Application` 的工厂改造 | 9 类 + 2 工厂 | 2.5 |
| 18 文件 / 26 处 `LocalContext.current` 收敛到 `PlatformEnv` / CompositionLocal | 18 文件 | 2 |
| 468×3 文案迁 Compose Resources（415 键 / 556 引用 / 348 `stringResource`） | 51 文件 | 4 |
| `LocaleStrings` 非 Composable 文案桥重做（数据层要同步取串） | 1 文件 + 全量调用点 | 2 |
| 导航重写（641 行：13 个目的地、参数、返回栈、tab 状态保持） | 1 文件 | 4 |
| `BackHandler`（2 处）、权限 launcher（3 处）、`Intent`/`Toast` 收敛 | 7 文件 | 1.5 |
| 主题/图标/资源引用（5 个 drawable、`Theme` 固定色板可直接用） | 6 文件 | 1 |

### ③ 平台适配（新开发）— 16–23 人日，中位 19.5

| 能力 | 说明 | 人日 |
|---|---|---|
| `PlatformEnv` | 数据目录、版本、`openUrl`、toast、平台名 | 0.5 |
| 凭据存储 | AndroidKeyStore AES-GCM → **DPAPI 密文文件**（JNA）或 AES-GCM + 本地 keyfile；多账户槽位/索引/激活语义逐条保留 | 3 |
| KV 存储 | `SharedPreferences` 替身（`gigi_credentials` / `gigi_about` / `gigi_deckbuilder` 三张表） | 1 |
| DataStore 两处 | `wiki_cache` / `cardsquare_cache` 走 `datastore-preferences-core` + 文件路径 | 1 |
| 图片栈 + GIF | Coil 2（Android only）→ Coil 3(KMP) 或自建 Skia 解码 + 逐帧动画 | 4 |
| 二维码 | ZXing 纯 JVM，直接复用 | 0.5 |
| 图片落盘 | `CardImageSaver` 双路径（MediaStore / 公共目录）→ 另存为对话框 + 固定导出目录；5 个调用点 | 1.5 |
| 更新下载 | `DownloadManager` + 广播 + APK 安装 → 直连下载 + sha256 校验 + 打开文件夹 | 2 |
| 分享/打开链接/打开文件夹/剪贴板 | 2 处 `ACTION_SEND`、1 处相册、1 处浏览器 | 1 |
| 日志与设备快照 | `ArcoLog` 同款 + `BugReporter` 的 Windows 字段 | 1 |
| 桌面壳 | 窗口尺寸/最小尺寸/图标/单实例/关闭行为 | 2 |
| 机动 | 上述接口的胶水与装配 | 1.5 |

### ④ 导出渲染重写（技术风险最高）— 7–11 人日，中位 9

| 内容 | 规模 | 人日 |
|---|---|---|
| 统计长图（`TableImageRenderer` 623 行：Canvas/Paint/Rect/字体度量）→ Skia | 623 行 | 4 |
| 卡组图（`DeckImageRenderer` 426 行：Bitmap 解码、卡框、四角云纹、页脚墨迹对齐）→ Skia | 426 行 | 3 |
| 三档验收：角色牌 147 行 / 行动牌 941 行双栏 / 卡组图，与 Android 版逐像素对比 | 3 张基准图 | 2 |

> 纯布局计算（`computeTableLayout`、`DeckImageExport` 的版式函数）约 700 行是**纯算术、不碰 `android.graphics`**，可直接搬走——真正要重写的是「画」的那一层。
> 🔴 下列两处是逐像素校准过的，字体一换就会偏：`DeckImageRenderer.footerTextOriginX/OriginXRight`（墨迹与 bearing 的 2–3px 修正）、`TableImageRenderer` 的 `baselineInBox`。

### ⑤ Windows 交互适配 — 7–11 人日，中位 8.5

| 内容 | 实测位置 | 人日 |
|---|---|---|
| 固定列网格改自适应（`GridCells.Fixed(3/5/6)` 共 4 处） | 图鉴、卡背、卡组、卡池 | 2 |
| 下拉刷新 → 顶栏刷新按钮（4 个路由） | Home / Rank / My / CardStats | 1 |
| 长按 → 右键菜单 + 悬停按钮（16 处 `onLongClick` / 7 处 `combinedClickable`） | 组牌器、卡池、卡组抽屉 | 2 |
| 键盘（Enter 提交 / Esc 取消 / Tab 顺序）与文本输入 | UID 查询、卡池搜索 | 1 |
| DPI 125/150/200 + 多分辨率验收 | 全局 | 1.5 |
| 深色模式跟随 Windows（注册表 `AppsUseLightTheme`） | 主题入口 | 1 |

### ⑥ 打包与分发 — 4–7 人日，中位 5

| 内容 | 人日 |
|---|---|
| app-image + 绿色 ZIP + ico + README + `jdk.unsupported` | 2 |
| `material-icons` 子集裁剪 + 体积预算 | 1 |
| `update.json` 加 `platform` 字段 + workflow 产双资产 | 1.5 |
| 干净机器（无 JDK）双击验证 | 0.5 |

### ⑦ 回归与验收 — 5–8 人日，中位 6

| 内容 | 人日 |
|---|---|
| 单测守恒（107 文件）+ Android `assembleRelease` 零回归 | 2 |
| Windows 22 项验收清单人工复测 + 修 bug（预留） | 3 |
| 文档（README / 发版流程 / 已知差异表） | 1 |

### 汇总

| 工作流 | 低 | 中位 | 高 |
|---|---:|---:|---:|
| ① 搬迁 | 5 | 6.5 | 8 |
| ② 重构 | 14 | 17 | 20 |
| ③ 平台适配 | 16 | 19.5 | 23 |
| ④ 导出渲染 | 7 | 9 | 11 |
| ⑤ 交互适配 | 7 | 8.5 | 11 |
| ⑥ 打包分发 | 4 | 5 | 7 |
| ⑦ 回归验收 | 5 | 6 | 8 |
| **合计** | **58** | **72** | **88** |

**换算日历**：单人 14–17 周；两人并行 8–10 周（有协作开销）；沿用 Arco 的 agent 流水线 **3.5–4.5 周**。

**一个重要发现**：如果只做「不能导图、不能自动更新、GIF 只显示首帧、分享只留复制」的最小版，只能省掉 ④9 + 更新 2 + GIF 约 2.5 + 分享 1 ≈ **14.5 人日**（落到 57–58）。**底座（文案、导航、图片、凭据）不可压缩**，所以「先做个简单版」并不能显著降低门槛——要省就得砍功能，省不了多少。

---

## 4. 哪些功能需要调整（逐项对照）

### 4.1 必须改（不改就跑不起来）

| # | 功能 | Android 现状（代码位置） | Windows 方案 | 量 |
|---|---|---|---|---|
| 1 | 凭据存储 | `CredentialStore`：AndroidKeyStore AES-GCM + SharedPreferences 密文槽（382 行） | DPAPI 密文文件（JNA `Crypt32Util`，绑定当前 Windows 用户）；槽位/索引/激活/旧版迁移语义逐条保留。🔴 **失败语义要反过来**：Android 解密失败静默降级为未登录，DPAPI 整份解密失败（跨用户/被篡改/损坏）必须 fail-fast，不能伪装成「未登录」 | L |
| 2 | 图片加载 | `AppImage` + Coil 2 + `GifDecoder`（15 个调用点 / 11 文件；Coil 直连只有 `AppImage`、`GigiApp`、`DeckImageRenderer` 3 个文件） | **J1 已批**：Coil 3(KMP) 单栈；**加载动画不得丢失**（GIF 逐帧/循环/占位态与 Android 等价），Android 回归放 P2 末 | L（但**面比预想小**：换掉 3 个文件即可全量切换） |
| 3 | 保存到相册 | `CardImageSaver`：Q+ MediaStore（`RELATIVE_PATH`/`IS_PENDING`）、Q- 公共目录 + MediaScanner | 「另存为」对话框或固定导出目录（`%USERPROFILE%\Pictures\GIGI\...`）+ 「打开所在文件夹」 | M |
| 4 | 自动更新 | `UpdateDownloader`：`DownloadManager` + 完成广播 + APK 安装（265 行） | 直接下载 ZIP 到 Downloads + sha256 校验 + 打开文件夹；`update.json` 增 `platform` 字段 | M |
| 5 | 文案 | `R.string`（556 处）/ `stringResource`（348 处），468 键 ×3 | Compose Resources（`Res.string.*`）；`LocaleStrings` 改为可注入的字符串提供者 | L |
| 6 | 导航/返回 | `GigiNavHost` 641 行：2 级路由、参数、`navigateUp`、系统返回键 | 状态驱动导航（Arco 结论）或 navigation JVM 变体；返回改为顶栏按钮 + `Esc`/`Alt+←` | L |
| 7 | 导出图渲染 | `TableImageRenderer` 623 + `DeckImageRenderer` 426：`Bitmap/Canvas/Paint` | Skia (`org.jetbrains.skia`) 重写绘制层；布局纯函数保留 | XL |
| 8 | 二维码出图/保存 | `LoginViewModel` 用 `ImageBitmap.asAndroidBitmap()` + 落相册 + 权限申请 | `asSkiaBitmap()`；「保存到相册」改「另存为 PNG」，删除权限分支 | S |
| 9 | 权限 | 3 处 `RequestPermission(WRITE_EXTERNAL_STORAGE)` | 全部删除，相关 UI 分支一并去掉 | S |
| 10 | 分享 | 2 处 `ACTION_SEND` + `createChooser`（卡组分享码） | 复制到剪贴板 / 另存为 `.txt`；Windows 无可靠系统分享面板 | S |
| 11 | 打开链接/相册 | `Intent.ACTION_VIEW`（About 页、导出后「查看」） | `Desktop.browse` / 打开资源管理器并选中文件 | S |
| 12 | 日志 | `android.util.Log`（7 文件） | `expect object Logger`：Android → Logcat，桌面 → stdout/文件 | S |
| 13 | 版本号与域名 | `BuildConfig`（9 个实际引用字段 + 版本号） | shared 侧 `AppConfig`（由 `:desktop` 构建注入），禁止硬编码 | S |

### 4.2 应改（不改能跑，但用起来别扭）

| # | 功能 | 问题 | 方案 |
|---|---|---|---|
| 14 | 下拉刷新 | 4 个路由用 `PullToRefreshBox`；鼠标拖拽不自然且不易发现 | 顶栏加刷新按钮（保留下拉给触屏设备） |
| 15 | 固定列网格 | 图鉴/卡背固定 3 列、卡池 5/6 列；1600px 窗口下卡片巨大 | 按可用宽度算列数（`BoxWithConstraints` + 目标卡宽） |
| 16 | 长按 | 16 处 `onLongClick`（复制、删除、加入卡组）；桌面用户不会去长按 | **J3 已批**：右键上下文菜单 + 悬停「…」按钮为基线，拖拽为增强，不保留长按 |
| 17 | 横向 Pager | 4 个页面用 `HorizontalPager`；鼠标横滑很别扭 | 保留 Tab 点击 + 左右箭头；手势保留 |
| 18 | 文本输入 | 手机数字键盘、IME action | `Enter` 提交、`Esc` 清空、`Tab` 顺序、输入法正常 |
| 19 | 窗口 | 单 Activity 全屏 + `enableEdgeToEdge` | 可缩放窗口、最小 360×640、记忆尺寸位置、单实例 |
| 20 | 高 DPI | 手机只有一套密度 | 125%/150%/200% 三档截图验收；导出图必须是**像素固定**，不受 DPI 影响 |
| 21 | 深色模式 | `isSystemInDarkTheme()` | CMP 桌面不跟 Windows 主题时，读注册表 `AppsUseLightTheme` |
| 22 | 字体 | Android 默认 Noto CJK | 显式指定「微软雅黑 / 思源黑体」，否则导出图版式会漂 |
| 23 | 关闭窗口 | 导出/下载可能仍在跑 | 关窗前取消协程、等待写盘；进行中给确认 |
| 24 | 数据目录 | `allowBackup=false`，无导出 | `%APPDATA%\GIGI`；卸载 = 删目录（写进 README） |
| 25 | 系统代理 | Java 不读 Windows 的 WinINET 代理 | 文档说明；更新走既有镜像链兜底 |

### 4.3 不需要改（可直接复用）

- **domain 全部**：卡组规则、分享码校验、统计口径、段位映射、富文本解析、UID 校验、TTL 缓存。
- **网络层**：OkHttp + kotlinx.serialization + 重试/退避/镜像择优，一行不用改。
- **更新检查判定**：`UpdateChecker` / `UpdateUrlPolicy` 只依赖 URL 与版本号，逻辑可整体搬（只加平台字段）。
- **三语文案内容**、**固定色板**、**图标几何**、**对比度常量与测试**。
- **104 个纯 JVM 单测**：搬目录即可，连断言都不用改。

---

## 5. 分期计划

### 总览

| 期 | 名称 | 人日 | 日历（agent 流水线） | 出口条件 |
|---|---|---:|---|---|
| P0 | 竖切验证 | 6 | 3–5 天 | 一个 exe 跑通「登录 → 主页 → 图鉴 GIF → 导出一张长图」 |
| P1 | 底座与功能对齐 | 30 | 1.5–2 周 | 单测全绿 + Android 零回归 + 全页面可导航 |
| P2 | 桌面能力与交互 | 26 | 1.5 周 | 导出图逐像素达标 + 交互清单 ≥90% |
| P3 | 打包发布与回归 | 10 | 1 周 | 干净机器双击可用 + 更新双通道验证 |
| | **合计** | **72** | **3.5–4.5 周** | |

> 各期人日已含 10–15% 机动，因此四期之和等于 §3 的 72 人中位，不再另列 buffer。

### P0 · 竖切验证（6 人日）

**目的**：用最小代价把四个「可能推翻方案」的风险一次验完，避免 P1 做完才发现路不通。

范围：
1. 建 `:shared`（KMP）+ `:desktop`（CMP）骨架，`settings.gradle.kts` 接线，搬 `desktop/build.gradle.kts` 打包脚本。
2. 只搬：`domain` + `data/api` + 最小 `AppContainer`。
3. 做三页：登录（二维码）、主页（一个数据块）、图鉴列表（含 GIF）。
4. 打一个 app-image，**用产物复验**（不是 `gradlew run`）。
5. 用 Skia 画一张最小统计长图（表头 + 3 行），只为验字体度量，不做版式精修。

必须回答的四个问题：
- GIF 卡面能不能在桌面逐帧播放（Coil3 或 Skia 两条路各做 30 分钟探针）。
- **中文 + 数字在 Skia 画布上的度量是否与 Android 一致**（页脚墨迹校准会不会整体偏移）。
- jlink 运行时缺不缺模块（照 Arco 清单先补 `jdk.unsupported`）。
- 840dp rail 断点在 1440/1600px 窗口下的实际表现（是否要重设断点）。

**Gate**：四个全绿才进 P1；任一证伪，先改方案（例如 GIF 改静态首帧）再继续。

### P1 · 底座与功能对齐（30 人日）

| 单 | 内容 | 人日 |
|---|---|---:|
| P1-1 | 全量搬迁 domain/data/i18n + 107 个单测 | 7 |
| P1-2 | 文案迁 Compose Resources + `LocaleStrings` 重构 | 6 |
| P1-3 | 9 个 ViewModel 去 Android 化 + 26 处 `LocalContext` + 系统集成收敛 | 6 |
| P1-4 | 导航重写（13 个目的地 + 参数 + 状态保持）+ 主题/资源 | 5 |
| P1-5 | 平台层：凭据 / KV / DataStore / 日志与设备快照 | 6 |

**验收**：`:shared:testDebugUnitTest` 107 文件全绿；`:app:assembleRelease` 与 `lintDebug` 零回归；Windows 端能走完 5 个 tab 与全部二级页。

### P2 · 桌面能力与交互（26 人日）

| 单 | 内容 | 人日 |
|---|---|---:|
| P2-1 | 统计长图 Skia 重写 + 三档基准图对比 | 6 |
| P2-2 | 卡组图 Skia 重写 + 页脚/云纹校准 | 4 |
| P2-3 | 图片栈换 Coil 3 + **加载动画/GIF 逐帧等价**（对拍 Android）+ Android 回归 | 4 |
| P2-4 | 图片保存：照抄 Arco `BackupFileIo` / `ImageAlbum`（`FileDialog` + 唯一文件名 + 打开文件夹）+ 分享降级 | 3 |
| P2-5 | 自动更新（ZIP 下载 + 校验 + 打开文件夹） | 3 |
| P2-6 | 响应式（网格列数/宽窗内容宽/Pager）+ 刷新按钮 + 右键菜单 | 3.5 |
| P2-7 | 键盘、DPI、深色、单实例、关闭行为 | 2.5 |

**验收**：
- 导出图与 Android 版对比：文字位置偏差 ≤1px、颜色一致、无缺图。
- **加载动画不退化**：抽 3 张 GIF 卡面对拍，帧序、循环、占位/失败态与 Android 版一致。
- Android 侧 Coil 3 回归通过：`assembleRelease` + 图鉴 / 卡牌详情 / 导出三处冒烟。
- 22 项验收清单通过率 ≥90%（含三语言 × 亮暗 × 3 种窗口尺寸截图）。

### P3 · 打包发布与回归（10 人日）

| 单 | 内容 | 人日 |
|---|---|---:|
| P3-1 | 绿色 ZIP + ico + README + 体积预算（目标 ≤90MB） | 2.5 |
| P3-2 | 图标子集裁剪 + 两个回归脚本接入 | 2 |
| P3-3 | `update.json` 平台字段 + workflow 产 APK/ZIP 双资产 | 1.5 |
| P3-4 | 干净机器（无 JDK、空 APPDATA）双击验证 | 1.5 |
| P3-5 | 文档：README、发版流程、已知差异表 | 1 |
| P3-6 | 全量回归 + 修 bug | 1.5 |

**验收**：干净 Windows 机器解压双击可用；SmartScreen 提示有说明；Android 与 Windows 两端更新互不干扰。

---

## 6. 风险登记

| # | 风险 | 概率 | 影响 | 证据/来源 | 缓解 |
|---|---|---|---|---|---|
| R1 | `*-jvmstubs` 遮蔽 CMP 真实现，运行期崩 | 中 | 高 | Arco 附录 B：`Path.commonStubsKt` 崩溃，编译期零告警 | 按模块排除 + `verify_no_stub_bindings.py` 闸 |
| R2 | jlink 缺模块，打包后才崩 | 中 | 高 | Arco 附录 A：`sun/misc/Unsafe` | `modules("jdk.unsupported")` + `verify_runtime_modules.py` |
| R3 | CMP 窗口尺寸单位误判 | 中 | 中 | Arco 附录 B.3：dp = AWT 单位，`setSize` 不可事后改 | 开窗前裁剪工作区（×0.9） |
| R4 | GIF 桌面解码不可用或性能差 | 中 | 中 | GIGI 特有；卡面动图是宣传点 | P0 先做两条 30 分钟探针；兜底显示首帧 + 播放按钮 |
| R5 | 字体度量不同导致导出图版式漂移 | 高 | 中 | GIGI 特有：页脚墨迹校准到 2–3px | 固定字体 + 三档基准图逐像素 diff + 阈值门禁 |
| R6 | 未签名触发 SmartScreen | 高 | 低 | Arco 实测 | README 说明；后续买证书 |
| R7 | 双端登录态不能互迁 | 高 | 低 | Keystore ↔ DPAPI 语义不同；Arco 实测 DPAPI 跨用户不可解 | Windows 首次需重新扫码；解密失败必须 fail-fast 而非静默登出；文档写明 |
| R8 | 双端维护成本翻倍 | 高 | 中 | UI 改动要两端验证 | UI 全在 shared；平台差异只走 expect；CI 双目标编译 |
| R9 | Windows 系统代理不被 Java 读取，更新失败 | 中 | 低 | JDK 只读 `-D` 属性 | 既有镜像链兜底；文档提示 |
| R10 | 组牌器拖拽/长按在桌面不成立 | 中 | 中 | `DeckPool` 917 行 + `DeckDrawer` 660 行，手势密集 | **已批准改交互（J3）**：点击加入 + 右键移除为基线，拖拽为增强，不保留长按 |

---

## 7. 决议台账（已锁定，2026-12-11）

| # | 决策 | 来源 | 结论 | 附加约束 / 执行口径 | 影响 |
|---|---|---|---|---|---|
| J1 | 图片栈（原 D1） | **你明确裁决** | A：**全量升 Coil 3（KMP 单栈）** | **加载动画不得丢失**：GIF 逐帧、循环、占位/失败态与 Android 版等价；Android 回归统一放 P2 末跑 | 4 人日（含回归） |
| J2 | 导出首发（原 D2） | **你明确裁决** | A：**首发含长图 + 卡组图** | 落盘照抄 Arco：`BackupFileIo.desktop.kt`（`FileDialog(SAVE)`、取消不回调、写盘截断）+ `ImageAlbum.desktop.kt`（`~/Pictures/GIGI/...`、同名 `-1/-2` 递增、返回 `File` 句柄供「打开所在文件夹」） | P2-1 + P2-2（10 人日） |
| J3 | 组牌器交互（原 R10） | **你明确裁决** | A：**按 Windows 惯例改** | 点击加入、右键移除为基线；拖拽为增强；不要求保留长按 | 含于 P2-6 |
| J4 | 导航实现（原 D3） | 按建议通过 | A：**状态驱动重写** | 不引入 navigation JVM 变体，规避 jvmstubs 与 `UiDispatcher` | ±0，风险差异 |
| J5 | 更新方式（原 D4） | 按建议通过 | A：**下载 ZIP + 打开文件夹** | `update.json` 增 `platform` 字段，双端互不干扰 | P2-5（3 人日） |
| J6 | 首发范围（原 D5） | 按建议通过 | A：**功能对齐手机** | 5 tab + 8 二级页一次做完，不拆分 | 分期方式 |

**冻结后的执行约束**

- 本表即需求基线；P1–P3 的拆单以它为准，不得自行增减范围。
- 以下三类**允许偏离**，只需在 §8 记一笔：① 平台 API 不可用导致的技术替代（如 Skia 替代 AWT 绘制）；② 只改内部实现、不动验收口径的重构；③ 工具链版本被动升级。
- 以下三类**必须回到你这里**：① 增加范围（新页面/新功能）；② 交付形态变化（安装包、签名、更新通道）；③ 人日预计超基线 15% 以上。

---

## 8. 冻结与变更记录

| 版本 | 日期 | 变更 | 状态 |
|---|---|---|---|
| v1.0-final | 2026-12-11 | 初版定稿；回写三项明确裁决（J1 图片栈 / J2 导出首发 / J3 组牌器交互）与三项按建议通过（J4–J6）；基线冻结 | 🔒 冻结 |
| — | — | 后续变更在此追加，不改正文数字与范围 | — |

> 冻结口径：**估数以 §3 为准，排期与拆单以 §5 为准（含 buffer），范围以 §7 为准，验收以 §5 各期 Gate 与附录 C 为准**。§5 拆单与 §3 估数若有 1–2 人日出入，按 §5 执行、不回改 §3。

---

## 附录 A · 实测数据（可复算）

```powershell
# 规模
(Get-ChildItem app\src\main\java -Recurse -Filter *.kt).Count        # 127
(Get-ChildItem app\src\main\java -Recurse -Filter *.kt |
  ForEach-Object { (Get-Content -LiteralPath $_.FullName).Count } |
  Measure-Object -Sum).Sum                                            # 26865

# 平台耦合（导入 android.* 的文件数；androidx.* 非 Compose 另计）
(Get-ChildItem app\src\main\java -Recurse -Filter *.kt |
  Where-Object { Select-String -LiteralPath $_.FullName -Pattern '^import android\.' -Quiet }).Count   # 46

# 文案
[xml](Get-Content app\src\main\res\values\strings.xml -Raw) | ForEach-Object { $_.resources.string.Count }   # 468

# 关键 API 计数
$files = Get-ChildItem app\src\main\java -Recurse -Filter *.kt
($files | Select-String -Pattern 'LocalContext\.current' -AllMatches).Matches.Count   # 26
($files | Select-String -Pattern 'R\.string\.' -AllMatches).Matches.Count            # 556
```

| 指标 | 数值 |
|---|---|
| main .kt / 行 | 127 / 26,865 |
| test .kt / 行 | 107 / 17,049（104 纯 JVM） |
| 强平台耦合文件 | 58 / 18,033 行（`android.*` 46、`androidx.*` 非 Compose 45，并集） |
| `LocalContext.current` | 26 处 / 18 文件 |
| `AndroidViewModel` | 9 个（+2 个 `Application` 工厂） |
| `R.string.*` / `stringResource` | 556 / 348 |
| 唯一文案键 | 415（定义 468 ×3） |
| `GridCells.Fixed` 固定列 | 4 处（3 / 3 / 5 / 6） |
| `PullToRefreshBox` | 4 个路由 |
| `onLongClick` / `combinedClickable` | 16 / 7 |
| 导出绘制代码 | 1,049 行 |
| 导航 | 641 行 |
| 发布包（Android） | 4,006,504 B |

## 附录 B · Arco 关键文件索引（照抄清单）

| 用途 | 路径 |
|---|---|
| 桌面打包脚本（ZIP/图标裁剪/WiX 占位/jlink 模块） | `Arco/desktop/build.gradle.kts` |
| KMP 源集布局与依赖 | `Arco/shared/build.gradle.kts` |
| 窗口壳与尺寸裁剪 | `Arco/desktop/src/main/kotlin/com/gimw/arco/desktop/Main.kt` |
| 平台实现样板 | `Arco/shared/src/desktopMain/kotlin/.../{PlatformEnv,ArcoLog,QrImage}.desktop.kt` |
| **导出文件：另存为 / 导入 / 打开所在文件夹**（J2 指定参考） | `Arco/shared/src/desktopMain/kotlin/.../data/transfer/BackupFileIo.desktop.kt`（136 行；`FileDialog(SAVE/LOAD)` + 取消三态 + `writeBytes` 截断 + `Desktop.open` 定位） |
| **图片落盘：固定目录 + 防覆盖 + 定位**（J2 指定参考） | `Arco/shared/src/desktopMain/kotlin/.../ui/album/ImageAlbum.desktop.kt`（54 行；`~/Pictures/<APP>/...`、同名 `-1/-2` 递增、返回 `File` 句柄） |
| 凭据 DPAPI | `Arco/shared/src/desktopMain/kotlin/.../CredentialStore.desktop.kt`（432 行） |
| 迁移踩坑全记录 | `Arco/docs/ARCO-Windows版移植-最终报告-2026-10-17.md`（含附录 A–D） |
| 估算纪律 | `Arco/docs/ARCO-Windows移植-工作量估算不一致性说明-2026-10-16.md` |
| 桌面壳设计草案（含 10 项能力拆解） | `Arco/docs/ARCO-W7-桌面壳设计草案-2026-10-16.md` |

## 附录 C · Windows 首版验收清单（22 项，P3 用）

| # | 项 | 期望 |
|---|---|---|
| 1 | 冷启动 | 无 JRE 的机器解压即开，首屏 ≤3s |
| 2 | 窗口 | 可缩放、记忆尺寸位置、最小尺寸生效 |
| 3 | 单实例 | 二次启动聚焦原窗口，不开第二个 |
| 4 | 退出 | 关窗后无残留进程（任务管理器核对） |
| 5 | 高 DPI | 125% / 150% / 200% 下不模糊、不裁切 |
| 6 | 登录二维码 | 手机可扫；可另存为 PNG |
| 7 | 多账号 | 切换、重启后凭据仍有效 |
| 8 | 退出登录 | 本地密文与内存态一并清空 |
| 9 | GIF 卡面 | 逐帧播放；滚出屏幕暂停、滚回恢复 |
| 10 | 长列表 | 1,000+ 项滚动不掉帧（鼠标滚轮/拖滚动条） |
| 11 | 搜索/筛选 | 输入即响应，`Enter` 提交、`Esc` 清空 |
| 12 | 组牌加入 | 点击加入、右键移除、长按仍可用 |
| 13 | 卡组读写 | 保存/读取/分享码复制全部成功 |
| 14 | 宽窗网格 | 卡池 5/6 列随窗口宽度自适应，不出现巨型卡片 |
| 15 | 长图导出 | 三张图（角色/行动/卡组）均成功、无缺图 |
| 16 | 导出保真 | 与 Android 版逐像素比对：文字位置 ≤1px、配色一致 |
| 17 | 导出落盘 | 文件在选定目录；「打开所在文件夹」定位到该文件 |
| 18 | 检查更新 | 显示当前→最新版本，来源为镜像 |
| 19 | 更新下载 | ZIP 下载完成、sha256 校验通过、可打开文件夹 |
| 20 | 三语言 | 切换立即生效，含数据层文案（错误提示、段位名） |
| 21 | 主题 | 深/浅色跟随 Windows 设置（无需重启） |
| 22 | 代理环境 | 开着系统代理时更新仍可用（镜像链兜底） |
