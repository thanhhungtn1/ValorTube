package com.valortube.android

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.os.Build

/**
 * The launcher icon and the logo in the app follow the accent colour, as on desktop. Each icon is an
 * activity-alias in the manifest. The gradients match the ic_launcher_background_* drawables.
 */
enum class AppIcon(val accent: Long, private val alias: String, private val splashTheme: Int, val gradient: List<Long>) {
    /** The original logo: also the icon until an accent is picked. */
    Ember(0xFFF0642D, "MainActivity", R.style.Theme_StreamTube, listOf(0xFFFF7A3D, 0xFFF0642D, 0xFF9B2D12)),
    Brass(0xFFD6A756, "IconBrass", R.style.Theme_StreamTube_Brass, listOf(0xFFFFD37A, 0xFFD6A756, 0xFF8A6524)),
    Blue(0xFF3EA6FF, "IconBlue", R.style.Theme_StreamTube_Blue, listOf(0xFF77DCFF, 0xFF3EA6FF, 0xFF0607DF)),
    Green(0xFF2BA640, "IconGreen", R.style.Theme_StreamTube_Green, listOf(0xFF37C433, 0xFF2BA640, 0xFF21755C)),
    Purple(0xFFAB47BC, "IconPurple", R.style.Theme_StreamTube_Purple, listOf(0xFFA869C8, 0xFFAB47BC, 0xFF873466)),
    Teal(0xFF00BFA5, "IconTeal", R.style.Theme_StreamTube_Teal, listOf(0xFF00E196, 0xFF00BFA5, 0xFF035286)),
    Pink(0xFFF0307E, "IconPink", R.style.Theme_StreamTube_Pink, listOf(0xFFFF5A5F, 0xFFF0307E, 0xFF7A3CF5));

    private fun component(context: Context) = ComponentName(context.packageName, "com.valortube.android.$alias")

    private fun isOn(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        COMPONENT_ENABLED_STATE_DEFAULT -> this == Ember
        COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    companion object {
        /** The icon for [accent]: its own, or the closest one for a colour without an icon. */
        fun of(accent: Long?): AppIcon {
            if (accent == null) return Ember
            fun distance(other: Long) = listOf(16, 8, 0).sumOf { s ->
                val d = ((accent shr s) and 255) - ((other shr s) and 255)
                d * d
            }
            return entries.minBy { distance(it.accent) }
        }

        /** Shows the icon for [accent] in the launcher and on the next launch screen. */
        fun apply(activity: Activity, accent: Long?) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.splashScreen.setSplashScreenTheme(of(accent).splashTheme)
            applyLauncher(activity, accent)
        }

        /** The new icon goes on first, so there is always one. */
        internal fun applyLauncher(context: Context, accent: Long?) {
            val wanted = of(accent)
            fun set(icon: AppIcon, state: Int) = runCatching {
                context.packageManager.setComponentEnabledSetting(icon.component(context), state, DONT_KILL_APP)
            }.isSuccess
            if (!wanted.isOn(context) && !set(wanted, COMPONENT_ENABLED_STATE_ENABLED)) return
            entries.filter { it != wanted && it.isOn(context) }.forEach { set(it, COMPONENT_ENABLED_STATE_DISABLED) }
        }
    }
}
