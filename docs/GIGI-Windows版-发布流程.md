# GIGI Windows 版 · 发布流程

面向维护者。Android 与 Windows **同一次 Release、同一条清单**发布，别分两次发 —— 否则
`update.json` 的顶层（Android 旧口径）与 `platforms.windows` 会指向不同版本的资产。

相关文件：

| 文件 | 作用 |
| --- | --- |
| `version.properties` | **版本号唯一手写源**（`version.name` / `version.code`） |
| `desktop/packaging/README.txt` | 随包 README 模板，`@version@` 由构建注入 |
| `scripts/generate_update_manifest.py` | 生成双平台 `update.json`（纯 stdlib） |
| `.github/workflows/update-manifest.yml` | Release 发布后自动跑上面的生成器并提交清单 |
| `scripts/verify_*.py` | 打包回归闸（无桩绑定 / 运行时模块） |

---

## 1. 版本与资产

1. **只改一处版本**：根 `version.properties`

   ```properties
   version.name=1.0.5
   version.code=6
   ```

   被消费的地方（都自动派生，禁止手抄）：Android `versionName`/`versionCode`、桌面包名与 ZIP 目录名、
   运行时 `VersionConfig`、`update.json`。

2. **tag 必须等于 `v{version.name}`**（例：`v1.0.5`）。生成器会校验，不一致直接失败。

3. **一次 Release 附两个资产**，缺一不可：

   | 资产 | 命名要求 | 来源 |
   | --- | --- | --- |
   | Android 包 | 恰好一个 `*.apk`（通常 `app-release.apk`） | `app/build/outputs/apk/release/` |
   | Windows 绿色包 | 恰好一个文件名含 `windows` 的 `*.zip`，即 `GIGI-<version>-windows-x64.zip` | `desktop/build/greenZip/` |

   > 生成器对「缺一个」「多一个」都会失败并打印资产目录内容 —— 这是故意的：清单里的 size/sha256
   > 必须对应唯一一份真实文件。

---

## 2. 构建与打包回归闸

前置：

- JDK 21（`JAVA_HOME` 指向它，例：`C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot`）；
- `GRADLE_USER_HOME` 指到本机 Gradle 缓存；
- 关掉 Android Studio / 正在运行的 GIGI（运行中的 GIGI 会锁 `runtime\` 里的 DLL，jpackage 覆盖会失败）；
- Python 3（`python` 或 `py -3`，两个打包闸需要）。

```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot"
$env:GRADLE_USER_HOME="C:\Users\<你>\.gradle"

# Android release APK（签名环境变量见 app/build.gradle.kts）
.\gradlew.bat :app:assembleRelease --console=plain

# Windows 绿色 ZIP（app-image → 图标子集 → 压缩 → 体积断言）
.\gradlew.bat :desktop:packageGreenZip --console=plain

# 打包回归闸（必须全绿）
.\gradlew.bat :desktop:verifyGreenZip --console=plain
```

产物路径：

| 产物 | 路径 |
| --- | --- |
| APK | `app/build/outputs/apk/release/app-release.apk` |
| ZIP | `desktop/build/greenZip/GIGI-<version>-windows-x64.zip` |
| app-image（ZIP 的源目录，不入库） | `desktop/build/compose/binaries/main/app/GIGI/` |
| 图标子集 | `desktop/build/iconSubset/material-icons-extended-subset.jar` |

`:desktop:verifyGreenZip` 六道闸，任一道红都**不要发版**：

| 闸 | 断言什么 | 失败意味着 |
| --- | --- | --- |
| 体积 | ZIP ≤ 90 × 1024 × 1024 B（并打印最大的几个 jar） | 包体失控（多为误把完整 material-icons 打进去） |
| 图标子集 | 子集 < 2MB 且类数 > 0；ZIP 内恰好一个图标 jar，且大小等于子集 | 子集没生成 / 同名替换漏了（`GIGI.cfg` classpath 会找不到类） |
| 随包许可 | ZIP 顶层有非空 `LICENSE`、`NOTICE`，且 `README.txt` 仍提到这两个名字 | 随包 README 的许可承诺与包内容脱节（用户找不到许可证） |
| exe 图标 | `gigi.ico` 的 PNG 载荷原样出现在 `GIGI.exe` 里 | jpackage 忽略了 `iconFile`，exe 会是默认图标 |
| 无桩绑定 | `app/*.jar` 与 ZIP 里没有 `commonstubs` / `jvmstubs` | 把 Google 版 lifecycle/navigation 的桩打进了包（同包同名遮蔽真实现） |
| 运行时模块 | `app/*.jar` 引用的 JDK 模块都在 `runtime/release` 的 MODULES 里 | jlink 精简运行时缺模块 ⇒ 用户侧 `NoClassDefFoundError` |

当前基线（1.0.5，2026-12-13 第三轮 UI 闭环后）：ZIP 69,400,558 B（**重打包会因 ZIP 时间戳有几十字节差异，发布以工作流实测为准**）、图标子集 57,315 B / 18 类、随包 `LICENSE` 11,357 B + `NOTICE` 972 B、MODULES 9 个（含 `java.instrument`）；测试 1314 个（app 535 + shared 779），0 失败。新桌面布局（组牌器右侧栏 / 胜冠左侧栏）已在隔离桌面（豆包虚拟桌面/PIP）完成真窗复验；页面/子页残影、刷新按钮、5 种 DPI、浅色主题、最小窗底部 Tab、独立 hover、卡背下载落盘与重复点 tab 回根均已闭环。复检记录见 `.task/evidence/P5-skill-recheck/P5-产物复检.md`，操作坑见 `D:\Agent\skill\cmp-windows-green-build\references\gigi-windows-case-notes.md` §6.3。

---

## 3. Release 步骤

1. 推 tag：`v<version.name>`（与 `version.properties` 一致）。
2. 在 GitHub 建 Release，**附上两个资产**（APK + `GIGI-<version>-windows-x64.zip`），写好正文
   （正文会原样进 `update.json` 的 `body`）。
3. **Publish release**（不要勾 pre-release：勾了工作流不会跑）。
4. `update-manifest.yml` 自动执行：
   - `gh release download` 拉两个资产到 `.manifest/`；
   - `gh release view --json body,publishedAt` 取正文与发布时间（写文件，不经 shell 表达式）；
   - 跑 `scripts/generate_update_manifest.py` 生成 `update.json`；
   - 由 `github-actions[bot]` 提交（无变化则跳过），`git pull --rebase origin main` 后 push。
5. 核对提交（这步别省）：

   ```powershell
   git pull --ff-only; Get-Content update.json
   ```

   - 顶层 `versionName` / `versionCode` = 本次版本，`downloadUrl` 指向 **APK**；
   - `platforms.android` 与顶层逐字段相等；
   - `platforms.windows.downloadUrl` 指向 **`GIGI-<version>-windows-x64.zip`**；
   - `platforms.windows.size` 与 `sha256` 与 Release 里的 ZIP 一致（对照发布页文件大小 / 本地
     `Get-FileHash -Algorithm SHA256`）；
   - `publishedAt` 非空。

本地想演练清单生成（不入库）：

```powershell
python scripts/test_generate_update_manifest.py   # 自测（全 PASS 才继续）
python scripts/generate_update_manifest.py --assets-dir .manifest --tag v1.0.5 `
  --body-file .manifest/body.md --published-at 2026-12-12T10:00:00Z `
  --repo Depolarization/GIGI2 --output build/manifest-preview/update.json
```

---

## 4. 发布后验证

| 验证项 | 期望 |
| --- | --- |
| Android 老客户端（只读顶层） | 有更新提示，下载的是 APK，安装正常 |
| Android 新客户端 | 同样读顶层（`platforms.android` 与顶层等价） |
| 桌面「检查更新」 | 读到 `platforms.windows`，下载 `GIGI-<version>-windows-x64.zip` |
| 缺 `platforms.windows`（模拟：本地改清单只留顶层） | 桌面**必须报可读错误**（「暂无 windows 平台版本」类提示），**绝不能回落到 APK** |
| 下载完整性 | 下载完成后 sha256 校验通过（不通过会自动删包重试/报错） |

> 桌面把 APK 当 Windows 包下载是事故级错误 —— 这条由 `UpdateManifestFixtureTest` 的
> `windows never falls back to the apk` 长期守着。

---

## 5. 回滚 / 热修

- **不重用版本号**：已发布的 `v1.0.5` 永远是 1.0.5。要修就升 `version.name`（如 1.0.6）+ 新 tag，
  否则客户端「已是最新」判定会错乱、GitHub 也不允许覆盖同名 Release 资产（只能先删再传，很脏）。
- 紧急情况可以手工改 `update.json`（例：资产传错、需要临时指回上一版）。字段模板：

  ```json
  {
    "versionName": "1.0.5",
    "versionCode": 6,
    "body": "…",
    "downloadUrl": "https://github.com/<owner>/<repo>/releases/download/v1.0.5/app-release.apk",
    "publishedAt": "2026-12-12T10:00:00Z",
    "sha256": "<APK 的 64 位小写 hex>",
    "size": 4403121,
    "platforms": {
      "android": { "…": "与顶层同值" },
      "windows": {
        "versionName": "1.0.5",
        "versionCode": 6,
        "body": "…",
        "downloadUrl": "https://github.com/<owner>/<repo>/releases/download/v1.0.5/GIGI-1.0.5-windows-x64.zip",
        "publishedAt": "2026-12-12T10:00:00Z",
        "sha256": "<ZIP 的 64 位小写 hex>",
        "size": 69270535
      }
    }
  }
  ```

  校验命令（改完必跑）：

  ```powershell
  python -c "import json;d=json.load(open('update.json',encoding='utf-8'));a={k:v for k,v in d.items() if k!='platforms'};assert a==d['platforms']['android'];assert d['platforms']['windows']['downloadUrl'].endswith('.zip');print('OK', d['versionName'], d['platforms']['windows']['size'])"
  ```

  **手改纪律**：`platforms.windows` 里绝不能填 APK 的 URL / size / sha256；顶层绝不能改成 ZIP
  （老客户端会拿 ZIP 当 APK 装）。手改只是临时止血，下一次正常发版会被工作流覆盖。

---

## 6. 干净机验收清单（发布前）

在一台**没装过 GIGI、PATH 里没有 Java** 的干净 Windows 10/11 x64 上：

- [ ] `%APPDATA%\GIGI` 不存在（空账户）
- [ ] 解压 ZIP，目录名是 `GIGI-<version>-windows-x64`，里面能看到 `GIGI.exe` / `app\` / `runtime\` / `LICENSE` / `NOTICE` / `README.txt`
- [ ] 双击 `GIGI.exe` 正常启动（无「缺少 JDK / 缺少 DLL」报错）；首次有 SmartScreen 提示
- [ ] 扫码登录成功；重启程序免扫码
- [ ] 五个 tab 都能进：首页 / 排行榜 / 图鉴 / 卡牌统计 / 我的
- [ ] 图鉴 GIF 卡面能动；卡面/卡背另存到 `%USERPROFILE%\Pictures\GIGI`
- [ ] 组牌器可加入/移除（右键菜单）、分享码导入导出可用
- [ ] 统计长图导出、卡组图导出各一次，文件能打开
- [ ] 检查更新读到 `platforms.windows` 且下载的是 ZIP
- [ ] 关闭窗口：无导出/下载时直接退出；有导出/下载时弹确认框，取消后程序仍在
- [ ] 退出后任务管理器里没有残留 `GIGI.exe`
- [ ] 卸载：删解压目录 + 删 `%APPDATA%\GIGI`，系统无残留（不写注册表、无后台服务）
- [ ] 文案自查：Release 正文与 `announcement.json` 不含任何 Markdown 标记（见 §7）

---

## 7. 文案规范（发布纪律，D5 决策）

客户端**不解析、也不清洗** Markdown：`update.json` 的 `body`、`announcement.json` 的 `title`/`body`
都由 `Text` 直接渲染。上游一旦写入标记，两端会把这些符号原样显示出来 —— 所以约束落在**发布侧**，
不是代码侧。

| 字段 | 来源 | 禁止 | 换行 | 链接 |
| --- | --- | --- | --- | --- |
| `update.json` → `body`（及 `platforms.*.body`） | GitHub Release 正文 | `**`、单个 `*`、`#` 标题、`- ` 列表、`> ` 引用、代码围栏（三个反引号）、行内反引号 | 只用真实换行（`\n`） | 放 `downloadUrl`/Release 页，不写 `[文字](url)` |
| `announcement.json` → `title` | 手写 | 同上（标题尤其不要加标记） | 标题不换行 | — |
| `announcement.json` → `body` | 手写 | 同上 | 只用 `\n` | 走同条目的 `url` 字段 |
| GitHub Release notes | Release 页 | 同上（它会被抓成 `body`） | 只用换行 | 直接贴裸 URL |

- **要分段**：用空行（`\n\n`），不要用 `####`；**要强调**：用中文书名号/引号或大写，不要 `**`。
- `announcement.json` 的 `url` 与 `update.json` 的 `downloadUrl` 由程序处理，用户看到的是可点文本。
- 检查命令（发版前手跑，命中即改；判据是「出现 Markdown 标记特征」）：

  ```powershell
  # 命中任意一行都不要发版（announcement.json 为空数组时只会输出 update.json 的结果）
  $marks = @('**', '# ', '- ', '> ', '```', '`')
  Select-String -Path update.json,announcement.json -SimpleMatch -Pattern $marks |
    Select-Object Path, LineNumber, Line
  ```

  > 命中后按上表改文案，**不要**在客户端加解析器来"兼容"标记。
  > 存量说明：`update.json` 里 1.0.4 的 `body` 已带 `- ` 列表（历史正文），属已发布内容，
  > 不改写历史；本条纪律从**下一次发版**起执行 —— 新 Release 正文不要再写列表符号。

