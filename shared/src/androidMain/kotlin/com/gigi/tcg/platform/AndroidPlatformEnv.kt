// Android 平台环境实现（P0-C1）：只为让 :shared 的 android target 与 :app 编译通过，
// P0 阶段**不在 Android 侧安装**（P1 迁 UI 时接管）。行为口径与桌面一致：失败只记日志。

package com.gigi.tcg.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.gigi.tcg.AppConfig
import java.nio.file.Path

class AndroidPlatformEnv(private val context: Context) : PlatformEnv {

    private val appContext: Context = context.applicationContext

    override val platformName: String = "android"

    /** 应用私有目录（与 SharedPreferences/缓存同根） */
    override val dataDir: Path = appContext.filesDir.toPath()

    override val versionName: String = AppConfig.VERSION_NAME

    override val versionCode: Int = AppConfig.VERSION_CODE

    override fun openUrl(url: String) {
        runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { GigiLog.w(TAG, "打开链接失败：$url", it) }
    }

    /**
     * 打开本地文件：P0 不接 FileProvider（file:// 从 API 24 起直接拒），
     * 故降级为"打开所在目录"——导出后引导用户去文件管理器就够了。
     */
    override fun openPath(path: Path) {
        runCatching {
            val dir = path.toFile().let { if (it.isDirectory) it else it.parentFile } ?: return
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.fromFile(dir)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { GigiLog.w(TAG, "打开路径失败：$path", it) }
    }

    override fun showToast(message: String) {
        runCatching {
            Handler(Looper.getMainLooper()).post {
                runCatching { Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private companion object {
        const val TAG = "platform"
    }
}
