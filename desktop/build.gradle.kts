import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // P1 起 shared 的 ViewModel 会走 `Dispatchers.Main`，桌面 JVM 无主调度器 provider ⇒
    // 缺 kotlinx-coroutines-swing 会 "Module with the Main dispatcher is missing"。
    // 版本对齐运行时已收敛的 core 1.8.1，不新增版本轴。
    runtimeOnly("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
}

// P1-5：版本号唯一手写源 = 仓库根 `version.properties`（与 :app 的 defaultConfig、:shared 生成的
// VersionConfig 同一份值）。绿色 ZIP 目录名与 jpackage packageVersion 都读它，禁止再手写。
val rootVersionProps = Properties().also { props ->
    rootProject.file("version.properties").inputStream().use { input -> props.load(input) }
}
val gigiVersionName = rootVersionProps.getProperty("version.name").trim()

// org.jetbrains.compose 自带 `run` 任务，故不额外套 Gradle 的 application 插件（否则 run 重名冲突）
compose.desktop {
    application {
        mainClass = "com.gigi.tcg.desktop.MainKt"
        nativeDistributions {
            packageName = "GIGI"
            packageVersion = gigiVersionName
            // spec §5 P0：只做 jpackage --type app-image ⇒ targetFormats 只留 AppImage。
            // 不放 Msi/Exe：① 不做安装包；② 会把根任务 `:downloadWix` 拉进任务图，
            // 其 offline 守卫在 onlyIf 阶段直接抛异常。空集合插件会报 "Collection is empty"，
            // 所以「只要 app-image」必须显式写 AppImage。
            targetFormats(TargetFormat.AppImage)
            // 🔴 jlink 精简运行时默认模块清单不含 jdk.unsupported，而 coroutines（及
            //    datastore-preferences-core 路径上的 protobuf-lite）引用 `sun.misc.Unsafe` ⇒
            //    绿色 ZIP 一碰 DataStore 就 NoClassDefFoundError。此坑只在 jlink 运行时暴露：
            //    `:desktop:run` 走完整 JDK 永远复现不了 ⇒ 凡改 runtime 模块集必须用 ZIP/exe 复验。
            modules("jdk.unsupported")
            // P3-1：kotlinx-coroutines 的 AgentPremain（-javaagent 调试钩子）引用 java.lang.instrument。
            // 我们从不挂 agent，理论上可以不带；但少一个模块 = 一条「只在 jlink 运行时炸」的暗雷，
            // 而它只值几十 KB（ZIP 有 20MB 余量）⇒ 带上，让 verify_runtime_modules.py 保持零豁免。
            modules("java.instrument")
            // P3-1：exe 图标。源图 = Android 的 192×192 启动图标，scripts/make_icon.py 生成
            // 16/32/48/256 四档 PNG 内嵌 ICO（Windows Vista+ 支持，jpackage 原样塞进 RT_ICON）。
            windows {
                iconFile.set(project.file("packaging/gigi.ico"))
            }
        }
    }
}

// ============ P0-A 绿色 ZIP（免安装、含自带运行时） ============
// 链路：createDistributable（= jpackage --type app-image：目录 + jlink 精简运行时 + exe 启动器）
//       → packageGreenZip（app-image 目录 + README.txt ⇒ GIGI-<版本>-windows-<arch>.zip）。
// 产物只落 desktop/build/… 下，**不入库**。
// 🔴 P0 暂不做 material-icons 子集裁剪（P3 再做），故不抄 Arco 的 subsetMaterialIconsJar 任务。

// 🔴 WiX 占位目录：插件在 Windows 上**无条件**把 `wixToolsetDir` 声明成 jpackage 任务的输入，
//   但 WiX 只有 MSI/EXE 才真用到 ⇒ app-image 根本不碰它。为满足「输入目录必须存在」的校验，
//   建一个空目录占位，省得为打绿色包去下载 WiX（不做安装包 + 本机全程 --offline）。
val wixPlaceholder = tasks.register("prepareWixPlaceholder") {
    group = "distribution"
    description = "为空目录的 WiX 输入占位（app-image 不使用 WiX）"
    val dir = rootProject.layout.buildDirectory.dir("wix311")
    outputs.dir(dir)
    doLast { dir.get().asFile.mkdirs() }
}
// 依赖方向必须是「占位任务 → jpackage 任务」：Gradle 在执行前就快照/校验输入，用 doFirst 补目录来不及。
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }
    .configureEach { dependsOn(wixPlaceholder) }

val appImageDir = layout.buildDirectory.dir("compose/binaries/main/app/GIGI")
val greenArch = when (val osArch = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x64"
    else -> osArch
}
val greenDirName = "GIGI-$gigiVersionName-windows-$greenArch"

// ============ P3-1 绿色包体积预算 / 图标子集 / README 版本化 / 回归闸 ============
// 预算：90MB（105MB → 裁剪 material-icons-extended 后实测见 .task/progress/P3-1.md）
val greenZipBudgetBytes = 90L * 1024 * 1024
val iconsJarPattern = Regex("""material-icons-extended-.*\.jar""")
val iconsMarker = "androidx/compose/material/icons/".toByteArray(Charsets.US_ASCII)

/** 在字节里找 ASCII 模式（常量池 UTF8 就是裸 ASCII，不需要真解析 class） */
fun indexOfBytes(hay: ByteArray, needle: ByteArray, from: Int): Int {
    if (needle.isEmpty()) return -1
    var i = from
    val last = hay.size - needle.size
    while (i <= last) {
        var j = 0
        while (j < needle.size && hay[i + j] == needle[j]) j++
        if (j == needle.size) return i
        i++
    }
    return -1
}

/**
 * 扫一个 jar 里所有 class 的字节，抓 `androidx/compose/material/icons/<config>/<Name>Kt` 形态的引用。
 * 只按「类名存在性」过滤（见 subsetMaterialIcons），所以这里宁可多抓，不猜语义。
 */
fun iconClassRefs(jar: File): Set<String> {
    val refs = mutableSetOf<String>()
    ZipFile(jar).use { zf ->
        for (entry in zf.entries()) {
            if (!entry.name.endsWith(".class")) continue
            val bytes = zf.getInputStream(entry).use { it.readBytes() }
            var cursor = 0
            while (true) {
                val at = indexOfBytes(bytes, iconsMarker, cursor)
                if (at < 0) break
                val sb = StringBuilder()
                var i = at
                while (i < bytes.size) {
                    val ch = (bytes[i].toInt() and 0xff).toChar()
                    if (ch.isLetterOrDigit() || ch == '/' || ch == '_' || ch == '$') {
                        sb.append(ch)
                        i++
                    } else {
                        break
                    }
                }
                val name = sb.toString()
                if (name.length > iconsMarker.size) refs += name
                cursor = if (i > at) i else at + 1
            }
        }
    }
    return refs
}

// ---- A/C：README 版本化（版本号只认 version.properties）+ 图标子集 ----
val generatedReadme = layout.buildDirectory.file("packaging/README.txt")
val generateReadme = tasks.register<Copy>("generateReadme") {
    group = "distribution"
    description = "把 packaging/README.txt 模板里的 @version@ 换成 version.properties 的值"
    from(file("packaging/README.txt"))
    into(layout.buildDirectory.dir("packaging"))
    // 用 ReplaceTokens 而不是 expand：README 里有 D:\GIGI、%APPDATA% 这类字符，
    // Groovy 模板引擎会把反斜杠当转义符直接解析失败
    filter(
        org.apache.tools.ant.filters.ReplaceTokens::class,
        "tokens" to mapOf("version" to gigiVersionName),
    )
    filteringCharset = "UTF-8"
}

val iconSubsetJar = layout.buildDirectory.file("iconSubset/material-icons-extended-subset.jar")
val iconSubsetReport = layout.buildDirectory.file("iconSubset/report.txt")

val subsetMaterialIcons = tasks.register("subsetMaterialIcons") {
    group = "distribution"
    description = "按 app-image 里真实引用裁剪 material-icons-extended（36MB → <2MB）"
    dependsOn("createDistributable")
    val appDir = appImageDir.map { it.dir("app") }
    inputs.dir(appDir)
    outputs.file(iconSubsetJar)
    outputs.file(iconSubsetReport)
    doLast {
        val dir = appDir.get().asFile
        val jars = dir.listFiles { f -> f.isFile && f.name.endsWith(".jar") }
            ?: throw GradleException("读不到 app-image/app：$dir（先跑 createDistributable）")
        val iconsJar = jars.singleOrNull { iconsJarPattern.matches(it.name) }
            ?: throw GradleException("app-image/app 里应当恰好一个 material-icons-extended*.jar，实际=" +
                jars.filter { iconsJarPattern.matches(it.name) }.joinToString { it.name })
        val others = jars.filter { it !== iconsJar }

        val referenced = others.flatMap { iconClassRefs(it) }.toMutableSet()
        // 引用可能落在内部类（`...AddKt$xxx`）上：outer 与它的所有 $ 内部类一起保留
        val allClassNames = ZipFile(iconsJar).use { zf ->
            zf.entries().asSequence()
                .filter { it.name.endsWith(".class") }
                .map { it.name.removeSuffix(".class") }
                .toList()
        }
        val keep = allClassNames.filter { name ->
            referenced.any { ref -> name == ref || name.startsWith("$ref$") }
        }.toSet()
        if (keep.isEmpty()) {
            throw GradleException(
                "图标子集为空：扫了 ${others.size} 个 jar 的常量池都没抓到 ${String(iconsMarker)} 引用 —— " +
                    "要么真的没用图标（那就该删依赖），要么扫描口径坏了。拒绝产出空子集。",
            )
        }

        val out = iconSubsetJar.get().asFile
        out.parentFile.mkdirs()
        var copied = 0
        ZipOutputStream(out.outputStream().buffered()).use { zos ->
            ZipFile(iconsJar).use { zf ->
                for (entry in zf.entries()) {
                    if (!entry.name.endsWith(".class")) continue
                    if (entry.name.removeSuffix(".class") !in keep) continue
                    zos.putNextEntry(ZipEntry(entry.name))
                    zf.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                    copied++
                }
            }
        }
        val report = buildString {
            appendLine("source       = ${iconsJar.name} (${iconsJar.length()} B)")
            appendLine("all classes  = ${allClassNames.size}")
            appendLine("referenced   = ${referenced.size} (across ${others.size} jars)")
            appendLine("kept classes = $copied")
            appendLine("subset jar   = ${out.name} (${out.length()} B)")
            appendLine("kept names   = " + keep.sorted().joinToString { it.substringAfterLast('/') })
        }
        iconSubsetReport.get().asFile.also { it.parentFile.mkdirs() }.writeText(report)
        print(report)
        if (out.length() >= 2L * 1024 * 1024) {
            throw GradleException("图标子集仍然 ≥2MB（${out.length()} B）：扫描口径可能没命中去重")
        }
    }
}

/** zip 里最大的几个 jar —— 体积超了要能立刻看出是谁 */
fun topJarShare(zip: File, take: Int = 6): List<String> =
    ZipFile(zip).use { zf ->
        zf.entries().asSequence()
            .filter { it.name.endsWith(".jar") }
            .sortedByDescending { it.size }
            .take(take)
            .map { entry -> "  ${entry.size / 1024 / 1024}MB  ${entry.name.substringAfterLast('/')}" }
            .toList()
    }

val iconsJarName = providers.provider {
    val app = appImageDir.get().asFile.resolve("app")
    app.listFiles { f -> f.isFile && iconsJarPattern.matches(f.name) }?.singleOrNull()?.name
        ?: throw GradleException("app-image/app 里找不到 material-icons-extended*.jar")
}

tasks.register<Zip>("packageGreenZip") {
    group = "distribution"
    description = "绿色免安装 ZIP：app-image（含自带 runtime）+ 图标子集 + README，顶层目录名带版本"
    dependsOn("createDistributable", generateReadme, subsetMaterialIcons)
    destinationDirectory.set(layout.buildDirectory.dir("greenZip"))
    archiveFileName.set("$greenDirName.zip")
    from(appImageDir) {
        into(greenDirName)
        // P3-1：完整图标库不进 ZIP（36MB）；下面用同名子集替换 ⇒ app/GIGI.cfg 的 classpath 行不动。
        // 用 Spec 而不是字符串路径：图标 jar 名带 hash，且 ``get()`` 在配置期拿不到 app-image。
        exclude { element ->
            iconsJarPattern.matches(element.name) && element.path.replace('\\', '/').startsWith("app/")
        }
    }
    from(iconSubsetJar) {
        into("$greenDirName/app")
        rename { iconsJarName.get() }
    }
    from(generatedReadme) {
        into(greenDirName)
        rename { "README.txt" }
    }
    // P3-6-B：随包 README 写着「见随包 LICENSE / NOTICE」，就必须真的在顶层放这两个文件
    //（runtime/legal 里只有 JDK 自己的许可，不是本项目的）。放顶层目录，与 README.txt 同级。
    from(rootProject.file("LICENSE")) {
        into(greenDirName)
    }
    from(rootProject.file("NOTICE")) {
        into(greenDirName)
    }
    doLast {
        val zip = archiveFile.get().asFile
        val size = zip.length()
        println("green zip: ${zip.name} = $size B (${"%.1f".format(size / 1024.0 / 1024.0)} MB), budget=$greenZipBudgetBytes B (90 MB)")
        println("largest jars in zip:")
        topJarShare(zip).forEach { println(it) }
        if (size > greenZipBudgetBytes) {
            throw GradleException(
                "绿色 ZIP 超预算：$size B > $greenZipBudgetBytes B（90MB）。先看上面 top jar 占比，" +
                    "再决定是否继续裁（不得擅自删功能/资源）。",
            )
        }
    }
}

// ============ P3-1 回归闸：一次跑完 体积 / 图标子集 / 图标资源 / 两个 Python 闸 ============
val verifyGreenZip = tasks.register("verifyGreenZip") {
    group = "distribution"
    description = "对绿色 ZIP 产物做回归校验（stub 绑定 / 运行时模块 / 图标子集 / 体积 / exe 图标 / 随包 LICENSE+NOTICE）"
    dependsOn("packageGreenZip")
    // 配置期就把这些东西抓出来：doLast 里不碰 project（Gradle 9 会去掉该访问）
    val providerFactory = providers
    val greenZipDir = layout.buildDirectory.dir("greenZip").get().asFile
    val icoFile = file("packaging/gigi.ico")
    val rootDir = rootProject.projectDir
    val appImageRoot = appImageDir.get().asFile
    doLast {
        val zip = greenZipDir.resolve("$greenDirName.zip")
        if (!zip.isFile) throw GradleException("找不到 ZIP：$zip")

        // ① 体积（packageGreenZip 已断言，这里再核一次：闸要能独立站住）
        val size = zip.length()
        println("[volume] ${zip.name} = $size B ≤ $greenZipBudgetBytes B ? ${size <= greenZipBudgetBytes}")
        if (size > greenZipBudgetBytes) throw GradleException("体积超预算：$size B")

        // ② 图标子集
        val subset = iconSubsetJar.get().asFile
        if (!subset.isFile) throw GradleException("找不到图标子集：$subset")
        val subsetSize = subset.length()
        val kept = ZipFile(subset).use { zf -> zf.entries().asSequence().count { it.name.endsWith(".class") } }
        println("[icons] subset=$subsetSize B classes=$kept")
        if (subsetSize >= 2L * 1024 * 1024) throw GradleException("图标子集 ≥2MB：$subsetSize B")
        if (kept <= 0) throw GradleException("图标子集里没有类")
        val inZip = ZipFile(zip).use { zf ->
            zf.getEntry("$greenDirName/app/${iconsJarName.get()}")?.size
        } ?: throw GradleException("ZIP 里没有同名图标子集 jar：${iconsJarName.get()}（cfg classpath 会找不到）")
        if (inZip != subsetSize) throw GradleException("ZIP 内图标 jar($inZip B) 与子集($subsetSize B) 不一致")
        // 完整图标库绝不能同时存在
        ZipFile(zip).use { zf ->
            val stray = zf.entries().asSequence().filter { iconsJarPattern.matches(it.name.substringAfterLast('/')) }
                .map { it.name }.toList()
            if (stray.size != 1) throw GradleException("ZIP 内应恰好一个图标 jar，实际=${stray}")
        }

        // ③ 随包许可：README.txt 承诺「见随包 LICENSE / NOTICE」⇒ 顶层必须真有且非空
        val readmeEntry = "$greenDirName/README.txt"
        val legal = listOf("LICENSE", "NOTICE").map { name ->
            val entry = ZipFile(zip).use { zf -> zf.getEntry("$greenDirName/$name") }
                ?: throw GradleException("ZIP 顶层缺少 $name（随包 README 承诺了它）：期望 $greenDirName/$name")
            if (entry.size <= 0L) throw GradleException("ZIP 里 $greenDirName/$name 是空文件")
            entry
        }
        println("[legal] " + legal.joinToString { "${it.name.substringAfterLast('/')}=${it.size} B" })
        val readmeText = ZipFile(zip).use { zf ->
            val entry = zf.getEntry(readmeEntry) ?: throw GradleException("ZIP 顶层缺少 README.txt：$readmeEntry")
            zf.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        listOf("LICENSE", "NOTICE").forEach { name ->
            if (!readmeText.contains(name)) {
                throw GradleException("README.txt 里不再提 $name：许可承诺与随包文件脱节了")
            }
        }

        // ④ exe 图标：ICO 里 256px 那条的 PNG 字节必须原样出现在 GIGI.exe 里（RT_ICON 是原样嵌入）
        val ico = icoFile
        if (!ico.isFile) throw GradleException("找不到图标：$ico（跑 scripts/make_icon.py）")
        val icoBytes = ico.readBytes()
        val pngAt = indexOfBytes(icoBytes, byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), 0)
        if (pngAt < 0) throw GradleException("gigi.ico 里没有 PNG 内嵌条目")
        val exe = appImageRoot.resolve("GIGI.exe")
        val exeBytes = exe.readBytes()
        val probe = icoBytes.copyOfRange(pngAt, minOf(pngAt + 64, icoBytes.size))
        val found = indexOfBytes(exeBytes, probe, 0) >= 0
        println("[icon] gigi.ico=${icoBytes.size} B, png payload in GIGI.exe = $found")
        if (!found) {
            throw GradleException("GIGI.exe 里找不到图标的 PNG 载荷：jpackage 可能忽略了 iconFile")
        }

        // ⑤ 两个 Python 回归闸（python 优先，退 py -3，都没有直接 fail）
        val python = listOf(listOf("python"), listOf("py", "-3")).firstOrNull { candidate ->
            runCatching {
                providerFactory.exec {
                    commandLine(candidate + "--version")
                    isIgnoreExitValue = true
                }.result.get().exitValue == 0
            }.getOrDefault(false)
        } ?: throw GradleException("找不到 Python：两个回归闸需要 Python 3（python 或 py -3）")

        listOf(
            "scripts/verify_no_stub_bindings.py" to listOf("--app-image", appImageRoot.absolutePath, "--zip", zip.absolutePath),
            "scripts/verify_runtime_modules.py" to listOf("--app-image", appImageRoot.absolutePath),
        ).forEach { (script, args) ->
            val output = providerFactory.exec {
                commandLine(python + listOf(script) + args)
                workingDir = rootDir
                isIgnoreExitValue = true
            }
            val text = output.standardOutput.asText.get()
            val code = output.result.get().exitValue
            println("--- $script (exit=$code) ---")
            print(text)
            if (code != 0) throw GradleException("$script 失败（exit=$code），详见上面 stdout")
        }
        println("verifyGreenZip: PASS")
    }
}


// 🔴 桌面只应存在 JetBrains compose 实现。shared 的 jvmSharedMain 直接依赖 Google 的 KMP 库
//   （androidx.lifecycle / navigation 等）会把 Google 版 `androidx.compose.*:1.7.2` 连同 `-jvmstubs`
//   拖进桌面 runtimeClasspath，与 CMP 解析出的 JetBrains fork `org.jetbrains.compose.*` 同包同名冲突。
//   按组排除 Google androidx.compose.*，JetBrains 提供同一套 `androidx.compose.*` 包名 ⇒ 类不缺。
configurations.matching { it.name.endsWith("Classpath") }.configureEach {
    exclude(group = "androidx.compose.animation")
    exclude(group = "androidx.compose.foundation")
    exclude(group = "androidx.compose.runtime")
    exclude(group = "androidx.compose.ui")
    // P0-D：lifecycle 的 compose 桩（同包同名遮蔽 CMP 真实现）在桌面 classpath 上一律不进包
    exclude(group = "androidx.lifecycle", module = "lifecycle-runtime-compose-jvmstubs")
    exclude(group = "androidx.lifecycle", module = "lifecycle-viewmodel-compose-jvmstubs")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}