import java.util.Properties
import java.util.zip.ZipEntry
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

tasks.register<Zip>("packageGreenZip") {
    group = "distribution"
    description = "绿色免安装 ZIP：app-image 目录（含自带 runtime 运行时）+ README.txt，顶层目录名带版本"
    dependsOn("createDistributable")
    destinationDirectory.set(layout.buildDirectory.dir("greenZip"))
    archiveFileName.set("$greenDirName.zip")
    from(appImageDir) {
        into(greenDirName)
    }
    from(file("packaging/README.txt")) { into(greenDirName) }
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