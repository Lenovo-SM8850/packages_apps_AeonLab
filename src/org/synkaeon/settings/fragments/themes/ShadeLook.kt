/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager

/**
 * What the settings make of the shade, in the order SystemUI puts them in: the flat Nothing panel,
 * which is opaque, then the ColorOS shade and Liquid Glass, which both need blur, then the shade
 * style. Keep it in step with ShadeColors, LiquidGlassShade and CosFeatures there.
 */
class ShadeLook private constructor(
    /** Whether the ColorOS shade is switched on, by itself or with the ColorOS experience. */
    val isColorOSShadeOn: Boolean,
    private val hasColorOSPanel: Boolean,
    val isLiquidGlassOn: Boolean,
    private val hasNothingPanel: Boolean,
    /** The shade style, as an index of its entries. */
    val style: Int,
    val isShadeBlurOn: Boolean,
    /** Whether windows can blur at all, which Battery Saver stops. */
    val hasWindowBlur: Boolean,
) {
    enum class Kind { NOTHING_PANEL, COLOROS, COLOROS_WITH_LIQUID_GLASS, LIQUID_GLASS, STYLE }

    val isBlurred = isShadeBlurOn && hasWindowBlur

    /** The ColorOS shade is only drawn with the ColorOS QS panel or with Liquid Glass. */
    val canDrawColorOSShade = hasColorOSPanel || isLiquidGlassOn

    val kind = when {
        hasNothingPanel -> Kind.NOTHING_PANEL
        isBlurred && isColorOSShadeOn && hasColorOSPanel -> Kind.COLOROS
        isBlurred && isColorOSShadeOn && isLiquidGlassOn -> Kind.COLOROS_WITH_LIQUID_GLASS
        isBlurred && isLiquidGlassOn -> Kind.LIQUID_GLASS
        else -> Kind.STYLE
    }

    companion object {
        const val KEY_COS_MASTER = "cos_experience"
        const val KEY_COS_SHADE = "cos_shade"
        const val KEY_LIQUID_GLASS = "liquid_glass"
        const val KEY_SHADE_BLUR = "qs_blur_enabled"

        private const val PANEL_STYLE_COLOROS = 2
        private const val PANEL_STYLE_NOTHINGOS = 3
        /** The values of ModularQsStyle in SystemUI. */
        private val MODULAR_PANEL_STYLES = setOf(2, 3, 5, 6, 7)
        private const val NOTHING_COLORS_CLASSIC = 0
        private const val NOTHING_COLORS_FLAT = 1
        private const val NOTHING_COLORS_TRANSLUCENT = 2
        private const val STYLE_AOSP = 0
        private const val STYLE_TINTED = 2

        /** The settings that [read] looks at. */
        val URIS = listOf(
            Settings.System.getUriFor(Settings.System.QS_PANEL_STYLE),
            Settings.System.getUriFor(Settings.System.QS_NOTHING_COLOR_STYLE),
            Settings.Secure.getUriFor(KEY_COS_MASTER),
            Settings.Secure.getUriFor(KEY_COS_SHADE),
            Settings.Secure.getUriFor(KEY_LIQUID_GLASS),
            Settings.Secure.getUriFor(KEY_SHADE_BLUR),
            Settings.Secure.getUriFor(Settings.Secure.SHADE_COLOR_STYLE),
        )

        /** Whether the QS panel style draws its own tiles and sliders, not the standard ones. */
        fun hasModularPanel(context: Context): Boolean =
            Settings.System.getIntForUser(context.contentResolver,
                Settings.System.QS_PANEL_STYLE, 0, UserHandle.USER_CURRENT) in MODULAR_PANEL_STYLES

        fun read(context: Context): ShadeLook {
            val resolver = context.contentResolver
            fun secure(key: String, default: Int) =
                Settings.Secure.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)
            fun system(key: String, default: Int) =
                Settings.System.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)

            val panel = system(Settings.System.QS_PANEL_STYLE, 0)
            val nothingColors = system(Settings.System.QS_NOTHING_COLOR_STYLE, NOTHING_COLORS_FLAT)
            return ShadeLook(
                isColorOSShadeOn = secure(KEY_COS_SHADE, secure(KEY_COS_MASTER, 0)) == 1,
                hasColorOSPanel = panel == PANEL_STYLE_COLOROS,
                isLiquidGlassOn = secure(KEY_LIQUID_GLASS, 0) != 0,
                // SystemUI takes a value it does not know for the flat one.
                hasNothingPanel = panel == PANEL_STYLE_NOTHINGOS &&
                    nothingColors != NOTHING_COLORS_CLASSIC &&
                    nothingColors != NOTHING_COLORS_TRANSLUCENT,
                style = secure(Settings.Secure.SHADE_COLOR_STYLE, STYLE_AOSP)
                    .takeIf { it in STYLE_AOSP..STYLE_TINTED } ?: STYLE_AOSP,
                isShadeBlurOn = secure(KEY_SHADE_BLUR, 1) != 0,
                hasWindowBlur = context.getSystemService(WindowManager::class.java)!!
                    .isCrossWindowBlurEnabled,
            )
        }
    }
}
