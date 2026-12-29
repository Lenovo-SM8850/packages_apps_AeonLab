/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager

import com.android.internal.graphics.drawable.AxBlurCustomization

/**
 * The settings that [GlassPreviewRenderer] draws, as they are stored. What they come to, within the
 * limits that SystemUI and SurfaceFlinger keep, is in the properties below the constructor.
 */
data class GlassPreviewState(
    private val isBlurAllowed: Boolean,
    /** Whether something else than the setting keeps windows from blurring, as Battery Saver does. */
    private val isBlurStopped: Boolean,
    private val blurPercent: Float,
    private val isShadeBlurOn: Boolean,
    private val isDialogBlurOn: Boolean,
    private val isLiquidGlassOn: Boolean,
    /** One of the STYLE_ values of [LiquidGlassPreviewView]. */
    val glassStyle: Int,
    private val refractionPercent: Int,
    private val dispersionPercent: Int,
    private val sliderStyle: Int,
    private val hasModularPanel: Boolean,
    private val isDualToneOn: Boolean,
    private val tintPercent: Int,
    private val highlightPercent: Int,
    private val tileBlurPercent: Int,
    private val tileFrostPercent: Int,
    private val shadeDimPercent: Int,
    private val headsUpBlurPercent: Int,
    private val cardTintPercent: Int,
    private val headerSizePercent: Int,
    val headerWeight: Int,
    val titleWeight: Int,
    private val lockBlurPercent: Int,
    val hasGlassTabBars: Boolean,
    /** The shade style, as an index of its entries. */
    val shadeStyle: Int,
    private val isColorOSShadeOn: Boolean,
    private val isColorOSMediaOn: Boolean,
    private val hasMediaLightsPanel: Boolean,
    private val hasMediaArtFill: Boolean,
    val hasColorOSMobileIcons: Boolean,
    private val isColorOSLockscreenGlassOn: Boolean,
    private val hasColorOSPanel: Boolean,
    private val hasNothingPanel: Boolean,
    /** The tint laid over blur, clear when there is none. */
    val blurTint: Int,
    private val accentTint: Int,
    private val secondaryTint: Int,
    /** The edge highlight of blur. */
    val rim: AxBlurCustomization.Rim,
) {
    val hasWindowBlur = isBlurAllowed && !isBlurStopped
    val isShadeBlurred = hasWindowBlur && isShadeBlurOn
    val areDialogsBlurred = hasWindowBlur && isDialogBlurOn

    /** The same order as [ShadeLook.kind], for values that are not stored yet. */
    val shadeKind = when {
        hasNothingPanel -> ShadeLook.Kind.NOTHING_PANEL
        isShadeBlurred && isColorOSShadeOn && hasColorOSPanel -> ShadeLook.Kind.COLOROS
        isShadeBlurred && isColorOSShadeOn && isLiquidGlassOn ->
            ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS
        isShadeBlurred && isLiquidGlassOn -> ShadeLook.Kind.LIQUID_GLASS
        else -> ShadeLook.Kind.STYLE
    }

    /** Whether the surfaces of SystemUI are Liquid Glass, which goes with the blur of the shade. */
    val hasGlass = isLiquidGlassOn && isShadeBlurred && !hasNothingPanel

    /** Whether dialogs are, which only need a blur of their own. */
    val hasDialogGlass = isLiquidGlassOn && areDialogsBlurred
    val hasColorOSGlass = glassStyle == LiquidGlassPreviewView.STYLE_COLOR_OS

    /** Whether the backdrop and the cards of the shade are the ones of ColorOS. */
    val hasColorOSShade = shadeKind == ShadeLook.Kind.COLOROS ||
        shadeKind == ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS

    /** Whether the Quick Settings media card shows the ColorOS artwork light. */
    val hasColorOSMediaLights =
        isColorOSMediaOn && hasMediaLightsPanel && !(hasColorOSPanel && hasMediaArtFill)

    /** Whether the media card also runs the ColorOS edge sweep. */
    val hasColorOSMediaSweep = isColorOSMediaOn && hasColorOSPanel

    /** Whether the lock icon and shortcuts use ColorOS dark glass, which needs window blur. */
    val hasColorOSLockscreenGlass = isColorOSLockscreenGlassOn && hasWindowBlur

    /** The glass of ColorOS is dark in the light theme too. */
    val isGlassDark = hasColorOSShade || (hasGlass && hasColorOSGlass)

    /** From 0 to 1. */
    val blurStrength = (blurPercent.takeIf { it.isFinite() } ?: 100f).coerceIn(0f, 100f) / 100f

    /** The bend, with the default as 1. */
    val refraction = refractionPercent.coerceIn(0, 100) / DEFAULT_REFRACTION.toFloat()

    /** How much further red is bent than green, and blue less. */
    val dispersion = dispersionPercent.coerceIn(0, 100) * .0015f
    val hasIosSliders = hasGlass && shadeKind != ShadeLook.Kind.COLOROS && !hasModularPanel &&
        sliderStyle == LiquidGlassPreviewView.SLIDER_IOS
    val isDualTone = isDualToneOn && !hasColorOSPanel && hasGlass

    /** From -1, the darkest, to 1. */
    val tint = tintPercent.coerceIn(-100, 100) / 100f
    val cardTint = cardTintPercent.coerceIn(-100, 100) / 100f
    val highlight = highlightPercent.coerceIn(0, 200) / 100f
    val tileBlur = tileBlurPercent.coerceIn(0, 200) / 100f
    val tileFrost = tileFrostPercent.coerceIn(0, 200) / 100f
    val shadeDim = shadeDimPercent.coerceIn(0, 200) / 100f
    val headsUpBlur = headsUpBlurPercent.coerceIn(0, 200) / 100f
    val lockBlur = lockBlurPercent.coerceIn(0, 200) / 100f
    val headerSize = headerSizePercent.coerceIn(80, 130) / 100f

    /**
     * An example of the glass [style]: it is shown whatever keeps glass off the shade now, and
     * follows all other settings.
     */
    fun asExample(style: Int) = copy(
        glassStyle = style,
        isLiquidGlassOn = true,
        isBlurAllowed = true,
        isBlurStopped = false,
        isShadeBlurOn = true,
        isColorOSShadeOn = false,
        hasNothingPanel = false,
    )

    /**
     * This state with the setting [key] at [value], in any type a preference reports it. A switch
     * or list that brings other values with it, such as the edge highlight, is only complete once
     * it is stored.
     */
    fun with(key: String, value: Any): GlassPreviewState = when (key) {
        Settings.Global.DISABLE_WINDOW_BLURS -> copy(isBlurAllowed = !isOn(value))
        KEY_BLUR_STRENGTH -> copy(blurPercent = value.toString().toFloatOrNull() ?: blurPercent)
        ShadeLook.KEY_SHADE_BLUR -> copy(isShadeBlurOn = isOn(value))
        Settings.System.DIALOG_BLUR_ENABLED -> copy(isDialogBlurOn = isOn(value))
        ShadeLook.KEY_LIQUID_GLASS -> copy(isLiquidGlassOn = isOn(value))
        LiquidGlassPreviewView.KEY_STYLE -> copy(glassStyle = int(value))
        LiquidGlassPreviewView.KEY_REFRACTION -> copy(refractionPercent = int(value))
        KEY_DISPERSION -> copy(dispersionPercent = int(value))
        LiquidGlassPreviewView.KEY_SLIDER_STYLE -> copy(sliderStyle = int(value))
        LiquidGlassPreviewView.KEY_DUAL_TONE -> copy(isDualToneOn = isOn(value))
        KEY_TINT -> copy(tintPercent = int(value))
        KEY_HIGHLIGHT -> copy(highlightPercent = int(value))
        KEY_QS_BLUR -> copy(tileBlurPercent = int(value))
        KEY_QS_FROST -> copy(tileFrostPercent = int(value))
        KEY_QS_DIM -> copy(shadeDimPercent = int(value))
        KEY_NOTIF_BLUR -> copy(headsUpBlurPercent = int(value))
        KEY_NOTIF_TINT -> copy(cardTintPercent = int(value))
        KEY_NOTIF_HEADER_SIZE -> copy(headerSizePercent = int(value))
        KEY_NOTIF_HEADER_WEIGHT -> copy(headerWeight = int(value))
        KEY_NOTIF_TITLE_WEIGHT -> copy(titleWeight = int(value))
        KEY_LOCK_BLUR -> copy(lockBlurPercent = int(value))
        KEY_TAB_BARS -> copy(hasGlassTabBars = isOn(value))
        Settings.Secure.SHADE_COLOR_STYLE -> copy(shadeStyle = int(value))
        ShadeLook.KEY_COS_MASTER -> {
            val on = isOn(value)
            copy(
                isColorOSShadeOn = on,
                isColorOSMediaOn = on,
                hasColorOSMobileIcons = on,
                isColorOSLockscreenGlassOn = on,
            )
        }
        ShadeLook.KEY_COS_SHADE -> copy(isColorOSShadeOn = isOn(value))
        ColorOSExperienceSettings.KEY_MEDIA -> copy(isColorOSMediaOn = isOn(value))
        ColorOSExperienceSettings.KEY_MOBILE_ICONS -> copy(hasColorOSMobileIcons = isOn(value))
        ColorOSExperienceSettings.KEY_LOCKSCREEN_GLASS ->
            copy(isColorOSLockscreenGlassOn = isOn(value))
        AxBlurCustomization.TINT_ENABLED ->
            copy(blurTint = if (isOn(value)) withAlpha(accentTint, DEFAULT_TINT_ALPHA) else 0)
        AxBlurCustomization.TINT_MODE -> when (int(value)) {
            AxBlurCustomization.TINT_ACCENT ->
                copy(blurTint = withAlphaOf(accentTint, blurTint))
            AxBlurCustomization.TINT_SECONDARY ->
                copy(blurTint = withAlphaOf(secondaryTint, blurTint))
            else -> this
        }
        AxBlurCustomization.TINT_ALPHA -> copy(blurTint = withAlpha(blurTint, int(value)))
        AxBlurCustomization.RIM_ENABLED -> copy(rim = rim.with(enabled = isOn(value)))
        AxBlurCustomization.RIM_STYLE -> copy(rim = rim.with(style = int(value)))
        AxBlurCustomization.RIM_STRENGTH ->
            copy(rim = rim.with(strength = int(value).coerceIn(0, 100) / 100f))
        AxBlurCustomization.RIM_LIGHT_ANGLE ->
            copy(rim = rim.with(lightAngle = int(value).mod(360).toFloat()))
        else -> this
    }

    companion object {
        const val KEY_BLUR_STRENGTH = "system_blur_radius_pct"
        const val KEY_DISPERSION = "liquid_glass_dispersion"
        const val KEY_TINT = "liquid_glass_tint"
        const val KEY_HIGHLIGHT = "liquid_glass_highlight"
        const val KEY_QS_BLUR = "liquid_glass_qs_blur"
        const val KEY_QS_FROST = "liquid_glass_qs_frost"
        const val KEY_QS_DIM = "liquid_glass_qs_dim"
        const val KEY_NOTIF_BLUR = "liquid_glass_notif_blur"
        const val KEY_NOTIF_TINT = "liquid_glass_notif_tint"
        const val KEY_NOTIF_HEADER_SIZE = "liquid_glass_notif_header_size"
        const val KEY_NOTIF_HEADER_WEIGHT = "liquid_glass_notif_header_weight"
        const val KEY_NOTIF_TITLE_WEIGHT = "liquid_glass_notif_title_weight"
        const val KEY_LOCK_BLUR = "liquid_glass_lock_blur"
        const val KEY_TAB_BARS = "liquid_glass_tab_bars"

        const val DEFAULT_REFRACTION = 60
        private const val DEFAULT_WEIGHT = 650
        private const val DEFAULT_TINT_ALPHA = 50
        private const val PANEL_STYLE_COLOROS = 2
        private const val KEY_MEDIA_ART_FILL = "qs_coloros_media_art_fill"

        /**
         * The settings that [read] looks at, but for the tint and the edge highlight of blur, whose
         * changes [AxBlurCustomization] reports once it has read them.
         */
        val KEYS: List<Uri> = ShadeLook.URIS +
            Settings.Global.getUriFor(Settings.Global.DISABLE_WINDOW_BLURS) +
            Settings.System.getUriFor(Settings.System.DIALOG_BLUR_ENABLED) +
            Settings.System.getUriFor(KEY_MEDIA_ART_FILL) +
            listOf(
                KEY_BLUR_STRENGTH,
                LiquidGlassPreviewView.KEY_STYLE,
                LiquidGlassPreviewView.KEY_REFRACTION,
                KEY_DISPERSION,
                LiquidGlassPreviewView.KEY_SLIDER_STYLE,
                LiquidGlassPreviewView.KEY_DUAL_TONE,
                KEY_TINT,
                KEY_HIGHLIGHT,
                KEY_QS_BLUR,
                KEY_QS_FROST,
                KEY_QS_DIM,
                KEY_NOTIF_BLUR,
                KEY_NOTIF_TINT,
                KEY_NOTIF_HEADER_SIZE,
                KEY_NOTIF_HEADER_WEIGHT,
                KEY_NOTIF_TITLE_WEIGHT,
                KEY_LOCK_BLUR,
                KEY_TAB_BARS,
                ColorOSExperienceSettings.KEY_MEDIA,
                ColorOSExperienceSettings.KEY_MOBILE_ICONS,
                ColorOSExperienceSettings.KEY_LOCKSCREEN_GLASS,
            ).map { Settings.Secure.getUriFor(it) }

        fun read(context: Context): GlassPreviewState {
            val resolver = context.contentResolver
            fun secure(key: String, default: Int) =
                Settings.Secure.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)
            fun system(key: String, default: Int) =
                Settings.System.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)

            val look = ShadeLook.read(context)
            val blur = AxBlurCustomization.getInstance(context).state
            // On by default, as the window manager reads it.
            val isBlurAllowed =
                Settings.Global.getInt(resolver, Settings.Global.DISABLE_WINDOW_BLURS, 0) == 0
            return GlassPreviewState(
                isBlurAllowed = isBlurAllowed,
                isBlurStopped = isBlurAllowed && !look.hasWindowBlur,
                blurPercent = Settings.Secure.getFloatForUser(resolver, KEY_BLUR_STRENGTH, 100f,
                    UserHandle.USER_CURRENT),
                isShadeBlurOn = look.isShadeBlurOn,
                isDialogBlurOn = system(Settings.System.DIALOG_BLUR_ENABLED, 1) != 0,
                isLiquidGlassOn = look.isLiquidGlassOn,
                glassStyle = LiquidGlassPreviewView.readStyle(context),
                refractionPercent = LiquidGlassPreviewView.readRefraction(context),
                dispersionPercent = secure(KEY_DISPERSION, 0),
                sliderStyle = secure(LiquidGlassPreviewView.KEY_SLIDER_STYLE,
                    LiquidGlassPreviewView.SLIDER_IOS),
                hasModularPanel = ShadeLook.hasModularPanel(context),
                isDualToneOn = secure(LiquidGlassPreviewView.KEY_DUAL_TONE, 0) == 1,
                tintPercent = secure(KEY_TINT, 0),
                highlightPercent = secure(KEY_HIGHLIGHT, 100),
                tileBlurPercent = secure(KEY_QS_BLUR, 100),
                tileFrostPercent = secure(KEY_QS_FROST, 100),
                shadeDimPercent = secure(KEY_QS_DIM, 100),
                headsUpBlurPercent = secure(KEY_NOTIF_BLUR, 100),
                cardTintPercent = secure(KEY_NOTIF_TINT, 0),
                headerSizePercent = secure(KEY_NOTIF_HEADER_SIZE, 100),
                headerWeight = secure(KEY_NOTIF_HEADER_WEIGHT, DEFAULT_WEIGHT),
                titleWeight = secure(KEY_NOTIF_TITLE_WEIGHT, DEFAULT_WEIGHT),
                lockBlurPercent = secure(KEY_LOCK_BLUR, 100),
                hasGlassTabBars = secure(KEY_TAB_BARS, 0) != 0,
                shadeStyle = look.style,
                isColorOSShadeOn = look.isColorOSShadeOn,
                isColorOSMediaOn =
                    ColorOSExperienceSettings.isPartOn(resolver, ColorOSExperienceSettings.KEY_MEDIA),
                hasMediaLightsPanel = ColorOSExperienceSettings.hasMediaLights(context),
                hasMediaArtFill = system(KEY_MEDIA_ART_FILL, 0) != 0,
                hasColorOSMobileIcons = ColorOSExperienceSettings.isPartOn(
                    resolver, ColorOSExperienceSettings.KEY_MOBILE_ICONS),
                isColorOSLockscreenGlassOn = ColorOSExperienceSettings.isPartOn(
                    resolver, ColorOSExperienceSettings.KEY_LOCKSCREEN_GLASS),
                hasColorOSPanel =
                    system(Settings.System.QS_PANEL_STYLE, 0) == PANEL_STYLE_COLOROS,
                hasNothingPanel = look.kind == ShadeLook.Kind.NOTHING_PANEL,
                blurTint = blur.resolveTint(context, 0),
                accentTint = context.getColor(android.R.color.system_accent1_500),
                secondaryTint = context.getColor(android.R.color.system_accent2_500),
                rim = blur.rim,
            )
        }

        private fun int(value: Any): Int = when (value) {
            is Number -> value.toInt()
            is Boolean -> if (value) 1 else 0
            else -> value.toString().toIntOrNull() ?: 0
        }

        private fun isOn(value: Any) = int(value) != 0

        private fun withAlpha(color: Int, percent: Int) =
            (color and 0xFFFFFF) or (Math.round(percent.coerceIn(0, 100) * 2.55f) shl 24)

        private fun withAlphaOf(color: Int, other: Int) =
            (color and 0xFFFFFF) or (other and 0xFFFFFF.inv())

        private fun AxBlurCustomization.Rim.with(
            enabled: Boolean = this.enabled,
            style: Int = this.style,
            strength: Float = this.strength,
            lightAngle: Float = this.lightAngleDeg,
        ) = AxBlurCustomization.Rim(enabled, color, strength, topAlpha, bottomAlpha, sideAlpha,
            edgeWidthDp, glowDepthDp, glowAlpha, cornerWidthScale, cornerAlphaScale,
            cornerTaperPower, style, lightAngle, lightIntensity, oppositeLightIntensity,
            lightAngleRange, glassEdgeWidthDp, glassEdgePower)
    }
}
