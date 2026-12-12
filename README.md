<div align="center">

<img src="docs/img/icon-preview.png" width="240" alt="GIGI 图标" />

# GIGI

**七圣召唤赛事助手 · Android · Windows 双端**

玩家战绩查询 · 卡面图鉴 · 多语言 · 自动更新

</div>

---

## 这是什么

GIGI 是一款为《原神》「七圣召唤」（Genius Invokation TCG）赛事玩家做的工具，Android 与 Windows 双端：

- **战绩查询**：输入玩家 UID，查看公开赛事战绩与段位。
- **卡面图鉴**：浏览全部角色牌、行动牌、装备牌、事件牌、支援牌、魔物牌；**包含 GIF 动图卡面**。
- **多语言**：简中 / 繁中 / 英文三语随系统切换。
- **自动更新**：内置 GitHub Releases 更新检查（Android 走 APK，Windows 走绿色 ZIP）。

> ⚠️ 本应用**不抓取个人账号凭据**。卡面/战绩数据来自七圣赛事站与米游社公开接口；登录凭据仅保存在本机
> （Android 为 Keystore 加密区，Windows 为 DPAPI 加密的 `%APPDATA%\GIGI`）。

## 截图

> 桌面图标、卡面图鉴、关于对话框三处实机截图位如下，由真机补图后替换。

| 桌面图标 | 主页 / 卡面图鉴 | 关于对话框 |
| :---: | :---: | :---: |
| （占位） | （占位） | （占位） |
| 新图标：亮绿渐变背景 + 五角星 + 金色圆点 | 卡面 GIF 动图正常播放 | 「检查更新」「关闭」两按钮，无挤压 |

## 技术栈

| 项 | 选型 |
| --- | --- |
| 语言 | Kotlin（Kotlin Multiplatform：Android + Windows 桌面） |
| UI | Jetpack Compose · Material 3；桌面端用 **Compose Multiplatform 1.8.2**，与 Android **共享同一份 `shared/` UI** |
| 图片 | Coil 3.2.0（Android 含 `coil-gif` 解码器；桌面 GIF 走 Skia 逐帧解码） |
| 异步 | Kotlin Coroutines · Flow · StateFlow |
| 网络 | OkHttp · kotlinx.serialization |
| 签名 | 本地 keystore（gradle 环境变量注入） |
| 最低 Android | API 24 (Android 7.0) |
| 目标 Android | API 36 (Android 16) |
| 桌面目标平台 | Windows 10 / 11 x64（绿色 ZIP，自带精简运行时） |

## 主要功能

### 🎴 卡面图鉴（含 GIF）
全部卡面由 Coil 3 统一加载：Android 侧 `GigiApp : SingletonImageLoader.Factory` 注册
`GifDecoder.Factory()`（coil3 也不走 ServiceLoader，必须显式接线）；桌面侧同一个单例工厂，
动图走 Skia 逐帧解码（`coil-gif` 3.2.0 只有 Android 产物）。

### 🖥️ Windows 版
Releases 页下载 **`GIGI-<version>-windows-x64.zip`**，解压后进入 `GIGI-<version>-windows-x64`
文件夹，双击 `GIGI.exe` 即可 —— 绿色免安装，**不需要装 JDK**（包里自带精简运行时）。

- 数据目录：`%APPDATA%\GIGI`；另存的图片在 `%USERPROFILE%\Pictures\GIGI`。
- 卸载 = 删解压目录 + 删 `%APPDATA%\GIGI`，不写注册表。
- 与 Android **登录态不互通**（首次需重新扫码），战绩/卡组随账号自动同步。
- 未签名程序：首次启动 SmartScreen 会提示「已保护你的电脑」→「更多信息」→「仍要运行」。
- 更新下载的是新的 ZIP，需**退出程序后**覆盖解压（运行中 runtime 里的 DLL 被占用）。
- Java 不读 Windows 系统代理：需要代理时设置 `HTTP_PROXY` / `HTTPS_PROXY` 或走 TUN 模式。

详见：[发布流程](docs/GIGI-Windows版-发布流程.md) · [已知差异](docs/GIGI-Windows版-已知差异.md)。

### 🏅 段位识别
原实现是硬编码中文 `when` 分支，接口随语言返回英文段位名时会全部落空。
现改为中英双语查表（黄铜/Brass、星银/Silver、赤金/Gold、影幻/Phantom），
查不到时回落原始值而非空白。

### 🌍 三语
- `values/strings.xml`（简体中文）
- `values-zh-rTW/strings.xml`（繁体中文）
- `values-en/strings.xml`（English）

### 🔄 自动更新
关于对话框 → 「检查更新」→ 结果以独立弹窗呈现（含新版本号 / release notes / 下载按钮）；
检查期间按钮禁用，避免重复触发。

清单是仓库里的 `update.json`：顶层字段是 Android 旧口径（老客户端只读顶层、无感），
`platforms.android` / `platforms.windows` 分别指向 APK 与 Windows ZIP。取不到本平台分区时
**报可读错误**，绝不把 APK 当 Windows 包推给用户。清单由 Release 工作流自动生成（见 `docs/`）。

### 🎨 图标几何单一来源
所有图标几何（星外径/内径、圆点位置、背景渐变）由 `tools/gen_launcher_icon.py`
统一维护；同一份几何同步产出：
- `mipmap-*/ic_launcher{,_round}.png`（5 档密度）
- `drawable/ic_launcher_foreground.xml`（adaptive icon 前景层，Android 8+ 实际使用）
- `drawable/ic_launcher_monochrome.xml`（Android 13+ themed icon）

> ⚠️ 改形状务必改脚本后重跑，**禁止手改矢量层**——
> 否则必然与位图层漂移（V10-E 已踩过：旧 `ic_launcher_foreground.xml`
> 仍带白框，导致用户真机看到的图标形状与 PNG 不一致）。

## 安装

- **Android**：从 [Releases](../../releases) 页下载 `app-release.apk`，安装到 Android 7.0+ 设备。
- **Windows**：从 [Releases](../../releases) 页下载 `GIGI-<version>-windows-x64.zip`，解压即用（见上面「Windows 版」）。

> 启用「未知来源安装」即可。首次打开若提示更新权限，请允许。

## 构建（开发者）

> 版本号只有一处手写源：根 `version.properties`（`version.name` / `version.code`）。
> Android 的 `versionName`、桌面包名、`update.json` 都由它派生，**不要另外手抄版本号**。

```bash
# Debug
./gradlew assembleDebug

# Release（需要签名环境变量，参见 app/build.gradle.kts）
export GIGI_STORE_PASSWORD=...
export GIGI_KEY_ALIAS=...
export GIGI_KEY_PASSWORD=...
./gradlew assembleRelease

# 单元测试
./gradlew testDebugUnitTest

# Windows 绿色 ZIP + 打包回归闸（体积 ≤90MB / 图标子集 / 随包 LICENSE+NOTICE / exe 图标 / 无桩 / 运行时模块）
./gradlew :desktop:packageGreenZip
./gradlew :desktop:verifyGreenZip
# 产物：desktop/build/greenZip/GIGI-<version>-windows-x64.zip

# 重新生成图标（改 tools/gen_launcher_icon.py 后；桌面 ico 由 scripts/make_icon.py 从同一张 PNG 生成）
python tools/gen_launcher_icon.py
python scripts/make_icon.py
```

Windows 侧前置：JDK 21（`JAVA_HOME` 指向它）、`GRADLE_USER_HOME` 指到你的 Gradle 缓存、
打包前关掉正在运行的 GIGI（会锁 `runtime\` 里的 DLL）。绿色 ZIP 有 **90MB 体积预算**，
超了 `packageGreenZip` 会直接失败并打印最大的几个 jar —— 别靠删功能/资源去凑。

## 目录结构（核心）

```
app/src/main/java/com/gigi/tcg/
├── GigiApp.kt                  # Application；SingletonImageLoader.Factory 在此注册 GIF 解码
├── MainActivity.kt
├── ui/
│   ├── about/                  # 关于页 + UpdateState（查询终态判定）
│   └── dialogs/about/          # AboutDialog（V10-B 互斥结果弹窗）
├── data/                       # 数据层
├── di/                         # AppContainer
└── i18n/                       # LocaleStrings

shared/                         # KMP：Android 与 Windows 共享的 UI / 数据 / 导出渲染
├── src/commonMain/             #   跨端通用代码（字符串资源也在 composeResources/）
├── src/jvmSharedMain/          #   双端共用 JVM 实现（ViewModel、导出布局、平台分区解析）
├── src/androidMain/            #   Android 侧实现（Keystore、相册）
└── src/desktopMain/            #   桌面侧实现（DPAPI、Skia、FileDialog、JNA、关窗保护）

desktop/                        # Windows 壳：窗口装配 + 绿色 ZIP 打包（jpackage + 图标子集）
├── src/main/kotlin/…/Main.kt   #   单实例 / DPI / 关窗 / --ui-probe / --instance-probe
└── packaging/                  #   README 模板（@version@ 注入）、gigi.ico

scripts/                        # 打包与发布工具（Python）：ico 生成、update.json、两道打包回归闸
tools/gen_launcher_icon.py      # 图标几何单一来源（4x 超采样 + 矢量 XML）
app/src/main/res/values{,-en,-zh-rTW}/strings.xml
```

## 致谢

- 卡牌数据与卡面图片来自米游社七圣 Wiki；
- 战绩接口基于七圣赛事站公开数据；
- 段位 / 卡牌类型术语按业界通用译名（非官方）。

## 许可

Apache License 2.0（仓库内 `LICENSE`；第三方版权与免责声明见 `NOTICE`）。Windows 绿色包会把这两份文件
一并放在解压后的顶层目录。