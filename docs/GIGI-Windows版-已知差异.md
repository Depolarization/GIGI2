# GIGI Windows 版 · 已知差异

Android 与 Windows 共用同一份 `shared/` UI 与同一套数据层，所以**语义对齐**；差异集中在
平台能力、导出渲染的口径，以及几处桌面专属交互。下表是当前 1.0.5 的事实清单。

> 口径说明：表中「实测」指本机无头/离屏取证得到的数值（证据路径见文末）；
> 标「待确认」的是**产品/设计尚未拍板**的点，不要当作用户已确认的结论引用。

| # | 领域 | Android | Windows | 影响 | 处理 |
| --- | --- | --- | --- | --- | --- |
| 1 | 登录态 | 凭据存 Android Keystore 加密区 | 凭据存 `%APPDATA%\GIGI`，DPAPI 加密（仅当前 Windows 账户可解） | 两端登录态**不互通**：手机登录过，桌面首次仍要重新扫码；反之亦然 | 已写入随包 README 与根 README；不做账号迁移（战绩/卡组随账号自动同步） |
| 2 | 统计长图尺寸 | 双栏（同场景实测高度约 2915px；`colsPerBand=2`） | 1080 定宽、96+ 行动牌**单栏** ⇒ 实测可到 **1080×18965px**（`real-action.png`） | 一份 96 张行动牌的统计长图，桌面高度是 Android 的 6 倍以上，载入/分享都不便携 | **待产品确认是否接受**。若要改，方向是「按行数把长表折双栏」或「桌面单独出 750 宽」，属渲染模型改动，不在 1.0.5 范围 |
| 3 | 卡组图页脚 | 只有 UID 行 | 页脚多一行品牌：`GIGI 1.0.5（6） · 七圣召唤 · 2026-12-12`（`DeckImageModel.footerBrandLine`，代码注释写明「桌面临加」） | 两端同卡组的导出图页脚不一致 | **当前保留，可去掉**（删掉 `footerBrandLine` 的赋值即可，不涉及布局）。是否保留待确认 |
| 4 | 卡组图尺寸 | 750 宽基准（实测 750×1336） | 1080 宽（实测 1080×2215） | 同一套卡组的导出图尺寸不同，并排对比时观感差异明显 | 有意为之（桌面屏幕更大、1080 更清晰）；如需与 Android 一致需改导出 spec |
| 5 | 静态图加载 | Coil 3.2.0（KMP 栈） | Coil 3.2.0（同一套栈，共用 OkHttp 连接池） | 无 | — |
| 6 | GIF 卡面 | `coil-gif` 3.2.0 的 `GifDecoder`（`GigiApp : SingletonImageLoader.Factory` 显式注册） | `coil-gif` 3.2.0 **只有 Android 产物**，桌面走 `SkiaAnimatedGif`（Skia 逐帧解码） | 两端解码器不同；极端畸形 GIF 的容错路径不完全一致 | 桌面解码失败画占位图（`runCatching` 兜住），不崩；有 `GifCodecTest` / `GifAnimationTest` 守着 |
| 7 | 右键菜单 | 长按（`combinedClickable`） | 桌面基线是**右键菜单**（复用同一批动作），长按逻辑仍在 | 两端手势不同，说明文档需分开写 | 已按 J3 基线实现（加入/移除/查看详情、复制分享码等）；Android 长按行为未改 |
| 8 | 键盘 | 软键盘 IME（搜索/完成） | 硬件 Enter 提交、Esc 清空/取消；Tab 走默认焦点链 | 桌面无 IME 动作，必须接硬件键，否则搜索框按 Enter 没反应 | 已实现（`desktopKeyHandling`，桌面门控，Android 不挂该 modifier） |
| 9 | 深色模式 | 跟随系统（`isSystemInDarkTheme`） | 跟随 Windows「应用模式」：轮询注册表 `AppsUseLightTheme`（2s） | 桌面切换深浅无需重启；导出图仍用固定色板（不受影响） | 已实现 |
| 10 | 多开 | 系统天然单实例（前台 Activity） | Mutex 单实例：二次启动只聚焦已开窗口，不开第二窗 | 无（体验对齐） | 已实现（`Local\GIGI-SingleInstance`） |
| 11 | 文件选择器 | 系统 SAF 选择器 | AWT `FileDialog`（另存为对话框） | 桌面是原生另存对话框，没有 SAF 的「最近使用」等 | 已实现；导出后 toast 提示落点 |
| 12 | 更新通道 | APK（`update.json` 顶层 / `platforms.android`） | 绿色 ZIP（`platforms.windows`） | 桌面更新是**下载 ZIP + 手动退出覆盖解压**，不是自动替换 | 已实现；桌面绝不回落到 APK（有单测守着）。自动替换安装留后续 |
| 13 | 系统代理 | 走系统网络栈（一般能吃到系统代理） | Java 不读 Windows「Internet 选项」代理 | 必须走代理才能联网的用户，桌面版首次可能「检查更新失败/登录失败」 | 文档写明：设 `HTTP_PROXY` / `HTTPS_PROXY` 或使用 TUN 模式；不内置代理设置页 |
| 14 | 图片另存 | 系统相册（MediaStore） | `%USERPROFILE%\Pictures\GIGI`（按类别分目录：二维码 / 技能图标…，同名追加 `-1/-2`） | 目录不同，文档需分别写 | 已实现（`DesktopImageSaver`） |
| 15 | 窗口/DPI | 无（全屏） | 默认尺寸按工作区裁剪（0.9 系数，最小 960×640），175% 缩放屏实测 1280×779 | 高 DPI 下窗口仍可完整显示（不越界），但字体会随系统缩放变大 | 已实现（`clampWindowSize` + `--ui-probe`）；125/150/200% 目视留干净机验收 |
| 16 | 关窗保护 | 无（进程被杀不丢已写文件） | 有导出/下载时关窗先确认，确认后取消任务并最多等 3s | 桌面多一步确认；导出中途取消会删 `.part` | 已实现（`DesktopWorkRegistry` + `confirmAndDrainClose`） |

## 证据与出处（本机可复核）

| 结论 | 出处 |
| --- | --- |
| 统计长图 1080×18965（96 行动牌单栏） | `.task/evidence/P2-1/real-action.png`（1080×18965）；`desktop-long-action.png`（1080×5315，96 行） |
| Android 同场景双栏 ≈2915px | `.task/evidence/P2-1/probe.log`：`PROBE layout(long-action) androidNatural=1169x2915 … androidColsPerBand=2 desktopColsPerBand=1` |
| 卡组图 750×1336 / 1080×2215 | 同上 probe.log：`PROBE ref kind=deck-export android=750x1336 desktop=1080x2215` |
| 卡组图页脚品牌行 | `shared/src/jvmSharedMain/.../ui/export/DeckImageModel.kt` 的 `footerBrandLine`（注释「桌面临加」） |
| 桌面 GIF 走 Skia | `shared/src/desktopMain/.../ui/components/SkiaAnimatedGif.kt` + `PlatformRemoteImage.desktop.kt` |
| 图片另存目录 | `shared/src/desktopMain/.../ui/platform/DesktopImageSaver.kt`（`~/Pictures/GIGI/<类别>`） |
| 单栏阈值（行动牌 >60 行才双栏、角色牌恒单栏） | `shared/src/jvmSharedMain/.../ui/screens/cardstats/StatsExportSpec.kt` |
| ZIP 体积 / 图标子集 / 运行时模块 / 随包许可 | `.task/evidence/P3-6/verifyGreenZip.stdout.log`（1.0.5 重打包后 ZIP 约 69.27MB / 69,270,535 B，重打包有几十字节时间戳差异；`LICENSE` 11,357 B + `NOTICE` 972 B） |

## 待确认清单（需产品/设计拍板）

1. 统计长图在桌面上允许到 18965px 高吗？是否要把长行动牌表折双栏（或桌面单独 750 宽出图）。
2. 卡组图页脚那行品牌（版本 · 七圣召唤 · 日期）保留还是去掉。
3. 桌面更新是否要做「退出后自动替换」（当前是下载 ZIP + 手动覆盖）。
4. 桌面是否需要内置代理设置页（当前只支持环境变量 / TUN）。
