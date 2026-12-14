package top.himenosena.yinyangorb.platform.syscap

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

enum class AccessibilityAuthStatus { ENABLED, DISABLED, RESTRICTED }

/** 权限状态查询：无障碍开关（含受限设置）、上层显示、存储（仅旧版本）。 */
object PermissionInspector {

    fun isAccessibilityEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabledServices = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val serviceName = OrbAccessibilityService::class.java.name
        val packageName = context.packageName
        val matched = enabledServices.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo
            serviceInfo != null && serviceInfo.packageName == packageName && serviceInfo.name == serviceName
        }
        if (matched) return true
        return try {
            val enabledSetting = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val component = ComponentName(context, OrbAccessibilityService::class.java)
            enabledSetting.split(':').any {
                it.equals(component.flattenToString(), ignoreCase = true) ||
                    it.equals(component.flattenToShortString(), ignoreCase = true)
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun accessibilityStatus(context: Context): AccessibilityAuthStatus {
        if (isAccessibilityEnabled(context)) return AccessibilityAuthStatus.ENABLED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRestrictedSettings(context)) {
            return AccessibilityAuthStatus.RESTRICTED
        }
        return AccessibilityAuthStatus.DISABLED
    }

    fun isOverlayGranted(context: Context): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (_: Throwable) {
        false
    }

    /**
     * 识别 Android 13+ 受限设置：无障碍开关存在但被系统灰掉。
     *
     * 说明：应用操作 android:access_restricted_settings 对普通应用不可查询
     * （AppOpsManager.verifyIncomingOp 会抛 SecurityException），因此：
     * 1) 若环境允许查询 appop 且存在显式覆盖，则按 appop 结果判断；
     * 2) 否则按安装来源启发式：系统预装与可信商店（Play / adb shell）不判受限；
     *    其余未知来源侧载（如 package installer）在未开启无障碍时视为受限。
     * 注：adb shell（Android Studio / 命令行安装）来源视为可信，不误报受限。
     */
    private fun isRestrictedSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            if (appOps != null) {
                val mode = appOps.unsafeCheckOpNoThrow(
                    OP_ACCESS_RESTRICTED_SETTINGS,
                    android.os.Process.myUid(),
                    context.packageName
                )
                if (mode != AppOpsManager.MODE_DEFAULT) {
                    return mode != AppOpsManager.MODE_ALLOWED
                }
            }
        } catch (_: Throwable) {
            // 普通应用无权查询该 appop，退回安装来源启发式
        }
        return isUntrustedSideload(context)
    }

    @android.annotation.SuppressLint("NewApi")
    private fun isUntrustedSideload(context: Context): Boolean {
        return try {
            val appInfo = context.applicationInfo
            val systemFlags = android.content.pm.ApplicationInfo.FLAG_SYSTEM or
                android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            if ((appInfo.flags and systemFlags) != 0) return false
            val source = context.packageManager.getInstallSourceInfo(context.packageName)
            val primary = source.installingPackageName
                ?: source.initiatingPackageName
                ?: source.originatingPackageName
                ?: return false
            if (primary in TRUSTED_INSTALLERS) return false
            true
        } catch (_: Throwable) {
            false
        }
    }

    private const val OP_ACCESS_RESTRICTED_SETTINGS = "android:access_restricted_settings"
    private val TRUSTED_INSTALLERS = setOf(
        "com.android.shell",
        "com.android.vending",
        "com.google.android.vending"
    )
}
