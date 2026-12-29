/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat

import com.android.internal.graphics.ColorUtils
import com.android.internal.graphics.cam.Cam
import com.android.internal.graphics.drawable.AxBlurRimPainter
import com.android.internal.util.synkaeon.glass.LiquidGlass

import com.android.settings.R

import org.synkaeon.settings.fragments.themes.LiquidGlassPreviewView.Scene

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Draws the scenes of [LiquidGlassPreviewView] from a [GlassPreviewState]. The glass is the one of
 * BlurFilter in SurfaceFlinger, whose shaders are repeated here, over a drawn wallpaper: every
 * glass surface is a render node of its own that draws the wallpaper again, blurred and bent.
 * The fills and edges over it follow LiquidGlass, NotificationGlass and ShadeColors in SystemUI.
 * Keep them in step.
 *
 * Sizes are in units of the scene, which is fitted to the view.
 */
class GlassPreviewRenderer(private val context: Context) {

    private val density = context.resources.displayMetrics.density
    private val accent = context.getColor(android.R.color.system_accent1_500)
    private val theme = Palette(context)
    /** What lies on glass that is dark in the light theme too. */
    private val dark = if (theme.isNight) theme else Palette(darkContext(context))

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val inner = RectF()
    private val cardRect = RectF()
    private val arcRect = RectF()
    private val artBounds = RectF()
    private val path = Path()
    private val icons = HashMap<Int, Drawable?>()

    // The wallpaper has a node of its own, as the glass over it draws it once more.
    private val wallpaper = RenderNode("GlassPreviewWallpaper")
    private val nodes = ArrayList<RenderNode>()
    private val rims = ArrayList<AxBlurRimPainter>()
    private var usedNodes = 0
    private var usedRims = 0
    private val iosShader by lazy { RuntimeShader(IOS_GLASS) }
    private val colorOSShader by lazy { RuntimeShader(COLOR_OS_GLASS) }
    private val mediaLightShader by lazy { RuntimeShader(COLOR_OS_MEDIA_LIGHT) }
    private val mediaSweepShader by lazy { RuntimeShader(COLOR_OS_EDGE_SWEEP) }
    private val tabBarGlass by lazy { LiquidGlass() }

    private lateinit var canvas: Canvas
    private lateinit var state: GlassPreviewState
    private var width = 0
    private var height = 0
    private var bottomInset = 0
    private var isRtl = false
    /** One unit of the scene in pixels. */
    private var unit = 1f
    private var originX = 0f
    private var originY = 0f
    private var areaWidth = 0f

    private val sceneHeight: Int
        get() = (height - bottomInset).coerceAtLeast(1)

    fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        state: GlassPreviewState,
        scene: Scene,
        isMini: Boolean,
        isRtl: Boolean,
        isColorOSExperience: Boolean = false,
        bottomInset: Int = 0,
    ) {
        if (width <= 0 || height <= 0) return
        this.canvas = canvas
        this.width = width
        this.height = height
        this.bottomInset = bottomInset.coerceIn(0, (height - 1).coerceAtLeast(0))
        this.state = state
        this.isRtl = isRtl
        usedNodes = 0
        usedRims = 0
        if (canvas.isHardwareAccelerated) {
            recordWallpaper()
            canvas.drawRenderNode(wallpaper)
        } else {
            drawWallpaper(canvas)
        }
        when (scene) {
            Scene.SHADE -> drawShade(isMini, isColorOSExperience)
            Scene.DIALOG -> drawDialogScene()
            Scene.HEADS_UP -> drawHeadsUpScene()
            Scene.LOCK -> drawLockScene(isColorOSExperience)
            Scene.TAB_BAR -> drawTabBarScene()
            Scene.STATUS_ICONS -> drawStatusIconsScene()
        }
    }

    /** Lets go of what was drawn, once the view is off the screen. */
    fun release() {
        wallpaper.discardDisplayList()
        nodes.forEach { it.discardDisplayList() }
    }

    // Scenes

    private fun drawShade(isMini: Boolean, isColorOSExperience: Boolean) {
        drawShadeBackdrop()
        if (isMini) {
            fit(MINI_WIDTH, MINI_HEIGHT, MINI_WIDTH, MINI_PADDING_DP)
            tile(0f, 0f, MINI_WIDTH, 40f, R.drawable.qs_style_preview_wifi, R.string.wifi, true)
            slider(0f, 48f, MINI_WIDTH, 28f, .62f, R.drawable.ic_settings_display_white, BRIGHTNESS)
            return
        }
        // A low stage has its parts side by side instead of in two columns.
        val isWide = fittingUnit(WIDE_WIDTH, WIDE_HEIGHT, PADDING_DP) >
            fittingUnit(AREA_WIDTH, AREA_HEIGHT, PADDING_DP) * 1.1f
        if (isColorOSExperience) {
            if (isWide) {
                fit(WIDE_WIDTH, WIDE_HEIGHT, WIDE_WIDTH * 1.3f, PADDING_DP)
                val column = (areaWidth - GAP * 3) / 4
                val next = column + GAP
                dualTone(next * 3 - GAP / 2)
                tiles(0f, column, WIDE_HEIGHT)
                sliders(next, column, 0f, (WIDE_HEIGHT - GAP) / 2)
                mediaCard(next * 2, 0f, column, WIDE_HEIGHT)
                cards(next * 3, column, (WIDE_HEIGHT - CARD_GAP) / 2)
            } else {
                fit(AREA_WIDTH, AREA_HEIGHT, AREA_WIDTH * 1.4f, PADDING_DP)
                val column = (areaWidth - GAP) / 2
                val next = column + GAP
                dualTone(next - GAP / 2)
                tiles(0f, column, 84f)
                sliders(0f, column, 84f + GAP, (AREA_HEIGHT - 84f - GAP * 2) / 2)
                mediaCard(next, 0f, column, 124f)
                card(next, 124f + CARD_GAP, column, AREA_HEIGHT - 124f - CARD_GAP, cardLook(), 0)
            }
            return
        }
        if (isWide) {
            fit(WIDE_WIDTH, WIDE_HEIGHT, WIDE_WIDTH * 1.3f, PADDING_DP)
            val column = (areaWidth - GAP * 3) / 4
            val next = column + GAP
            dualTone(next * 2 - GAP / 2)
            tiles(0f, column, WIDE_HEIGHT)
            sliders(next, column, 0f, (WIDE_HEIGHT - GAP) / 2)
            cards(next * 2, column, (WIDE_HEIGHT - CARD_GAP) / 2)
            dialog(next * 3, 0f, column, WIDE_HEIGHT, true)
        } else {
            fit(AREA_WIDTH, AREA_HEIGHT, AREA_WIDTH * 1.4f, PADDING_DP)
            val column = (areaWidth - GAP) / 2
            val next = column + GAP
            dualTone(next - GAP / 2)
            tiles(0f, column, 84f)
            sliders(0f, column, 84f + GAP, (AREA_HEIGHT - 84f - GAP * 2) / 2)
            cards(next, column, 60f)
            dialog(next, 60f * 2 + CARD_GAP * 2, column, 72f, false)
        }
    }

    private fun drawDialogScene() {
        fit(SINGLE_WIDTH, SINGLE_HEIGHT, SINGLE_WIDTH, PADDING_DP)
        // A dialog dims the app behind it, which its blur does not see.
        canvas.drawColor(0x52000000)
        dialog((areaWidth - 250f) / 2, 0f, 250f, SINGLE_HEIGHT, true)
    }

    private fun drawHeadsUpScene() {
        fit(SINGLE_WIDTH, SINGLE_HEIGHT, SINGLE_WIDTH, PADDING_DP)
        card(10f, 24f, areaWidth - 20f, 70f, headsUpLook(), 0)
    }

    private fun drawLockScene(isColorOSExperience: Boolean) {
        fit(SINGLE_WIDTH, SINGLE_HEIGHT, SINGLE_WIDTH, PADDING_DP)
        text(DateFormat.getTimeFormat(context).format(System.currentTimeMillis()),
            areaWidth / 2, 38f, areaWidth, 42f, 600, Color.WHITE, Paint.Align.CENTER)
        val lockIconLook = lockControlLook(state.lockBlur)
        // Only the lock icon follows the blur of the lock screen.
        val controlLook = lockControlLook(1f)
        val controlIconColor =
            if (state.hasColorOSLockscreenGlass) Color.WHITE else palette(controlLook).onSurface
        if (isColorOSExperience) {
            val lockX = (areaWidth - 46f) / 2f
            surface(lockX, 66f, 46f, 46f, 23f, lockIconLook)
            icon(R.drawable.ic_lock_closed, lockX + 12f, 78f, 22f, controlIconColor)
            for (i in 0..1) {
                val x = if (i == 0) 12f else areaWidth - 54f
                surface(x, 74f, 42f, 42f, 21f, controlLook)
                icon(if (i == 0) R.drawable.ic_flashlight else R.drawable.ic_settings_camera,
                    x + 11f, 85f, 20f, controlIconColor)
            }
            return
        }
        card(56f, 56f, areaWidth - 112f, 62f, lockLook(hasText = true), 0)
        for (i in 0..1) {
            val x = if (i == 0) 0f else areaWidth - 42f
            surface(x, 76f, 42f, 42f, 21f, controlLook)
            icon(if (i == 0) R.drawable.ic_flashlight else R.drawable.ic_settings_camera,
                x + 11f, 87f, 20f, controlIconColor)
        }
    }

    private fun drawStatusIconsScene() {
        fit(SINGLE_WIDTH, SINGLE_HEIGHT, SINGLE_WIDTH, PADDING_DP)
        val barW = 264f
        val barH = 74f
        val barX = (areaWidth - barW) / 2f
        val barY = (SINGLE_HEIGHT - barH) / 2f
        fill(barX, barY, barW, barH, 24f,
            if (theme.isNight) 0xCC101218.toInt() else 0xB814161D.toInt())
        place(barX, barY, barW, barH)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit
        paint.color = 0x26FFFFFF
        strokeInside(unit / 2f, 24f * unit)
        paint.style = Paint.Style.FILL

        val band = 38f
        val sp = band / 12f
        val bandTop = barY + (barH - band) / 2f
        val iconGap = 7f * sp
        val cos = state.hasColorOSMobileIcons

        if (cos) {
            // ColorOS mobile: small bold 5G over first bar + activity chevrons + 4 stepped bars.
            val barsW = 17f * sp
            val barGap = 2.55f * sp
            val barWCell = (barsW - barGap * 3f) / 4f
            val labelW = measureStatusLabel("5G", 6.5f * sp, -0.02f)
            val preBarsW = maxOf(labelW - barWCell, 6f * sp)
            val mobileW = preBarsW + barsW
            val wifiW = band * 24f / 16f
            val startX = (areaWidth - (mobileW + iconGap + wifiW)) / 2f
            val barsX = startX + preBarsW
            val labelX = barsX + barWCell - labelW
            drawCosNetworkLabel(labelX, bandTop, labelW, 6.5f * sp, sp)
            drawCosActivityChevrons(barsX - 2f * sp - 4f * sp, bandTop, band, sp)
            drawMobileSignalBars(barsX, bandTop, barsW, band, barGap, cos = true)
            drawCosWifiIcon(startX + mobileW + iconGap, bandTop, wifiW, band)
        } else {
            // Stock Android (NewStatusBarIcons): full-height bold 5G + pill bars + 2-arc Wi-Fi.
            val labelW = measureStatusLabel("5G", 12.2f * sp, 0f)
            val netGap = 4.5f * sp
            val barsW = 16f * sp
            val barGap = 2f * sp
            val mobileW = labelW + netGap + barsW
            val wifiW = band * 16.21f / 12f
            val startX = (areaWidth - (mobileW + iconGap + wifiW)) / 2f
            drawStockNetworkLabel(startX, bandTop, labelW, band, 12.2f * sp)
            drawMobileSignalBars(startX + labelW + netGap, bandTop, barsW, band, barGap, cos = false)
            drawStockWifiIcon(startX + mobileW + iconGap, bandTop, wifiW, band)
        }
    }

    private fun drawTabBarScene() {
        fit(SINGLE_WIDTH, SINGLE_HEIGHT, SINGLE_WIDTH, PADDING_DP)
        val top = SINGLE_HEIGHT - 58f
        if (state.hasGlassTabBars) {
            tabBarGlass(0f, top, areaWidth, 54f)
        } else {
            // The bar of an app, from side to side at the bottom.
            paint.color = theme.surface
            canvas.drawRect(0f, originY + (top - 6f) * unit, width.toFloat(), height.toFloat(),
                paint)
        }
        val slot = areaWidth / TAB_ICONS.size
        TAB_ICONS.forEachIndexed { i, icon ->
            val x = slot * i + slot / 2
            if (i == 0) fill(x - 28f, top + 8f, 56f, 38f, 19f, theme.control)
            icon(icon, x - 11f, top + 16f, 22f, if (i == 0) theme.primary else theme.onSurface)
        }
    }

    // Parts of the scenes

    private fun tiles(x: Float, width: Float, height: Float) {
        val tile = (width - GAP) / 2
        tile(x, 0f, tile, height, R.drawable.qs_style_preview_wifi, R.string.wifi, true)
        tile(x + tile + GAP, 0f, tile, height, R.drawable.ic_settings_bluetooth_filled,
            R.string.bluetooth, false)
    }

    private fun sliders(x: Float, width: Float, y: Float, height: Float) {
        slider(x, y, width, height, .64f, R.drawable.ic_settings_display_white, BRIGHTNESS)
        slider(x, y + height + GAP, width, height, .42f, R.drawable.ic_volume_up_24dp, VOLUME)
    }

    private fun cards(x: Float, width: Float, height: Float) {
        for (i in 0..1) card(x, i * (height + CARD_GAP), width, height, cardLook(), i)
    }

    /** Dual tone tints what is behind the notifications, from [x] on. */
    private fun dualTone(x: Float) {
        if (!state.isDualTone) return
        val edge = originX + (if (isRtl) areaWidth - x else x) * unit
        // Stronger than in the shade, where it covers a much larger part.
        paint.color = withAlpha(if (state.isGlassDark) dark.scrim else theme.scrim, .28f)
        if (isRtl) canvas.drawRect(0f, 0f, edge, height.toFloat(), paint)
        else canvas.drawRect(edge, 0f, width.toFloat(), height.toFloat(), paint)
    }

    private fun tile(x: Float, y: Float, w: Float, h: Float, icon: Int, title: Int, isOn: Boolean) {
        val look = tileLook()
        val colors = palette(look)
        surface(x, y, w, h, minOf(h / 2, 22f), look)
        val isLow = h < 60f
        val circle = if (isLow) 28f else 32f
        val inset = if (isLow) (h - circle) / 2 else 9f
        fill(x + inset, y + inset, circle, circle, circle / 2,
            if (isOn) colors.primary else controlFill(look))
        icon(icon, x + inset + circle * .22f, y + inset + circle * .22f, circle * .56f,
            if (isOn) colors.onPrimary else colors.onSurface)
        val textX = if (isLow) x + inset * 2 + circle else x + 11f
        val textY = if (isLow) y + h / 2 - 2f else y + h - 23f
        val textWidth = x + w - textX - 8f
        text(context.getString(title), textX, textY, textWidth, 11f, 600, colors.onSurface)
        text(context.getString(if (isOn) R.string.switch_on_text else R.string.switch_off_text),
            textX, textY + 12f, textWidth, 9.5f, 400, colors.onSurfaceVariant)
    }

    private fun slider(
        x: Float, y: Float, w: Float, h: Float, level: Float, icon: Int, accent: Int,
    ) {
        val look = tileLook()
        val colors = palette(look)
        val radius = minOf(h / 2, 22f)
        val iconColor: Int
        val color: Int
        when {
            state.hasIosSliders -> {
                color = Color.WHITE
                iconColor = accent
            }
            state.shadeKind == ShadeLook.Kind.COLOROS -> {
                color = 0xCEFFFFFF.toInt()
                iconColor = 0xB3000000.toInt()
            }
            else -> {
                color = colors.primary
                iconColor = colors.onPrimary
            }
        }
        val track = if (state.hasGlass) look.copy(fill = controlFill(look)) else look
        surface(x, y, w, h, radius, track) { fill(x, y, w * level, h, radius, color) }
        icon(icon, x + 11f, y + h / 2 - 9f, 18f, iconColor)
    }

    private fun card(x: Float, y: Float, w: Float, h: Float, look: Look, index: Int) {
        val colors = palette(look)
        surface(x, y, w, h, 20f, look)
        fill(x + 10f, y + h / 2 - 12f, 24f, 24f, 12f, colors.primary)
        icon(if (index == 0) R.drawable.ic_settings_24dp else R.drawable.ic_notifications,
            x + 15f, y + h / 2 - 7f, 14f, colors.onPrimary)
        val textX = x + 42f
        val textWidth = w - 52f
        val hasGlassText = state.hasGlass
        text(
            context.getString(if (index == 0) R.string.settings_label
                else com.android.internal.R.string.android_system_label),
            textX, y + h / 2 - 12f, textWidth,
            9.5f * if (hasGlassText) state.headerSize else 1f,
            if (hasGlassText) state.headerWeight else 400, colors.onSurfaceVariant)
        text(context.getString(if (index == 0) R.string.glass_blur_title
                else R.string.battery_saver),
            textX, y + h / 2 + 3f, textWidth, 11.5f,
            if (hasGlassText) state.titleWeight else 500, colors.onSurface)
        text(context.getString(if (index == 0) R.string.glass_blur_summary
                else R.string.switch_off_text),
            textX, y + h / 2 + 17f, textWidth, 10f, 400, colors.onSurfaceVariant)
    }

    /** Thumbnail media card of AxMediaThumbnailCard, with optional ColorOS artwork light & sweep. */
    private fun mediaCard(x: Float, y: Float, w: Float, h: Float) {
        val look = tileLook()
        val colors = palette(look)
        val radius = 22f
        surface(x, y, w, h, radius, look) {
            cardRect.set(rect)
            val cornerPx = radius * unit
            if (state.hasColorOSMediaLights) drawMediaArtworkLight(cardRect, cornerPx)

            // Album art thumbnail in top-start corner.
            place(x + 12f, y + 12f, 36f, 36f)
            if (artBounds != rect) {
                artBounds.set(rect)
                artPaint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    MEDIA_ART_COLORS, null, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(rect, 11f * unit, 11f * unit, artPaint)
            icon(R.drawable.ic_music_note, x + 21f, y + 21f, 18f, Color.WHITE)

            text(context.getString(R.string.nowplaying_title), x + 12f, y + 66f, w - 24f,
                12f, 600, colors.onSurface)
            text(context.getString(R.string.dynamic_bar_event_media), x + 12f, y + 80f, w - 24f,
                10f, 400, colors.onSurfaceVariant)

            // Playback controls remain LTR, as in AxMediaPanel.
            val cx = cardRect.centerX()
            val cy = cardRect.bottom - 18f * unit
            val pauseSize = 18f * unit
            drawIconRaw(R.drawable.ic_sound_pause, cx - pauseSize / 2f, cy - pauseSize / 2f,
                pauseSize, colors.onSurface)
            val skipSize = 10f * unit
            drawSkipIcon(cx - 32f * unit, cy, skipSize, next = false, colors.onSurface)
            drawSkipIcon(cx + 32f * unit, cy, skipSize, next = true, colors.onSurface)

            if (state.hasColorOSMediaSweep) drawMediaEdgeSweep(cardRect, cornerPx)
        }
    }

    private fun drawSkipIcon(cx: Float, cy: Float, size: Float, next: Boolean, color: Int) {
        val half = size / 2f
        val bar = size * .18f
        paint.style = Paint.Style.FILL
        paint.color = color
        path.rewind()
        if (next) {
            path.moveTo(cx - half, cy - half)
            path.lineTo(cx + half - bar, cy)
            path.lineTo(cx - half, cy + half)
            path.close()
            canvas.drawPath(path, paint)
            canvas.drawRect(cx + half - bar, cy - half, cx + half, cy + half, paint)
        } else {
            canvas.drawRect(cx - half, cy - half, cx - half + bar, cy + half, paint)
            path.moveTo(cx + half, cy - half)
            path.lineTo(cx - half + bar, cy)
            path.lineTo(cx + half, cy + half)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    /** Artwork-colored glow and lit rim of ColorOSCardLight. */
    private fun drawMediaArtworkLight(bounds: RectF, radius: Float) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0f || h <= 0f) return
        if (!canvas.isHardwareAccelerated) {
            paint.color = withAlpha(MEDIA_LIGHT_COLOR, if (theme.isNight) .26f else .22f)
            canvas.drawRoundRect(bounds, radius, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * unit
            paint.color = withAlpha(MEDIA_LIGHT_COLOR, .55f)
            inner.set(bounds)
            inner.inset(unit, unit)
            canvas.drawRoundRect(inner, maxOf(radius - unit, 0f), maxOf(radius - unit, 0f), paint)
            paint.style = Paint.Style.FILL
            return
        }
        val scale = w / MEDIA_LIGHT_DESIGN_SIZE
        val bandScale = maxOf(scale, .45f)
        val edgeScale = 2f * w / (w + h)
        mediaLightShader.apply {
            setFloatUniform("uSize", w, h)
            setFloatUniform("uRadius", radius)
            setFloatUniform("uGlowColor", MEDIA_LIGHT_RGB[0], MEDIA_LIGHT_RGB[1], MEDIA_LIGHT_RGB[2])
            setFloatUniform("uGlowAlpha", if (theme.isNight) .5f else .4f)
            setFloatUniform("uGlowLength", 140f * (w + h) / (MEDIA_LIGHT_DESIGN_SIZE * 2f))
            setFloatUniform("uGlowOffset", 2f * scale, -70f * h / MEDIA_LIGHT_DESIGN_SIZE)
            setFloatUniform("uGlowScale", 1.43f, 1.5f)
            setFloatUniform("uEdgeColor", MEDIA_LIGHT_RGB[0], MEDIA_LIGHT_RGB[1], MEDIA_LIGHT_RGB[2])
            setFloatUniform("uEdgeBands", 3f * bandScale, 23f * bandScale, 2f * bandScale,
                4f * bandScale)
            setFloatUniform("uEdgeAlpha", if (theme.isNight) .3f else .5f, .2f)
            setFloatUniform("uEdgeSpread", .08f * edgeScale, .41f * edgeScale,
                .08f * edgeScale, .33f * edgeScale)
            setFloatUniform("uEdgeTurn", .5f)
            setFloatUniform("uEdgeCurve", .6f)
        }
        shaderPaint.shader = mediaLightShader
        canvas.save()
        canvas.translate(bounds.left, bounds.top)
        canvas.drawRect(0f, 0f, w, h, shaderPaint)
        canvas.restore()
        shaderPaint.shader = null
    }

    /** White perimeter sweep glow and rim line of ColorOSEdgeSweep at its hold plateau. */
    private fun drawMediaEdgeSweep(bounds: RectF, radius: Float) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0f || h <= 0f) return
        if (!canvas.isHardwareAccelerated) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * unit
            paint.color = 0x80FFFFFF.toInt()
            inner.set(bounds)
            inner.inset(unit, unit)
            canvas.drawRoundRect(inner, maxOf(radius - unit, 0f), maxOf(radius - unit, 0f), paint)
            paint.style = Paint.Style.FILL
            return
        }
        val scale = w / MEDIA_LIGHT_DESIGN_SIZE
        val bandScale = maxOf(scale, .45f)
        val glowBand = minOf(60f * scale, minOf(w, h) * .22f)
        shaderPaint.shader = mediaSweepShader
        canvas.save()
        canvas.translate(bounds.left, bounds.top)
        mediaSweepShader.apply {
            setFloatUniform("uSize", w, h)
            setFloatUniform("uRadius", radius)
            setFloatUniform("uTurn", .35f)
            setFloatUniform("uBands", glowBand, glowBand * 2f, glowBand, glowBand * 2f)
            setFloatUniform("uSpread", 0f, .8f, 0f, .6f)
            setFloatUniform("uAlpha", .4f, .5f)
            setFloatUniform("uCurve", 4.33f, .704f)
        }
        canvas.drawRect(0f, 0f, w, h, shaderPaint)
        val lineInset = 1f * bandScale
        val lineWidth = 12f * bandScale
        mediaSweepShader.apply {
            setFloatUniform("uBands", lineInset, lineInset + lineWidth,
                lineInset, lineInset + lineWidth)
            setFloatUniform("uSpread", 0f, .4f, 0f, .2f)
            setFloatUniform("uAlpha", 1f, 1f)
            setFloatUniform("uCurve", 9.23f, .678f)
        }
        canvas.drawRect(0f, 0f, w, h, shaderPaint)
        canvas.restore()
        shaderPaint.shader = null
    }

    private fun measureStatusLabel(label: String, fontSizeUnits: Float, letterSpacing: Float): Float {
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
        textPaint.setFontVariationOverride("'wght' 700")
        textPaint.textSize = fontSizeUnits * unit
        textPaint.letterSpacing = letterSpacing
        val measured = textPaint.measureText(label) / unit
        textPaint.letterSpacing = 0f
        return measured
    }

    private fun drawCosNetworkLabel(
        x: Float, bandTop: Float, w: Float, fontSizeUnits: Float, sp: Float,
    ) {
        place(x, bandTop, w, 6.5f * sp)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
        textPaint.setFontVariationOverride("'wght' 700")
        textPaint.textSize = fontSizeUnits * unit
        textPaint.letterSpacing = -0.02f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        val baseline = rect.bottom - textPaint.fontMetrics.descent
        canvas.drawText("5G", rect.left, baseline, textPaint)
        textPaint.letterSpacing = 0f
    }

    private fun drawStockNetworkLabel(
        x: Float, bandTop: Float, w: Float, band: Float, fontSizeUnits: Float,
    ) {
        place(x, bandTop, w, band)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
        textPaint.setFontVariationOverride("'wght' 700")
        textPaint.textSize = fontSizeUnits * unit
        textPaint.letterSpacing = 0f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        val fm = textPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText("5G", rect.left, baseline, textPaint)
    }

    /** Up/down traffic chevrons of CosNetworkTypeLabel under the ColorOS network type label. */
    private fun drawCosActivityChevrons(x: Float, bandTop: Float, band: Float, sp: Float) {
        val chevronW = 4f * sp
        val chevronH = 2.2f * sp
        val gap = .6f * sp
        val totalH = chevronH * 2f + gap
        place(x, bandTop + band - totalH, chevronW, totalH)
        val stroke = sp * unit
        val inset = stroke / 2f
        val chPx = chevronH * unit
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND

        // Up chevron (outgoing active).
        paint.color = Color.WHITE
        path.rewind()
        path.moveTo(rect.left + inset, rect.top + chPx - inset)
        path.lineTo(rect.centerX(), rect.top + inset)
        path.lineTo(rect.right - inset, rect.top + chPx - inset)
        canvas.drawPath(path, paint)

        // Down chevron (incoming inactive at 0.35 alpha).
        val downTop = rect.bottom - chPx
        paint.color = withAlpha(Color.WHITE, .35f)
        path.rewind()
        path.moveTo(rect.left + inset, downTop + inset)
        path.lineTo(rect.centerX(), rect.bottom - inset)
        path.lineTo(rect.right - inset, downTop + inset)
        canvas.drawPath(path, paint)

        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeJoin = Paint.Join.MITER
    }

    /** Four-bar mobile signal at level 3/4, matching MobileSignalIcon and CosSignalDrawable. */
    private fun drawMobileSignalBars(
        x: Float, bandTop: Float, w: Float, band: Float, gap: Float, cos: Boolean,
    ) {
        place(x, bandTop, w, band)
        val count = 4
        val gapPx = gap * unit
        val barWidthPx = (rect.width() - gapPx * (count - 1)) / count
        val corner = barWidthPx * if (cos) .42f else .5f
        val spPx = rect.height() / 12f
        val cosStepPx = (rect.height() - barWidthPx) / (count - 1)
        val activeColor = Color.WHITE
        val inactiveColor = withAlpha(Color.WHITE, .3f)

        canvas.save()
        if (isRtl) canvas.scale(-1f, 1f, rect.centerX(), rect.centerY())
        paint.style = Paint.Style.FILL
        var bx = rect.left
        for (bar in 1..count) {
            val bh = if (cos) barWidthPx + cosStepPx * (bar - 1)
                else STOCK_SIGNAL_BARS_SP[bar - 1] * spPx
            paint.color = if (bar <= 3) activeColor else inactiveColor
            inner.set(bx, rect.bottom - bh, bx + barWidthPx, rect.bottom)
            canvas.drawRoundRect(inner, corner, corner, paint)
            bx += barWidthPx + gapPx
        }
        canvas.restore()
    }

    /** ColorOS 3-ring Wi-Fi fan with nestled traffic chevrons (CosWifiDrawable, 24x16 viewport). */
    private fun drawCosWifiIcon(x: Float, bandTop: Float, w: Float, band: Float) {
        place(x, bandTop, w, band)
        canvas.save()
        canvas.translate(rect.left, rect.top)
        canvas.scale(rect.width() / 24f, rect.height() / 16f)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        canvas.drawCircle(12f, 14.25f, 1.7f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2.6f
        for (ring in 1..3) {
            val radius = 1.25f + 4.3f * ring
            arcRect.set(12f - radius, 15.5f - radius, 12f + radius, 15.5f + radius)
            canvas.drawArc(arcRect, 222f, 96f, false, paint)
        }
        paint.strokeWidth = 1.45f
        if (isRtl) canvas.scale(-1f, 1f, 12f, 8f)
        // Incoming (down) and outgoing (up) chevrons.
        canvas.drawLine(16.5f, 13f, 18.6f, 15.2f, paint)
        canvas.drawLine(18.6f, 15.2f, 20.7f, 13f, paint)
        canvas.drawLine(18.6f, 11.5f, 20.7f, 9.3f, paint)
        canvas.drawLine(20.7f, 9.3f, 22.8f, 11.5f, paint)
        canvas.restore()
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
    }

    /** Stock Android 2-arc + dot Wi-Fi icon (SettingsLib ic_wifi_3, 16.21x12 viewport). */
    private fun drawStockWifiIcon(x: Float, bandTop: Float, w: Float, band: Float) {
        place(x, bandTop, w, band)
        canvas.save()
        canvas.translate(rect.left, rect.top)
        canvas.scale(rect.width() / 16.21f, rect.height() / 12f)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        canvas.drawCircle(8.11f, 10.5f, 1.5f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2.45f
        arcRect.set(8.11f - 4.75f, 10.5f - 4.75f, 8.11f + 4.75f, 10.5f + 4.75f)
        canvas.drawArc(arcRect, 226f, 88f, false, paint)
        arcRect.set(8.11f - 9.25f, 10.5f - 9.25f, 8.11f + 9.25f, 10.5f + 9.25f)
        canvas.drawArc(arcRect, 224f, 92f, false, paint)
        canvas.restore()
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
    }

    private fun dialog(x: Float, y: Float, w: Float, h: Float, hasText: Boolean) {
        val look = dialogLook()
        val colors = palette(look)
        surface(x, y, w, h, 24f, look)
        text(context.getString(R.string.dialog_blur_title), x + 16f, y + if (hasText) 28f else 24f,
            w - 32f, 13f, 500, colors.onSurface)
        if (hasText) {
            text(context.getString(R.string.dialog_blur_summary), x + 16f, y + 48f, w - 32f, 10f,
                400, colors.onSurfaceVariant)
        }
        val button = (w - 32f - 8f) / 2
        val buttonY = y + h - (if (hasText) 42f else 36f)
        for (i in 0..1) {
            val buttonX = x + 16f + i * (button + 8f)
            fill(buttonX, buttonY, button, 26f, 13f, if (i == 0) colors.control else colors.primary)
            text(context.getString(if (i == 0) android.R.string.cancel else android.R.string.ok),
                buttonX + button / 2, buttonY + 16.5f, button - 8f, 10.5f, 500,
                if (i == 0) colors.onSurface else colors.onPrimary, Paint.Align.CENTER)
        }
    }

    // What the settings make of each surface

    /** The glass under a [Look]; [blur] is a real radius in dp. */
    private sealed class Glass(val blur: Float)

    /** The slab of the iOS style, or just the blur without [bends] and with the colors as is. */
    private class IosGlass(
        blur: Float,
        val saturation: Float = 1f,
        val gain: Float = 1f,
        val lift: Float = 0f,
        val cap: Float = NO_CAP,
        val bends: Boolean = false,
        /** Whether a line at the very edge shows what is beyond it. */
        val hasRay: Boolean = false,
    ) : Glass(blur)

    private class ColorOSGlass(
        blur: Float,
        val material: ColorOSMaterial,
        val gain: Float = 1f,
        val lift: Float = 0f,
        val highlight: Float = 1f,
    ) : Glass(blur)

    /** HIGHLIGHT is only there with the edge highlight of blur, the others also have their own. */
    private enum class Edge { NONE, HIGHLIGHT, TILE, CARD, CARD_WITHOUT_LINE }

    /** [fill] lies over the glass, or is the whole surface without one. */
    private data class Look(
        val fill: Int,
        val glass: Glass? = null,
        val edge: Edge = Edge.NONE,
        val isDark: Boolean,
    )

    private fun solid(color: Int) = Look(color, isDark = theme.isNight)

    private fun palette(look: Look) = if (look.isDark) dark else theme

    private fun tileLook(): Look {
        val s = state
        return when {
            s.shadeKind == ShadeLook.Kind.NOTHING_PANEL -> solid(nothingSurface())
            s.shadeKind == ShadeLook.Kind.COLOROS -> Look(
                fill = 0,
                glass = ColorOSGlass(PANEL_BLUR * s.tileBlur,
                    if (theme.isNight) ColorOSMaterial.TILE else ColorOSMaterial.LIGHT_TILE),
                edge = Edge.HIGHLIGHT,
                isDark = true,
            )
            s.hasGlass -> {
                val isDark = s.isGlassDark || theme.isNight
                val blur = s.tileBlur * when {
                    s.hasColorOSShade -> PANEL_BLUR
                    s.isGlassDark -> WINDOW_BLUR * s.blurStrength
                    else -> GLASS_SHADE_BLUR * s.blurStrength
                }
                Look(
                    fill = if (isDark) glassFill(GLASS_SURFACE) else 0x8CFFFFFF.toInt(),
                    glass = when {
                        s.hasColorOSGlass -> colorOS(blur, ColorOSMaterial.TILE)
                        isDark -> ios(blur, saturation = 1.76f, gain = .42f)
                        else -> ios(blur, saturation = 1.1f, gain = .9f, hasRay = true)
                    },
                    edge = if (s.hasColorOSGlass) Edge.HIGHLIGHT else Edge.TILE,
                    isDark = isDark,
                )
            }
            else -> plainSurface()
        }
    }

    /** What lies on a tile, or the empty part of a slider. */
    private fun controlFill(look: Look): Int = when {
        !state.hasGlass -> palette(look).control
        look.isDark -> glassFill(GLASS_CONTROL)
        else -> theme.control
    }

    private fun glassFill(color: Int) =
        withBlurTint(tinted(scaleAlpha(color, state.tileFrost), state.tint))

    /** A notification in the shade, which has no blur of its own but in the ColorOS shade. */
    private fun cardLook(): Look {
        val s = state
        return when (s.shadeKind) {
            ShadeLook.Kind.NOTHING_PANEL -> solid(nothingSurface())
            ShadeLook.Kind.COLOROS -> Look(
                fill = cardTintFill(),
                glass = ColorOSGlass(PANEL_BLUR * s.tileBlur,
                    if (theme.isNight) ColorOSMaterial.SHADE_CARD else ColorOSMaterial.LIGHT_TILE),
                edge = Edge.HIGHLIGHT,
                isDark = true,
            )
            ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS ->
                Look(tinted(0x21E3E3E3, s.cardTint), null, Edge.CARD_WITHOUT_LINE, true)
            ShadeLook.Kind.LIQUID_GLASS -> {
                val isDark = s.isGlassDark || theme.isNight
                val fill = if (isDark) withBlurTint(0x59121216) else 0xA6F2F2F2.toInt()
                Look(tinted(fill, s.cardTint), null, Edge.CARD, isDark)
            }
            ShadeLook.Kind.STYLE -> plainSurface()
        }
    }

    private fun headsUpLook(): Look {
        val s = state
        if (!s.hasGlass) return solid(theme.surface)
        if (!s.hasColorOSShade) return faceLook(WINDOW_BLUR * s.headsUpBlur, hasText = true)
        return Look(
            // Over a light app the white text needs more behind it.
            fill = ColorUtils.compositeColors(cardTintFill(),
                if (theme.isNight) 0 else 0x80000000.toInt()),
            glass = colorOS(HEADS_UP_BLUR * s.headsUpBlur, ColorOSMaterial.HEADS_UP),
            edge = Edge.HIGHLIGHT,
            isDark = true,
        )
    }

    private fun lockLook(hasText: Boolean, blur: Float = state.lockBlur): Look =
        if (state.hasGlass) faceLook(WINDOW_BLUR * blur, hasText)
        else solid(theme.surface)

    /** Lock icon and shortcuts: ColorOS dark tile glass when active, else the lock look. */
    private fun lockControlLook(blur: Float): Look =
        if (state.hasColorOSLockscreenGlass) {
            Look(
                fill = 0,
                glass = ColorOSGlass(
                    WINDOW_BLUR * if (state.hasGlass) blur else 1f,
                    ColorOSMaterial.TILE),
                edge = Edge.HIGHLIGHT,
                isDark = true,
            )
        } else {
            lockLook(hasText = false, blur)
        }

    /** Glass right over an app or the wallpaper, on which its content has to stay readable. */
    private fun faceLook(blur: Float, hasText: Boolean): Look {
        val isDark = state.isGlassDark || theme.isNight
        val fill = when {
            state.isGlassDark -> 0x8C1C1C1E.toInt()
            isDark -> 0
            hasText -> 0x66FFFFFF
            else -> 0x33FFFFFF
        }
        val tinted = withBlurTint(fill)
        return Look(
            fill = if (hasText) tinted(tinted, state.cardTint) else tinted,
            glass = when {
                state.isGlassDark -> colorOS(blur, ColorOSMaterial.TILE)
                isDark -> ios(blur, saturation = 1.3f, gain = 1f, lift = .125f,
                    cap = if (hasText) .35f else .43f, hasRay = true)
                else -> ios(blur, saturation = 1.2f, gain = .63f, lift = .4f, hasRay = true)
            },
            edge = if (state.isGlassDark) Edge.HIGHLIGHT else Edge.CARD,
            isDark = isDark,
        )
    }

    private fun dialogLook(): Look {
        val s = state
        val blur = WINDOW_BLUR * s.blurStrength
        val hasTint = Color.alpha(s.blurTint) != 0
        if (!s.areDialogsBlurred) return solid(theme.surface)
        if (blur == 0f && !hasTint) {
            // The edge highlight needs no blur under it.
            return solid(theme.surface).let { if (s.rim.enabled) it.copy(edge = Edge.HIGHLIGHT) else it }
        }
        return Look(
            // The tint takes the place of the color of the dialog.
            fill = if (hasTint) s.blurTint
                else withAlpha(theme.surface, if (theme.isNight) .54f else .85f),
            glass = when {
                !s.hasDialogGlass -> IosGlass(blur)
                s.hasColorOSGlass -> colorOS(blur, ColorOSMaterial.TILE)
                else -> ios(blur, saturation = 1.1f, gain = .9f, hasRay = true)
            },
            edge = Edge.HIGHLIGHT,
            isDark = theme.isNight,
        )
    }

    /** A surface on a shade without glass. */
    private fun plainSurface() =
        solid(if (state.isShadeBlurred) theme.surfaceEffect else theme.surface)

    private fun nothingSurface() = if (theme.isNight) 0xFF1B1B1B.toInt() else 0xFFD1D1D1.toInt()

    private fun ios(
        blur: Float, saturation: Float, gain: Float, lift: Float = 0f, cap: Float = NO_CAP,
        hasRay: Boolean = false,
    ) = IosGlass(blur, saturation, gain * tintGain(), lift + tintLift(), cap, true, hasRay)

    private fun colorOS(blur: Float, material: ColorOSMaterial) =
        ColorOSGlass(blur, material, tintGain(), tintLift(), state.highlight)

    // The tint darkens glass by its gain and lightens it towards white.
    private fun tintGain() = 1f + .45f * minOf(state.tint, 0f)

    private fun tintLift() = .2f * maxOf(state.tint, 0f)

    /** The card tint over a card whose material is its fill. */
    private fun cardTintFill(): Int =
        withAlpha(if (state.cardTint > 0f) Color.WHITE else Color.BLACK, abs(state.cardTint) * .35f)

    private fun drawShadeBackdrop() {
        val s = state
        when {
            s.shadeKind == ShadeLook.Kind.NOTHING_PANEL ->
                canvas.drawColor(if (theme.isNight) 0xFF0D0D0D.toInt() else 0xFFE2E2E2.toInt())
            s.hasColorOSShade -> {
                val material =
                    if (theme.isNight) ColorOSMaterial.PANEL else ColorOSMaterial.LIGHT_PANEL
                val blur = PANEL_BLUR * s.tileBlur
                backdrop(if (s.hasGlass) colorOS(blur, material) else ColorOSGlass(blur, material))
            }
            s.hasGlass && s.hasColorOSGlass -> {
                backdrop(colorOS(WINDOW_BLUR * s.blurStrength, ColorOSMaterial.PANEL))
                canvas.drawColor(scaleAlpha(0x52000000, s.shadeDim))
            }
            s.hasGlass -> {
                backdrop(IosGlass(GLASS_SHADE_BLUR * s.blurStrength, .5f, 1.04f * tintGain(),
                    .02f + tintLift()))
                canvas.drawColor(
                    if (theme.isNight) scaleAlpha(0x99000000.toInt(), s.shadeDim)
                    else 0x99F0F2F7.toInt())
            }
            else -> {
                if (s.isShadeBlurred) backdrop(IosGlass(WINDOW_BLUR * s.blurStrength))
                canvas.drawColor(stylePanel(s.shadeStyle, s.isShadeBlurred))
            }
        }
    }

    /** The panel color of a shade style, see Spec in ShadeColors. */
    private fun stylePanel(style: Int, isBlurred: Boolean): Int {
        if (style != STYLE_NEUTRAL && style != STYLE_TINTED) {
            return if (isBlurred) theme.panel else theme.solidPanel
        }
        val isTinted = style == STYLE_TINTED
        val hue = Cam.fromInt(context.getColor(
            if (isTinted) android.R.color.system_accent1_500
            else android.R.color.system_neutral1_500)).hue
        val night = theme.isNight
        if (!isBlurred) {
            return if (isTinted) Cam.getInt(hue, if (night) 16f else 14f, if (night) 13f else 92f)
            else Cam.getInt(hue, if (night) 4f else 3f, if (night) 10f else 95f)
        }
        return if (isTinted) {
            ColorUtils.compositeColors(
                withAlpha(Cam.getInt(hue, if (night) 26f else 22f, if (night) 16f else 93f),
                    if (night) .58f else .62f),
                theme.panelScrim)
        } else {
            withAlpha(Cam.getInt(hue, if (night) 4f else 2f, if (night) 8f else 98f),
                if (night) .4f else .55f)
        }
    }

    // Drawing

    private fun backdrop(glass: Glass) {
        if (!canvas.isHardwareAccelerated) return
        // A little larger than the view, so that no edge shows.
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        rect.inset(-EDGE_MARGIN, -EDGE_MARGIN)
        drawGlass(glass, rect, 0f)
    }

    /** Draws a surface, with [content] under its edge. */
    private fun surface(
        x: Float, y: Float, w: Float, h: Float, r: Float, look: Look,
        content: (() -> Unit)? = null,
    ) {
        place(x, y, w, h)
        val radius = r * unit
        if (look.glass != null) {
            if (canvas.isHardwareAccelerated) {
                drawGlass(look.glass, rect, radius)
            } else {
                paint.color = if (look.isDark) 0x99303036.toInt() else 0x99F2F2F7.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
        }
        paint.color = look.fill
        canvas.drawRoundRect(rect, radius, radius, paint)
        content?.invoke()
        place(x, y, w, h)
        drawEdge(look.edge, radius)
    }

    /** Draws the wallpaper behind [bounds] in the view as [glass]. */
    private fun drawGlass(glass: Glass, bounds: RectF, radius: Float) {
        val blur = glass.blur * BLUR_SCALE * unit
        drawNode(bounds, blur) { left, top ->
            val shader = when (glass) {
                is IosGlass -> iosShader.apply {
                    val side = minOf(bounds.width(), bounds.height())
                    val dispersion = state.dispersion * DISPERSION_GAIN
                    val bend = if (glass.bends) {
                        minOf(minOf(side * .5f, 60f * unit) * state.refraction,
                            side / (1f + dispersion))
                    } else {
                        0f
                    }
                    setFloatUniform("dome", maxOf(minOf(side * .25f, 20f * unit), 1f), bend)
                    setFloatUniform("ray", unit, RAY_REACH * unit,
                        if (glass.hasRay && bend > 0f) .6f else 0f)
                    setFloatUniform("dispersion", dispersion)
                    setFloatUniform("tone", glass.saturation, glass.gain, glass.lift, glass.cap)
                }
                is ColorOSGlass -> colorOSShader.apply {
                    val material = glass.material
                    // The edge highlight takes the place of the lit line.
                    val line = if (state.rim.enabled) null else material.line
                    val strength = glass.highlight
                    // The line is set in pixels of a screen with 2.5 of them in a dp.
                    val px = .35f * unit
                    setFloatUniform("modes", material.modes)
                    setFloatUniform("color0", material.colors[0])
                    setFloatUniform("color1", material.colors[1])
                    setFloatUniform("color2", material.colors[2])
                    setFloatUniform("color3", material.colors[3])
                    setFloatUniform("lift", glass.gain, glass.lift)
                    setFloatUniform("tint", floats(if (material.isPanel) 0 else state.blurTint))
                    setFloatUniform("rimWidth", 2f * px, 9f * px, 2f * px, 6f * px)
                    setFloatUniform("rimAlpha", (line?.bottom ?: 0f) * strength,
                        (line?.top ?: 0f) * strength)
                    setFloatUniform("rimFade", line?.fade ?: NO_FADE)
                    setFloatUniform("glow", (line?.glow ?: 0f) * strength, 40f * px,
                        (line?.glowOffset ?: 0f) * px)
                }
            }
            shader.setFloatUniform("bounds", bounds.left - left, bounds.top - top,
                bounds.right - left, bounds.bottom - top)
            shader.setFloatUniform("radius", radius)
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            if (blur < MIN_BLUR) lens
            else RenderEffect.createChainEffect(lens,
                RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
        }
    }

    /** The capsule of LiquidTabBar, with the class that apps draw it with. */
    private fun tabBarGlass(x: Float, y: Float, w: Float, h: Float) {
        place(x, y, w, h)
        if (!canvas.isHardwareAccelerated) {
            paint.color = if (theme.isNight) LiquidGlass.TINT_DARK else LiquidGlass.TINT_LIGHT
            canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint)
            return
        }
        val blur = TAB_BAR_BLUR * BLUR_SCALE * unit
        drawNode(rect, blur) { left, top ->
            tabBarGlass
                .setShape(rect.left - left, rect.top - top, rect.right - left, rect.bottom - top,
                    rect.height() / 2)
                .setRestingLens(rect.width(), rect.height(), unit, 1f)
                .setLook(blur, 1.5f, if (theme.isNight) .35f else .5f,
                    if (theme.isNight) LiquidGlass.TINT_DARK else LiquidGlass.TINT_LIGHT)
                .build()
        }
    }

    /**
     * Draws the wallpaper again through an effect, in a node with enough of it around [bounds] for
     * the blur and the ray. [effect] gets the place of the node in the view.
     */
    private inline fun drawNode(
        bounds: RectF, blur: Float, effect: (left: Int, top: Int) -> RenderEffect,
    ) {
        val margin = blur * 2 + RAY_REACH * unit
        val left = floor(bounds.left - margin).toInt().coerceAtLeast(0)
        val top = floor(bounds.top - margin).toInt().coerceAtLeast(0)
        val right = ceil(bounds.right + margin).toInt().coerceAtMost(width)
        val bottom = ceil(bounds.bottom + margin).toInt().coerceAtMost(height)
        if (right <= left || bottom <= top) return
        if (usedNodes == nodes.size) nodes.add(RenderNode("GlassPreviewSurface"))
        val node = nodes[usedNodes++]
        node.setPosition(left, top, right, bottom)
        val recording = node.beginRecording()
        try {
            recording.translate(-left.toFloat(), -top.toFloat())
            recording.drawRenderNode(wallpaper)
        } finally {
            node.endRecording()
        }
        node.setRenderEffect(effect(left, top))
        canvas.drawRenderNode(node)
    }

    /** The edge of the surface at [rect], as LiquidGlass.drawRim in SystemUI has it. */
    private fun drawEdge(edge: Edge, radius: Float) {
        if (edge == Edge.NONE) return
        if (state.rim.enabled) {
            // A painter keeps what it made for one size.
            if (usedRims == rims.size) rims.add(AxBlurRimPainter())
            rims[usedRims++].draw(canvas, state.rim, unit, rect.left, rect.top, rect.right,
                rect.bottom, radius, null, 255)
            return
        }
        if (edge == Edge.HIGHLIGHT) return
        paint.style = Paint.Style.STROKE
        val line = if (edge == Edge.CARD_WITHOUT_LINE) 0f else .8f * unit
        if (line > 0f) {
            paint.strokeWidth = line
            paint.color = 0x59000000
            strokeInside(line / 2, radius)
        }
        val strength = state.highlight * if (edge == Edge.TILE) 1f else .3f * state.highlight
        val width = unit
        paint.strokeWidth = width
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom,
            IntArray(RIM_ALPHAS.size) { withAlpha(Color.WHITE, RIM_ALPHAS[it] * strength) },
            RIM_STOPS, Shader.TileMode.CLAMP)
        strokeInside(line + width / 2, radius)
        paint.shader = null
        paint.style = Paint.Style.FILL
    }

    private fun strokeInside(inset: Float, radius: Float) {
        inner.set(rect)
        inner.inset(inset, inset)
        val r = maxOf(radius - inset, 0f)
        canvas.drawRoundRect(inner, r, r, paint)
    }

    private fun fill(x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
        place(x, y, w, h)
        paint.color = color
        canvas.drawRoundRect(rect, r * unit, r * unit, paint)
    }

    private fun icon(id: Int, x: Float, y: Float, size: Float, color: Int) {
        place(x, y, size, size)
        drawIconRaw(id, rect.left, rect.top, rect.width(), color)
    }

    private fun drawIconRaw(id: Int, left: Float, top: Float, sizePx: Float, color: Int) {
        val icon = icons.getOrPut(id) { context.getDrawable(id)?.mutate() } ?: return
        icon.setTint(color)
        icon.setBounds(left.roundToInt(), top.roundToInt(),
            (left + sizePx).roundToInt(), (top + sizePx).roundToInt())
        icon.draw(canvas)
    }

    /** One line of text with its baseline at [y], from [x] on or centered there. */
    private fun text(
        text: String, x: Float, y: Float, maxWidth: Float, size: Float, weight: Int, color: Int,
        align: Paint.Align = Paint.Align.LEFT,
    ) {
        val wght = weight.coerceIn(100, 1000)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, wght, false)
        // The system font can be one that sets its weight on an axis only.
        textPaint.setFontVariationOverride("'wght' $wght")
        textPaint.textSize = size * unit
        textPaint.color = color
        textPaint.textAlign =
            if (isRtl && align == Paint.Align.LEFT) Paint.Align.RIGHT else align
        val shown =
            TextUtils.ellipsize(text, textPaint, maxWidth * unit, TextUtils.TruncateAt.END)
        canvas.drawText(shown, 0, shown.length, originX + (if (isRtl) areaWidth - x else x) * unit,
            originY + y * unit, textPaint)
    }

    /** Puts [rect] at a place in the scene, which is mirrored in a right to left layout. */
    private fun place(x: Float, y: Float, w: Float, h: Float) {
        val left = originX + (if (isRtl) areaWidth - x - w else x) * unit
        val top = originY + y * unit
        rect.set(left, top, left + w * unit, top + h * unit)
    }

    private fun padding(dp: Float) = minOf(dp * density, sceneHeight * .1f)

    private fun fittingUnit(w: Float, h: Float, paddingDp: Float): Float {
        val padding = padding(paddingDp) * 2
        return maxOf(minOf((width - padding) / w, (sceneHeight - padding) / h), .01f)
    }

    /** Fits an area to the view. It may get wider than [w], up to [maxWidth], to fill it. */
    private fun fit(w: Float, h: Float, maxWidth: Float, paddingDp: Float) {
        unit = fittingUnit(w, h, paddingDp)
        areaWidth = ((width - padding(paddingDp) * 2) / unit).coerceIn(w, maxOf(w, maxWidth))
        originX = (width - areaWidth * unit) / 2f
        originY = (sceneHeight - h * unit) / 2f
    }

    private fun recordWallpaper() {
        if (wallpaper.hasDisplayList() && wallpaper.width == width && wallpaper.height == height) {
            return
        }
        wallpaper.setPosition(0, 0, width, height)
        try {
            drawWallpaper(wallpaper.beginRecording())
        } finally {
            wallpaper.endRecording()
        }
    }

    /** A wallpaper with bright shapes, so what the glass bends at its rim can be seen. */
    private fun drawWallpaper(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, w * .4f, h,
            if (theme.isNight) 0xFF3B2440.toInt() else 0xFF9A8FC4.toInt(),
            if (theme.isNight) 0xFF101527.toInt() else 0xFF7C93C9.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(w * .25f, h * .15f, maxOf(w, h) * .8f,
            withAlpha(accent, .75f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(w * .85f, h * .8f, maxOf(w, h) * .6f, 0x99FF7A59.toInt(),
            Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = 0x80FFFFFF.toInt()
        canvas.drawCircle(w * .72f, h * .28f, w * .09f, paint)
        paint.color = 0x80FFD166.toInt()
        canvas.drawCircle(w * .18f, h * .62f, w * .12f, paint)
        paint.strokeWidth = w * .022f
        BANDS.forEachIndexed { i, color ->
            val x = w * (i * .22f - .1f)
            paint.color = color
            canvas.drawLine(x, 0f, x + w * .2f, h, paint)
        }
    }

    // Colors

    private fun withBlurTint(color: Int) = ColorUtils.compositeColors(state.blurTint, color)

    /** Moves [color] towards white for a positive [amount] and towards black for a negative one. */
    private fun tinted(color: Int, amount: Float): Int {
        if (amount == 0f) return color
        val target = if (amount > 0f) 255 else 0
        val t = abs(amount)
        fun mix(c: Int) = (c + (target - c) * t).roundToInt()
        val alpha = Color.alpha(color)
        return Color.argb((alpha + (255 - alpha) * t * .35f).roundToInt(), mix(Color.red(color)),
            mix(Color.green(color)), mix(Color.blue(color)))
    }

    private fun scaleAlpha(color: Int, scale: Float) =
        ColorUtils.setAlphaComponent(color, (Color.alpha(color) * scale).toInt().coerceIn(0, 255))

    /** The colors of one theme. */
    private class Palette(context: Context) {
        val isNight = context.resources.configuration.isNightModeActive
        val primary = context.getColor(com.android.internal.R.color.materialColorPrimary)
        val onPrimary = context.getColor(com.android.internal.R.color.materialColorOnPrimary)
        val onSurface = context.getColor(com.android.internal.R.color.materialColorOnSurface)
        val onSurfaceVariant =
            context.getColor(com.android.internal.R.color.materialColorOnSurfaceVariant)
        val surface =
            context.getColor(com.android.internal.R.color.materialColorSurfaceContainerHigh)
        val surfaceEffect =
            context.getColor(com.android.internal.R.color.customColorSurfaceEffect1)
        /** What lies on a surface, such as the circle of an icon. */
        val control = if (isNight) GLASS_CONTROL else 0x14000000
        val panelScrim = context.getColor(com.android.internal.R.color.shade_panel_scrim)
        val panel = ColorUtils.compositeColors(
            ColorUtils.compositeColors(
                context.getColor(com.android.internal.R.color.shade_panel_fg),
                context.getColor(com.android.internal.R.color.shade_panel_bg)),
            panelScrim)
        val solidPanel = context.getColor(com.android.internal.R.color.shade_panel_fallback)
        /** What dual tone tints with. */
        val scrim = context.getColor(
            if (isNight) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
    }

    /** The lit line on the edge of a material, see CosRimTemplate in BlurFilter. */
    private class EdgeLine(
        val bottom: Float, val top: Float, val fade: FloatArray, val glow: Float,
        val glowOffset: Float,
    )

    /** The blend modes and colors that BlurFilter makes the glass of ColorOS with. */
    private enum class ColorOSMaterial(
        val modes: FloatArray, colors: IntArray, val line: EdgeLine?,
    ) {
        PANEL(floatArrayOf(5f, 2f, 0f, 0f),
            intArrayOf(0xA6000000.toInt(), 0x33999999, 0, 0), null),
        LIGHT_PANEL(floatArrayOf(5f, 2f, 0f, 0f),
            intArrayOf(0x92000000.toInt(), 0x66999999, 0, 0), null),
        TILE(floatArrayOf(5f, 2f, 5f, 3f),
            intArrayOf(0xA6000000.toInt(), 0x33999999, 0x40404040, 0x667B7B7B), LINE),
        LIGHT_TILE(floatArrayOf(5f, 2f, 5f, 3f),
            intArrayOf(0x92000000.toInt(), 0x66999999, 0x19404040, 0x4D737373), LIGHT_LINE),
        SHADE_CARD(floatArrayOf(5f, 2f, 5f, 3f),
            intArrayOf(0xA6000000.toInt(), 0x33999999, 0x59404040, 0x66737373), LINE),
        HEADS_UP(floatArrayOf(5f, 3f, 0f, 0f),
            intArrayOf(0x8C595959.toInt(), 0xFF333333.toInt(), 0, 0), HEADS_UP_LINE);

        val colors = Array(colors.size) { floats(colors[it]) }
        val isPanel = line == null
    }

    private companion object {
        const val AREA_WIDTH = 340f
        const val AREA_HEIGHT = 208f
        const val WIDE_WIDTH = 600f
        const val WIDE_HEIGHT = 124f
        /** The scenes with a single surface. */
        const val SINGLE_WIDTH = 340f
        const val SINGLE_HEIGHT = 124f
        const val MINI_WIDTH = 132f
        const val MINI_HEIGHT = 76f
        const val PADDING_DP = 16f
        const val MINI_PADDING_DP = 10f
        const val GAP = 10f
        const val CARD_GAP = 8f

        // Radii of blur in the system, in dp. The panel of ColorOS has 250 pixels.
        const val WINDOW_BLUR = 34f
        const val GLASS_SHADE_BLUR = 13.3f
        const val HEADS_UP_BLUR = 14f
        const val PANEL_BLUR = 100f
        const val TAB_BAR_BLUR = 20f
        /** The scene and its wallpaper are smaller than a screen, and so is their blur. */
        const val BLUR_SCALE = .25f
        /** And so are the colors that the edge splits off, too little to be seen. */
        const val DISPERSION_GAIN = 4f
        const val MIN_BLUR = .5f
        const val RAY_REACH = 16f
        const val EDGE_MARGIN = 4f
        const val NO_CAP = 2f

        const val GLASS_SURFACE = 0x3AFFFFFF
        const val GLASS_CONTROL = 0x3DFFFFFF
        val BRIGHTNESS = 0xFFFFCC00.toInt()
        val VOLUME = 0xFF32ADE6.toInt()

        // The entries of the shade style; the first one has the colors of Android.
        const val STYLE_NEUTRAL = 1
        const val STYLE_TINTED = 2

        val RIM_ALPHAS = floatArrayOf(.9f, .06f, .02f, .04f, .4f)
        val RIM_STOPS = floatArrayOf(0f, .18f, .5f, .82f, 1f)
        val NO_FADE = floatArrayOf(0f, 1f, 0f, 1f)
        val LINE = EdgeLine(.35f, .4f, floatArrayOf(.25f, .6f, .15f, .5f), .07f, 25f)
        val LIGHT_LINE = EdgeLine(.25f, .6f, floatArrayOf(.25f, .6f, .15f, .5f), .15f, 36f)
        val HEADS_UP_LINE = EdgeLine(.4f, .4f, floatArrayOf(.2f, .5f, .2f, .5f), .07f, 25f)

        /** The bands of the wallpaper. The ones that the clock lies on are not white. */
        val BANDS = intArrayOf(0xB3FFB347.toInt(), 0xB3FFFFFF.toInt(), 0xB32EC4B6.toInt(),
            0xB3FF6B5E.toInt(), 0xB3FFFFFF.toInt())

        val TAB_ICONS = intArrayOf(R.drawable.ic_home, R.drawable.ic_homepage_search,
            R.drawable.ic_music_note, R.drawable.ic_settings_24dp)

        const val MEDIA_LIGHT_DESIGN_SIZE = 483f
        val MEDIA_ART_COLORS = intArrayOf(0xFF7B61FF.toInt(), 0xFFD966B8.toInt(), 0xFFFF9B6A.toInt())
        val MEDIA_LIGHT_COLOR = 0xFFD8B4FF.toInt()
        val MEDIA_LIGHT_RGB = floatArrayOf(0xD8 / 255f, 0xB4 / 255f, 1f)
        val STOCK_SIGNAL_BARS_SP = floatArrayOf(5f, 7.5f, 10f, 12f)

        fun withAlpha(color: Int, alpha: Float) =
            ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).roundToInt())

        fun floats(color: Int) = floatArrayOf(Color.red(color) / 255f, Color.green(color) / 255f,
            Color.blue(color) / 255f, Color.alpha(color) / 255f)

        fun darkContext(context: Context): Context {
            val override = Configuration()
            override.uiMode = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            return context.createConfigurationContext(override)
        }

        /** The distance to a rounded rect, and the way out of it. */
        const val SHAPE = """
            uniform shader content;
            uniform float4 bounds;
            uniform float radius;

            float roundRect(float2 p, float2 h, float r) {
                float2 q = abs(p) - (h - r);
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }

            float2 outward(float2 p, float2 h, float r) {
                float2 q = abs(p) - (h - r);
                float2 n = (q.x > 0.0 && q.y > 0.0) ? normalize(q)
                        : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
                return n * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
            }
        """

        /**
         * LiquidGlassEffect of BlurFilter. The sharp wallpaper it mixes in at the edge is left out,
         * as an effect has a single input.
         */
        const val IOS_GLASS = SHAPE + """
            // x: how far in from the edge the glass is curved, y: how far the edge looks inwards.
            uniform float2 dome;
            // The line at the very edge that bends outwards. x: width, y: reach, z: opacity.
            uniform float3 ray;
            uniform float dispersion;
            // x: saturation, y: gain, z: lift, w: the brightest it may get.
            uniform float4 tone;

            half4 main(float2 xy) {
                float2 p = xy - (bounds.xy + bounds.zw) * 0.5;
                float2 h = (bounds.zw - bounds.xy) * 0.5;
                float r = min(radius, min(h.x, h.y));
                float d = roundRect(p, h, r);
                if (d > 1.0) return half4(0.0);
                float2 n = outward(p, h, min(r * 1.5, min(h.x, h.y)));

                float u = 1.0 - clamp(-d / dome.x, 0.0, 1.0);
                float2 bend = n * dome.y * (1.0 - sqrt(1.0 - u * u));
                float2 src = xy - bend;
                half3 rgb = content.eval(src).rgb;
                float2 split = bend * dispersion;
                if (dot(split, split) > 0.25) {
                    rgb.r = content.eval(src - split).r;
                    rgb.b = content.eval(src + split).b;
                }
                if (ray.z > 0.0 && -d < ray.x) {
                    float v = 1.0 - clamp(-d / ray.x, 0.0, 1.0);
                    float2 outside = xy + n * ray.y * (1.0 - sqrt(1.0 - v * v));
                    rgb = mix(rgb, content.eval(outside).rgb, half(ray.z));
                }

                half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
                rgb = mix(half3(luma), rgb, half(tone.x));
                rgb = max(rgb * half(tone.y) + half(tone.z), half3(0.0));
                half lit = sqrt(dot(rgb * rgb, half3(0.2126, 0.7152, 0.0722)));
                if (lit > half(tone.w)) rgb *= half(tone.w) / lit;
                float alpha = 1.0 - smoothstep(-0.75, 0.75, d);
                return half4(clamp(rgb, 0.0, 1.0), 1.0) * half(alpha);
            }
        """

        /** CosGlassEffect of BlurFilter, without the lens that only the dock has. */
        const val COLOR_OS_GLASS = SHAPE + """
            uniform float4 modes;
            uniform float4 color0;
            uniform float4 color1;
            uniform float4 color2;
            uniform float4 color3;
            // x: gain, y: lift.
            uniform float2 lift;
            uniform float4 tint;
            // The lit line: solid and faded out depths, below and above; its strength there; and
            // the parts of the way to the other side that it is full up to and gone from.
            uniform float4 rimWidth;
            uniform float2 rimAlpha;
            uniform float4 rimFade;
            // Strength, depth and height of the glow.
            uniform float3 glow;

            float peaked(float x, float k) { return 0.5 * (x + pow(x, k)); }

            half3 innerGlow(float2 pos, float2 halfSize, float d, half3 color) {
                float luma = dot(color, half3(0.2126, 0.7152, 0.0722));
                float room = clamp(1.96 - 1.6 * luma, 0.0, 1.0);
                float low = smoothstep(-glow.y, 0.0, pos.y + glow.z - 1.3 * halfSize.y);
                float spill = low * smoothstep(-glow.y, 0.0, d);
                return saturate(color + half(glow.x * room * room * peaked(spill, 8.0)));
            }

            half3 rimLight(float2 pos, float2 halfSize, float d, half3 color) {
                if (d < -max(rimWidth.y, rimWidth.w)) return color;
                float2 away = max(abs(pos), float2(0.001));
                float2 hit = away * min(halfSize.x / away.x, halfSize.y / away.y);
                float nearer = 0.5 * (hit.x + halfSize.y - hit.y) / (halfSize.x + halfSize.y);
                float along = pos.y > 0.0 ? nearer : 1.0 - nearer;
                float bottom = rimAlpha.x * (1.0 - smoothstep(rimFade.x, rimFade.y, along)) *
                        peaked(smoothstep(-rimWidth.y, -rimWidth.x, d), 10.0);
                float top = rimAlpha.y * (1.0 - smoothstep(rimFade.z, rimFade.w, 1.0 - along)) *
                        peaked(smoothstep(-rimWidth.w, -rimWidth.z, d), 10.0);
                float dark = 1.0 - min(1.2 * dot(color, half3(0.2126, 0.7152, 0.0722)), 1.0);
                half3 lit = saturate(2.0 * color + half(0.2 * dark * dark * dark * dark));
                return mix(color, lit, half(min(bottom + top, 1.0)));
            }

            half overlay(half s, half d) {
                return (d < 0.5) ? 2.0 * s * d : 1.0 - 2.0 * (1.0 - s) * (1.0 - d);
            }
            half3 overlay(half3 s, half3 d) {
                return half3(overlay(s.x, d.x), overlay(s.y, d.y), overlay(s.z, d.z));
            }
            half3 colorDodge(half3 s, half3 d) { return d / (1.0 - s); }
            half3 luminosity(half3 s, half3 d) {
                half dLum = dot(d, half3(0.3, 0.59, 0.11));
                half sLum = dot(s, half3(0.3, 0.59, 0.11));
                half3 c = d + (sLum - dLum);
                half minC = min(min(c.x, c.y), c.z);
                half maxC = max(max(c.x, c.y), c.z);
                if (minC < 0.0) return sLum + ((c - sLum) * sLum) / (sLum - minC);
                if (maxC > 1.0) return sLum + ((c - sLum) * (1.0 - sLum)) / (maxC - sLum);
                return c;
            }
            half3 layer(half3 col, float mode, half4 c) {
                if (mode == 2.0) return mix(col, overlay(c.rgb, col), c.a);
                if (mode == 3.0) return mix(col, colorDodge(c.rgb, col), c.a);
                if (mode == 5.0) return mix(col, luminosity(c.rgb, col), c.a);
                return col;
            }

            half4 main(float2 xy) {
                float2 halfSize = (bounds.zw - bounds.xy) * 0.5;
                float2 pos = xy - (bounds.xy + halfSize);
                float d = roundRect(pos, halfSize, min(radius, min(halfSize.x, halfSize.y)));
                if (d > 1.0) return half4(0.0);
                half3 rgb = content.eval(xy).rgb;
                rgb = layer(rgb, modes.x, half4(color0));
                rgb = layer(rgb, modes.y, half4(color1));
                rgb = layer(rgb, modes.z, half4(color2));
                rgb = layer(rgb, modes.w, half4(color3));
                rgb = saturate(rgb * half(lift.x) + half(lift.y));
                rgb = mix(rgb, half3(tint.rgb), half(tint.a));
                if (rimAlpha.x + rimAlpha.y + glow.x > 0.0) {
                    rgb = rimLight(pos, halfSize, d, rgb);
                    rgb = innerGlow(pos, halfSize, d, rgb);
                }
                float alpha = 1.0 - smoothstep(-0.75, 0.75, d);
                return half4(rgb, 1.0) * half(alpha);
            }
        """

        /** Shared SDF and perimeter-light functions of ColorOSLightShaders. */
        const val LIGHT_HELPERS = """
            float roundedBox(float2 p, float2 extent, float r) {
                float2 q = abs(p) - extent + r;
                return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
            }

            float2 perimeterLight(float2 pos, float2 extent, float d, float turn, float4 bands,
                    float4 spread, float curve, float curveMix) {
                float perimeter = (extent.x + extent.y) * 2.0;
                float lightAt = mod(turn + extent.x / perimeter * 0.5 + 0.5, 1.0);
                float2 dir = length(pos) > 0.001 ? normalize(pos) : float2(1.0, 0.0);
                float2 dirAbs = abs(dir);
                float2 onBox =
                    min(dirAbs.xy * extent.yx / max(float2(0.001), dirAbs.yx), extent) * sign(dir);
                float side = (lightAt <= 0.5 ? 1.0 : -1.0) * dot(float2(-extent.y, extent.x), onBox);
                float lightDistance = perimeter * min(lightAt, 1.0 - lightAt) * 2.0;
                float2 fromCorner = abs(onBox - extent);
                float here = fromCorner.x + fromCorner.y;
                float toNear = side >= 0.0 ? abs(lightDistance - here) : lightDistance + here;
                toNear = min(2.0 * perimeter - toNear, toNear);

                float near = smoothstep(spread.y * perimeter, spread.x * perimeter, toNear);
                float far = smoothstep(spread.w * perimeter, spread.z * perimeter, perimeter - toNear);
                float nearBand = smoothstep(-bands.y, -bands.x, d);
                float farBand = smoothstep(-bands.w, -bands.z, d);
                if (curveMix > 0.001) {
                    nearBand = mix(nearBand, pow(nearBand, curve), curveMix);
                    farBand = mix(farBand, pow(farBand, curve), curveMix);
                }
                return float2(near * nearBand, far * farBand);
            }

            float softLight(float a, float b) {
                float low = b - (1.0 - 2.0 * a) * b * (1.0 - b);
                float high = b + (2.0 * a - 1.0) * (sqrt(b) - b);
                return mix(low, high, step(0.5, a));
            }
        """

        /** Static artwork glow and lit rim of ColorOSCardLight. */
        const val COLOR_OS_MEDIA_LIGHT = LIGHT_HELPERS + """
            uniform float2 uSize;
            uniform float uRadius;
            uniform float3 uGlowColor;
            uniform float uGlowAlpha;
            uniform float uGlowLength;
            uniform float2 uGlowOffset;
            uniform float2 uGlowScale;
            uniform float3 uEdgeColor;
            uniform float4 uEdgeBands;
            uniform float2 uEdgeAlpha;
            uniform float4 uEdgeSpread;
            uniform float uEdgeTurn;
            uniform float uEdgeCurve;

            float grain(float2 p) {
                return fract(sin(dot(p.yx, float2(79.1214, 78.233))) * 43760.5453);
            }

            float4 over(float4 top, float4 under) {
                return top + under * (1.0 - top.a);
            }

            float4 glow(float2 xy, float2 pos, float2 extent, float radius) {
                float2 p = pos - uGlowOffset;
                float2 glowExtent = extent * uGlowScale;
                float corner = max(min(min(extent.x, extent.y), uGlowLength * 1.2), radius);
                float alpha = 0.0;
                if (abs(p.x) > glowExtent.x - corner || abs(p.y) > glowExtent.y - corner) {
                    float r = min(corner, min(glowExtent.x, glowExtent.y));
                    alpha = smoothstep(-uGlowLength, 0.0, roundedBox(p, glowExtent, r)) * uGlowAlpha;
                }
                float n = clamp((grain(xy / 1080.0) - 0.5) * 0.01 + 0.5, 0.0, 1.0);
                alpha = clamp(softLight(n, alpha), 0.0, 1.0);
                return float4(uGlowColor * alpha, alpha);
            }

            float4 edge(float2 pos, float2 extent, float d, float4 color) {
                if (d < -max(uEdgeBands.y, uEdgeBands.w)) return color;
                float2 light = perimeterLight(pos, extent, d, uEdgeTurn, uEdgeBands, uEdgeSpread,
                    6.0, uEdgeCurve);
                float nearAlpha = light.x * uEdgeAlpha.x;
                float farAlpha = light.y * uEdgeAlpha.y;
                float4 near = float4(uEdgeColor * nearAlpha, nearAlpha);
                float4 far = float4(uEdgeColor * farAlpha, farAlpha);
                return over(over(near, far), color);
            }

            half4 main(float2 xy) {
                float2 extent = uSize * 0.5;
                float2 pos = xy - extent;
                float radius = min(uRadius, min(extent.x, extent.y));
                float d = roundedBox(pos, extent, radius);
                float shape = smoothstep(1.0, -1.0, d);
                if (shape < 0.001) return half4(0.0);
                float4 color = glow(xy, pos, extent, radius);
                color = edge(pos, extent, d, color);
                return half4(color * shape);
            }
        """

        /** Perimeter edge sweep of ColorOSEdgeSweep. */
        const val COLOR_OS_EDGE_SWEEP = LIGHT_HELPERS + """
            uniform float2 uSize;
            uniform float uRadius;
            uniform float uTurn;
            uniform float4 uBands;
            uniform float4 uSpread;
            uniform float2 uAlpha;
            uniform float2 uCurve;

            half4 main(float2 xy) {
                float2 extent = uSize * 0.5;
                float2 pos = xy - extent;
                float d = roundedBox(pos, extent, clamp(uRadius, 0.0, min(extent.x, extent.y)));
                float shape = smoothstep(0.0, -2.0, d);
                if (shape <= 0.001 || d < -max(uBands.y, uBands.w)) return half4(0.0);
                float2 light =
                    perimeterLight(pos, extent, d, uTurn, uBands, uSpread, uCurve.x, uCurve.y);
                float a = clamp(uAlpha.x * light.x + uAlpha.y * light.y, 0.0, 1.0);
                return half4(a, a, a, a) * shape;
            }
        """
    }
}
