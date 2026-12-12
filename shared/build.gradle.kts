import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    // JVM 族两端对齐 :app 的 jvmTarget 17（不启 toolchain，本机只有 JDK 11/21）
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xexpect-actual-classes")
        }
    }
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xexpect-actual-classes")
        }
    }

    sourceSets {
        val commonMain by getting
        val commonTest by getting

        // jvmShared* = androidMain / desktopMain 共同 dependsOn 的 JVM 族中间源集。
        // 🔴 默认层级模板不为 android+jvm 建共享层（androidTarget 与 jvm() 不同组），故手动建；
        //    并必须显式 dependsOn(commonMain/commonTest)，否则看不到 common 声明。
        //    （kotlin.mpp.applyDefaultHierarchyTemplate=false 的来由，见根 gradle.properties）
        val jvmSharedMain by creating { dependsOn(commonMain) }
        val jvmSharedTest by creating { dependsOn(commonTest) }
        val androidMain by getting { dependsOn(jvmSharedMain) }
        val desktopMain by getting { dependsOn(jvmSharedMain) }
        val androidUnitTest by getting { dependsOn(jvmSharedTest) }
        val desktopTest by getting {
            dependsOn(jvmSharedTest)
            dependencies {
                // 🔴 desktopTest 要真解码 Skia 图（P0-E 单测）就得拿桌面运行时同一份原生栈：
                //    compose.desktop.currentOs 是 CMP 插件管的坐标，与 :desktop 运行时同一 artifact。
                implementation(compose.desktop.currentOs)
            }
        }

        commonMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
            // 满足 Compose 编译器插件的 runtime 前置（P0 暂不迁 UI，先占位铺路）
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            // 🔴 资源库必须用 api：未来 :app/:desktop 原地改调用点后要直接 import
            api(compose.components.resources)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmSharedMain.dependencies {
            implementation("com.squareup.okhttp3:okhttp:4.12.0")
            // 二维码编码（ZXing 纯 JVM 库，版本与 :app 逐字一致，不新增版本轴）
            implementation("com.google.zxing:core:3.5.3")
            // P1-3b：组牌器首字母排序（DeckBuilderModel 迁入后要用）。pinyin4j 纯 Java、无 Android 依赖，
            // 版本与 :app 逐字一致（2.5.1），不新增版本轴。
            implementation("com.belerweb:pinyin4j:2.5.1")
            // DataStore 偏好设置核心：缓存落点由 PlatformEnv 提供文件路径。
            // 版本与 :app 一致（1.1.1），不新增版本轴。
            implementation("androidx.datastore:datastore-core:1.1.1")
            implementation("androidx.datastore:datastore-preferences-core:1.1.1")
            // ViewModel：P1 迁 UI 的 9 个 AndroidViewModel 会用 viewModel()/collectAsStateWithLifecycle()。
            // 2.9.0 = :app 经 compose-bom 2025.09.00 实际解析到的 lifecycle 版本，共享侧同值 ⇒ 不产生第二套 lifecycle。
            implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
            // P1-3：ViewModel / viewModelScope 本体（compose 包只保证「能取到 VM」，不导出 VM 基类）。
            // 同版本轴 2.9.0，与 :app 经 compose-bom 解析到的 lifecycle 完全一致。
            implementation("androidx.lifecycle:lifecycle-viewmodel:2.9.0")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
            // P1-4c：GigiNavHost 下沉后，导航 API（androidx.navigation.*）在 jvmSharedMain 只用符号，
            // 具体实现按平台给：Android 走 androidx AAR（androidMain），桌面走 JetBrains fork（desktopMain）。
        }
        jvmSharedTest.dependencies {
            implementation(kotlin("test"))
            // P1-1：从 :app 迁来的 30 个 JVM 单测沿用原测试栈（JUnit4 断言/注解 + coroutines-test 的 runTest/currentTime）
            implementation("junit:junit:4.13.2")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
        }
        desktopMain.dependencies {
            // P0-C 桌面平台层：DPAPI 凭据存储（Crypt32Util）
            implementation("net.java.dev.jna:jna-platform:5.19.1")
            // P0-D 图片栈：Coil 3（KMP，含 jvm 产物）。🔴 不引 coil-gif：3.2.0 只有 Android aar，
            // 桌面无 GIF 解码实现 ⇒ 动图一律走 Skia Codec（见 ui/p0/SkiaAnimatedGif.kt）。
            implementation("io.coil-kt.coil3:coil-compose:3.2.0")
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
            // P1-4a：RankRoute 用了 viewModel()/collectAsStateWithLifecycle()。androidx 的这两个
            // compose 构件在纯 JVM 上只有 -jvmstubs（且本文件已整 jar 排除，见下方 configurations），
            // 桌面真实现只存在于 JetBrains fork（与 CMP 1.8.2 同版本轴 2.8.4）。
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
            // P1-4c：CMP 导航。2.9.0 的 POM 依赖 org.jetbrains.compose.runtime:runtime:1.8.2
            // （与本工程 CMP 1.8.2 精确对齐）；2.9.1/2.9.2 已抬到 1.9.x 且要 kotlin-stdlib 2.2.20 ⇒ 不动。
            // 包名仍是 androidx.navigation.*（JB fork 保持 androidx 包名）⇒ 迁移后的 import 与 Android 侧同形。
            implementation("org.jetbrains.androidx.navigation:navigation-compose:2.9.0")
        }
        // P2-3：Android 侧也走 Coil 3（与 desktopMain 同一套栈、同一版本 3.2.0），
        // 全工程静态图只剩一份实现（AppImage → PlatformRemoteImage）。
        // 🔴 coil-gif 3.2.0 只有 Android aar（Maven Central 无 jvm variant），桌面 GIF 仍走 Skia。
        androidMain.dependencies {
            implementation("io.coil-kt.coil3:coil-compose:3.2.0")
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
            implementation("io.coil-kt.coil3:coil-gif:3.2.0")
            // P1-4c：Android 侧导航实现（版本与 :app 逐字一致 2.9.8，由 compose-bom 添的同一轴解析）。
            implementation("androidx.navigation:navigation-compose:2.9.8")
            // P1-4c：平台侧 BackHandler / 运行时权限 launcher（AndroidGigiPlatform、MainActivity）。
            implementation("androidx.activity:activity-compose:1.8.2")
        }
    }
}

android {
    namespace = "com.gigi.tcg.shared"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
    }

    // P1-1：jvmSharedTest 的测试夹具（cardsquare/filter_truth.json）要同时进 Android 单测变体 ——
    // AGP 只把 `src/test/resources` 挂到单测运行时 classpath，KMP 的 jvmSharedTest/resources 它不认，
    // 不补这一行 `:shared:testDebugUnitTest` 就会「资源缺失」失败（desktopTest 侧天然能读到）。
    sourceSets.getByName("test").resources.srcDir("src/jvmSharedTest/resources")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// jvmTarget 已锁 17，但 KMP 的 desktop JavaCompile 默认取运行 JDK（21）⇒ 校验报
// "Inconsistent JVM-target compatibility"，显式钉回 17。（照 Arco）
tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = "17"
    targetCompatibility = "17"
}

// ===== P1-5：版本号单一源 → 生成 VersionConfig =====
// 唯一手写源是仓库根 version.properties（:app 的 BuildConfig、:desktop 的 packageVersion 同读它）。
// 这里生成 com.gigi.tcg.generated.VersionConfig，AppConfig.VERSION_NAME/CODE 转发它 ⇒ :shared 运行时
// 拿到的版本与安卓安装包版本不可能分叉。只挂 jvmSharedMain（AppConfig 所在层，平台源集据其 dependsOn 可见）。
val rootVersionProps = Properties().also { props ->
    rootProject.file("version.properties").inputStream().use { input -> props.load(input) }
}
val generatedVersionName = rootVersionProps.getProperty("version.name").trim()
val generatedVersionCode = rootVersionProps.getProperty("version.code").trim().toInt()

val generateVersionConfig by tasks.registering {
    group = "build"
    description = "从 version.properties 生成 com.gigi.tcg.generated.VersionConfig"
    val outDir = layout.buildDirectory.dir("generated/version/kotlin")
    inputs.property("versionName", generatedVersionName)
    inputs.property("versionCode", generatedVersionCode)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().asFile.resolve("com/gigi/tcg/generated/VersionConfig.kt")
        file.parentFile.mkdirs()
        file.writeText(
            buildString {
                appendLine("// 由 :shared 构建从仓库根 version.properties 生成 —— 不要手改。")
                appendLine("package com.gigi.tcg.generated")
                appendLine()
                appendLine("object VersionConfig {")
                appendLine("    const val NAME: String = \"$generatedVersionName\"")
                appendLine("    const val CODE: Int = $generatedVersionCode")
                appendLine("}")
            },
        )
    }
}

kotlin.sourceSets.getByName("jvmSharedMain").kotlin.srcDir(generateVersionConfig)
tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }.configureEach {
    dependsOn(generateVersionConfig)
}

// 把 Res 类的生成包钉死为 com.gigi.tcg.shared.generated —— 未来 :app 与 :shared UI
// 都 import 这一个名字，不依赖默认推导（默认推导随 module 名变化，改名会打断所有调用点）。
compose.resources {
    publicResClass = true
    packageOfResClass = "com.gigi.tcg.shared.generated"
}

// 🔴 排除 androidx 的 *-jvmstubs 桩家族：桩 jar 以「同包同签名顶级函数」静默遮蔽 CMP 真实现，
//    编译期零告警、运行期崩（Arco 实测：ui-graphics-jvmstubs 的 Path_commonStubsKt 与 CMP 的
//    ui-graphics-desktop 真实现同包同签名；navigation 同理）。:shared 不引用 navigation 的桌面侧代码，
//    整 jar 排除，桩代码不进包。
configurations.configureEach {
    exclude(group = "androidx.compose.ui", module = "ui-graphics-jvmstubs")
    exclude(group = "androidx.navigation", module = "navigation-compose-jvmstubs")
    // P0-D：lifecycle 的 compose 桩与 CMP 桌面真实现同包同名，静默遮蔽后运行期崩 ⇒ 整 jar 排除
    exclude(group = "androidx.lifecycle", module = "lifecycle-runtime-compose-jvmstubs")
    exclude(group = "androidx.lifecycle", module = "lifecycle-viewmodel-compose-jvmstubs")
}