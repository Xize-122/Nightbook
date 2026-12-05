package com.nazuna.nightbook

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.DrawableRes

internal enum class LauncherIcon(val alias: String, @DrawableRes val icon: Int, val title: String) {
    DEFAULT("LauncherDefault", R.drawable.ic_launcher_day, "晨曦蓝"),
    NEON_NIGHT("LauncherNeonNight", R.drawable.ic_launcher_slate, "静谧灰"),
    MINIMAL_MOON("LauncherMinimalMoon", R.drawable.ic_launcher_paper, "极简素白"),
}

internal object AppIconManager {
    fun currentIcon(context: Context): LauncherIcon = LauncherIcon.entries.firstOrNull { icon ->
        when (context.packageManager.getComponentEnabledSetting(component(context, icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == LauncherIcon.DEFAULT
            else -> false
        }
    } ?: LauncherIcon.DEFAULT

    @Synchronized
    fun applyIcon(context: Context, target: LauncherIcon) {
        val manager = context.packageManager
        val updates = (listOf(target) + LauncherIcon.entries.filterNot { it == target }).associate { icon ->
            val state = if (icon == target) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            component(context, icon) to state
        }
        val flags = PackageManager.DONT_KILL_APP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.setComponentEnabledSettings(updates.map { (name, state) ->
                PackageManager.ComponentEnabledSetting(name, state, flags)
            })
        } else {
            val previous = updates.keys.associateWith(manager::getComponentEnabledSetting)
            try {
                updates.forEach { (name, state) -> manager.setComponentEnabledSetting(name, state, flags) }
            } catch (failure: RuntimeException) {
                previous.forEach { (name, state) ->
                    runCatching { manager.setComponentEnabledSetting(name, state, flags) }
                        .exceptionOrNull()?.let(failure::addSuppressed)
                }
                throw failure
            }
        }
    }

    fun openSystemAppDetails(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    private fun component(context: Context, icon: LauncherIcon): ComponentName {
        val classNamespace = MainActivity::class.java.`package`?.name ?: "com.nazuna.nightbook"
        return ComponentName(context.packageName, "$classNamespace.${icon.alias}")
    }
}
