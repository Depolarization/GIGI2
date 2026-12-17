package com.gigi.tcg.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.gigi.tcg.platform.installDesktopPlatform
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.Window as AwtWindow
import java.nio.file.Files
import java.nio.file.Paths
import javax.swing.JOptionPane
import kotlin.system.exitProcess
import org.jetbrains.skia.Image as SkiaImage

// P1-4c：桌面入口只负责窗口装配；壳根（AppGate + GigiNavHost + DesktopGigiContainer）
// 在 :shared 的 desktopMain（com.gigi.tcg.desktop.DesktopAppRoot）——与 Android 同一份页面。
//
// 🔴 P0-D：installDesktopPlatform() 必须在容器之前（DPAPI 文件路径来自 Platform.env.dataDir）。
// 🔴 CMP 1.8.2 的单位语义（Arco 反编译 Windows_desktopKt.setSizeImpl 实证）：WindowState 的 dp 值被
//    roundToInt() 后**直接当 AWT 单位**喂 setSize，「dp」与 AWT 单位 1:1、与密度无关。
//    ⇒ 裁剪 = state 尺寸 ≤ 工作区单位数；maximumWindowBounds 与 frame 同一坐标空间可直接比较。
//    系数 0.9 一次覆盖「窗框 insets + 任务栏」；必须在 rememberWindowState 之前算好（改后会被 show 打回）。
//
// P2-7 新增：单实例（先抢 mutex 再进 Compose）、关窗确认 + 等在写任务、两个无窗口探针。
// 真窗视觉（125/150/200% DPI、深色切换手感）按「勿操作主屏」留 P3 干净机。

/** 持有 mutex 到进程结束；shutdown hook 负责 CloseHandle */
private var heldMutex: InstanceMutex? = null

private fun defaultWindowSize(): DpSize {
    val bounds = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    }.getOrNull()
    val size = clampWindowSize(bounds?.width ?: 0, bounds?.height ?: 0)
    return DpSize(size.width.dp, size.height.dp)
}

fun main(args: Array<String>) {
    // 探针分支：完全不建窗、不碰用户数据目录
    when {
        "--ui-probe" in args -> exitProcess(runUiProbe(args))
        "--instance-probe" in args -> exitProcess(runInstanceProbe(args))
    }

    // 🔴 单实例判定必须在 application{} 之前：第二个进程连 Compose 都不该进
    when (val result = DesktopSingleInstance().acquire()) {
        is SingleInstanceResult.Secondary -> {
            println("[GIGI] 已有实例在运行，已尝试聚焦原窗（focused=${result.focused}），本进程退出")
            return
        }
        is SingleInstanceResult.Primary -> {
            heldMutex = result.mutex
            Runtime.getRuntime().addShutdownHook(Thread { runCatching { heldMutex?.close() } })
        }
    }

    installDesktopPlatform()
    // S6：启动时读上次更新结果（成功 / 失败原因 / 遗留 pending），失败不静默丢弃
    DesktopUpdateApply.checkPendingOnStartup()
    application {
        var closing = false
        val windowRef = arrayOfNulls<AwtWindow>(1)
        Window(
            onCloseRequest = close@{
                if (closing) return@close
                closing = true
                // 确认框必须在 EDT（Swing 弹窗），等待写盘放后台线程 —— 否则关窗那几秒界面冻住
                Thread({
                    val approved = confirmAndDrainClose(
                        registry = DesktopWork,
                        confirm = { labels -> askExitOnEdt(labels) },
                        timeoutMs = CLOSE_DRAIN_TIMEOUT_MS,
                        onApproved = {
                            // 禁用窗口 = 视觉上「正在关闭」，也避免用户再点到导出按钮
                            windowRef[0]?.let { w ->
                                if (EventQueue.isDispatchThread()) w.isEnabled = false
                                else EventQueue.invokeLater { w.isEnabled = false }
                            }
                        },
                    )
                    if (approved) {
                        // S6：退出前拉起 helper（若有待应用记录），由它等本进程退出后覆盖解压
                        DesktopUpdateApply.launchHelperIfPending()
                        EventQueue.invokeLater { exitApplication() }
                    } else {
                        closing = false
                    }
                }, "gigi-close").apply { isDaemon = true }.start()
            },
            state = rememberWindowState(size = defaultWindowSize()),
            title = GIGI_WINDOW_TITLE,
            // 窗口 + 任务栏图标：绿色包此前只有 exe 图标（jpackage 写进 PE 资源），
            // 运行时窗口是 Compose 建的 ⇒ 不给 icon 就只有 Java 默认咖啡杯。
            // 图与 exe 图标同源（scripts/make_icon.py 一并产出），读不到就退回默认，不拦启动。
            icon = remember { loadWindowIcon() },
        ) {
            // 桌面 WindowState 无 min/max ⇒ 最小尺寸落到 AWT 窗口（CMP 1.8.2 语义：裸 dp 整数值直接当 AWT 单位）。
            window.minimumSize = Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT)
            windowRef[0] = window
            DesktopAppRoot(remember { DesktopAppContainer() })
        }
    }
}

/**
 * 读 classpath 里的窗口图标（`desktop/src/main/resources/icon/gigi-window.png`，由
 * scripts/make_icon.py 与 exe 的 gigi.ico 同源产出）。读不到返回 null = 用 Java 默认图标，
 * 不允许因为一张图把启动拦下来。
 */
private fun loadWindowIcon(): BitmapPainter? = runCatching {
    val stream = object {}.javaClass.getResourceAsStream("/icon/gigi-window.png")
        ?: return@runCatching null
    val bytes = stream.use { it.readBytes() }
    BitmapPainter(SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap())
}.getOrNull()

/** 有导出/下载在跑时问一句；Yes 才关窗。必须在 EDT 调用。 */
private fun askExitOnEdt(labels: List<String>): Boolean {
    var answer = JOptionPane.NO_OPTION
    fun ask() {
        answer = JOptionPane.showConfirmDialog(
            null,
            "有导出/下载正在进行：\n${labels.joinToString("、")}\n\n退出会取消未完成的部分，确定退出？",
            GIGI_WINDOW_TITLE,
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE,
        )
    }
    if (EventQueue.isDispatchThread()) ask() else EventQueue.invokeAndWait { ask() }
    return answer == JOptionPane.YES_OPTION
}

// ---------------------------------------------------------------- 探针（不建窗）

/** `--ui-probe [--out=<path>]`：打印 DPI / 工作区 / 算出的默认窗口尺寸，写日志文件后退出 0 */
private fun runUiProbe(args: Array<String>): Int {
    val ge = runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment() }.getOrNull()
    val bounds = runCatching { ge?.maximumWindowBounds }.getOrNull()
    val screen = runCatching { Toolkit.getDefaultToolkit().screenSize }.getOrNull()
    val size = clampWindowSize(bounds?.width ?: 0, bounds?.height ?: 0)
    val lines = listOf(
        "[GIGI] ui-probe (P2-7): no window is created, size math only",
        "java.version            = ${System.getProperty("java.version")}",
        "os.name                 = ${System.getProperty("os.name")}",
        "headless                = ${GraphicsEnvironment.isHeadless()}",
        "maximumWindowBounds     = ${bounds?.width ?: -1}x${bounds?.height ?: -1}",
        "screenResolution        = ${screen?.width ?: -1}x${screen?.height ?: -1}",
        "sun.java2d.uiScale      = ${System.getProperty("sun.java2d.uiScale") ?: "<auto>"}",
        "scaleX/scaleY           = ${ge?.defaultScreenDevice?.defaultConfiguration?.defaultTransform?.let { "%.3f/%.3f".format(it.scaleX, it.scaleY) } ?: "<n/a>"}",
        "clampWindowSize.default = ${size.width}x${size.height}",
        "minimumSize             = ${MIN_WINDOW_WIDTH}x${MIN_WINDOW_HEIGHT}",
        "clampedWithinWorkArea   = ${bounds == null || (size.width <= bounds.width && size.height <= bounds.height)}",
    )
    val text = lines.joinToString(System.lineSeparator())
    println(text)
    val out = args.firstOrNull { it.startsWith("--out=") }?.substringAfter('=')
        ?.let { Paths.get(it) }
        ?: Paths.get(System.getProperty("user.dir")).resolve(".task/evidence/P2-7/ui-probe.log")
    runCatching {
        out.parent?.let { Files.createDirectories(it) }
        Files.writeString(out, text + System.lineSeparator())
        println("written: ${out.toAbsolutePath()}")
    }.onFailure { println("write probe log failed: ${it.message}") }
    return 0
}

/**
 * `--instance-probe [--hold=5000]`：首进程持锁并睡 holdMs 后退出 0；
 * 期间第二个进程应当拿到「已存在」⇒ 退出码 17（不再开窗）。
 */
private fun runInstanceProbe(args: Array<String>): Int {
    val holdMs = args.firstOrNull { it.startsWith("--hold=") }?.substringAfter('=')?.toLongOrNull() ?: 5_000L
    return when (val result = DesktopSingleInstance().acquire()) {
        is SingleInstanceResult.Secondary -> {
            println("[instance-probe] secondary focused=${result.focused} ⇒ exit $INSTANCE_PROBE_SECONDARY_EXIT_CODE")
            INSTANCE_PROBE_SECONDARY_EXIT_CODE
        }
        is SingleInstanceResult.Primary -> {
            println("[instance-probe] primary held, sleeping ${holdMs}ms")
            runCatching { Thread.sleep(holdMs) }
            runCatching { result.mutex?.close() }
            println("[instance-probe] primary releasing ⇒ exit 0")
            0
        }
    }
}
