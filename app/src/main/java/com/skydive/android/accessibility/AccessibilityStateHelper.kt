package com.skydive.android.accessibility

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

enum class AccessibilityStatus(val label: String) {
    CONNECTED("Connected"),
    ENABLED_NOT_BOUND("Enabled (Rebinding)"),
    DISABLED("Not Enabled")
}

/**
 * Dual-checks AccessibilityService state against Android Settings and AccessibilityManager
 * so the UI never falsely reports the service disabled or hides restricted-settings issues.
 */
object AccessibilityStateHelper {

    fun parseEnabledSettingContains(
        enabledServicesSetting: String?,
        packageName: String,
        serviceClassName: String
    ): Boolean {
        if (enabledServicesSetting.isNullOrBlank()) return false
        val full = "$packageName/$serviceClassName"
        val shortClass = if (serviceClassName.startsWith(packageName)) {
            "$packageName/.${serviceClassName.removePrefix("$packageName.")}"
        } else {
            full
        }
        return enabledServicesSetting
            .split(':')
            .map { it.trim() }
            .any { entry ->
                entry.equals(full, ignoreCase = true) ||
                    entry.equals(shortClass, ignoreCase = true)
            }
    }

    fun checkStatus(context: Context): AccessibilityStatus {
        if (SkydiveAccessibilityService.isConnected.value && SkydiveAccessibilityService.instance != null) {
            return AccessibilityStatus.CONNECTED
        }

        val pkg = context.packageName
        val cls = SkydiveAccessibilityService::class.java.name
        val targetComponent = ComponentName(pkg, cls)

        // Check live AccessibilityManager list
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val activeMatch = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { info ->
                    val si = info.resolveInfo?.serviceInfo
                    si != null && si.packageName == pkg && si.name == cls
                } ?: false
        }.getOrDefault(false)

        if (activeMatch) {
            return AccessibilityStatus.ENABLED_NOT_BOUND
        }

        // Check Settings.Secure string as secondary verification
        val secureSetting = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull()

        return if (
            parseEnabledSettingContains(secureSetting, pkg, cls) ||
            parseEnabledSettingContains(secureSetting, targetComponent.packageName, targetComponent.className)
        ) {
            AccessibilityStatus.ENABLED_NOT_BOUND
        } else {
            AccessibilityStatus.DISABLED
        }
    }
}
