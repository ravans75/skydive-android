package com.skydive.android.accessibility

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object AppLauncher {

    fun getAppLabel(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun launchByName(context: Context, requestedName: String): Pair<Boolean, String> {
        val target = requestedName.trim().lowercase()
        if (target.isEmpty()) return false to "Empty app name"

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        // Exact label match -> exact package match -> startsWith -> contains
        val candidates = resolveInfos.map { info ->
            val label = info.loadLabel(pm).toString()
            val pkg = info.activityInfo.packageName
            Triple(info, label, pkg)
        }

        val match = candidates.firstOrNull { it.second.equals(target, ignoreCase = true) }
            ?: candidates.firstOrNull { it.third.equals(target, ignoreCase = true) }
            ?: candidates.firstOrNull { it.second.lowercase().startsWith(target) }
            ?: candidates.firstOrNull { it.second.lowercase().contains(target) }
            ?: candidates.firstOrNull { it.third.lowercase().contains(target) }

        if (match == null) {
            return false to "Could not find app \"$requestedName\""
        }

        val launchIntent = pm.getLaunchIntentForPackage(match.third)
            ?: return false to "No launch activity for ${match.second}"

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(launchIntent)
            true to "Opened ${match.second}"
        }.getOrElse {
            false to "Failed to open ${match.second}: ${it.message}"
        }
    }
}
