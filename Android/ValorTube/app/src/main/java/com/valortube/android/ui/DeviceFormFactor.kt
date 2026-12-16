package com.valortube.android.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Which device shell to show, adapted from ytm-rs's `DeviceFormFactor`:
 * TV uiMode / Leanback feature → TV, wide landscape (or an automotive
 * system feature) → car box, everything else → phone. A manual override
 * (Settings → Form factor) always wins, because cheap TV/car boxes
 * misreport their features often enough to matter.
 */
enum class FormFactor { Phone, Tv, CarBox }

fun detectFormFactor(context: Context, config: Configuration, override: String): FormFactor {
    when (override) {
        "phone" -> return FormFactor.Phone
        "tv" -> return FormFactor.Tv
        "car" -> return FormFactor.CarBox
    }
    val pm = context.packageManager
    val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val modeType = uiMode?.currentModeType
    val isTv = modeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    if (isTv) return FormFactor.Tv
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isCar = modeType == Configuration.UI_MODE_TYPE_CAR ||
        pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) ||
        (landscape && config.screenWidthDp >= 600)
    return if (isCar) FormFactor.CarBox else FormFactor.Phone
}

@Composable
fun rememberFormFactor(override: String): FormFactor {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    // Latch initial auto-detection across orientation changes so a portrait-launched
    // phone keeps its shell on rotation/fullscreen; explicit overrides apply immediately.
    return remember(context, override) {
        detectFormFactor(context, config, override)
    }
}
