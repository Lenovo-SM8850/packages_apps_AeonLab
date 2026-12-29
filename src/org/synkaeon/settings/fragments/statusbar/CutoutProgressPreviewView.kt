/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.DisplayCutout
import android.view.DisplayInfo
import android.view.Surface
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator

import androidx.core.graphics.ColorUtils

import com.android.settings.R

import kotlin.math.max
import kotlin.math.min

import org.synkaeon.settings.utils.PreviewStage

/**
 * The top of the screen in its real size, with a sample download in the ring around the camera.
 * It draws what CutoutRingView of SystemUI does. It follows the stored settings while it is on
 * the screen, and [preview] shows a value that is not stored yet.
 */
class CutoutProgressPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val backdropPaint = Paint()
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val ringPaint = strokePaint()
    private val trackPaint = strokePaint()
    private val shinePaint = strokePaint()
    private val errorPaint = strokePaint()
    private val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val fileNamePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
        typeface = Typeface.DEFAULT_BOLD
    }

    /** The camera, or null on a display without one. */
    private var holePath: Path? = null
    private val holeBounds = RectF()
    private val gapBounds = RectF()
    private val ringBounds = RectF()
    private val badgeBounds = RectF()
    private val outline = Path()
    private val outlineMeasure = PathMeasure()
    private val segment = Path()
    private var rainbow: Shader? = null

    private var enabled = false
    private var ringColor = 0
    private var flashColor = 0
    private var useFlash = true
    private var opacity = 0
    private var glowRadius = 0f
    private var clockwise = true
    private var easing = 0
    private var showTrack = true
    private var trackOpacity = 0
    private var capsule = false
    private var finishStyle = FINISH_POP
    private var pulseMs = 0L
    private var styleMs = 0L
    private var showPercent = false
    private var percentPosition = 0
    private var percentX = 0f
    private var percentY = 0f
    private var showFileName = false
    private var fileName = ""
    private var fileNamePosition = 0
    private var fileNameX = 0f
    private var fileNameY = 0f
    private var showBadge = false

    private var dragKey: String? = null
    private var dragValue = 0

    private var visible = false
    private var animator: TimeAnimator? = null
    /** Where the sample is, in milliseconds from the start of the download; below 0 it fails. */
    private var clock = STILL_MS

    // The state of OverlayAnimationHelper
    private var finishing = false
    private var finishAlpha = 1f
    private var finishScale = 1f
    private var flash = 0f
    private var highlight = -1

    private val easeInOut = AccelerateDecelerateInterpolator()
    private val overshoot = OvershootInterpolator(2f * POP_INTENSITY)

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            val key = uri?.lastPathSegment ?: return
            if (!key.startsWith("cutout_progress_")) return
            updateLook()
            if (animator == null) return
            if (key == "cutout_progress_error_color") {
                clock = -ERROR_MS
            } else if (key.startsWith("cutout_progress_finish_") ||
                key == "cutout_progress_completion_pulse") {
                clock = PROGRESS_MS
            }
        }
    }

    /** Follows the stored settings. */
    fun applySettings() {
        dragKey = null
        updateLook()
    }

    /** Shows the setting [key] at [value] until [applySettings]. */
    fun preview(key: String, value: Int) {
        dragKey = key
        dragValue = value
        updateLook()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Secure.CONTENT_URI, true, observer, UserHandle.USER_ALL)
        updateHole()
        applySettings()
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        visible = false
        updateAnimation()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        updateAnimation()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        backdropPaint.shader = previewBackdrop(this)
        updateHole()
        updateLook()
        requestLayout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        backdropPaint.shader = previewBackdrop(this)
        updateHole()
        updateLook()
    }

    /** It leaves most of a low window, such as one in landscape, to the settings below it. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var height = resources.getDimension(R.dimen.preview_stage_height_compact)
        if (!PreviewStage.hasRoomAboveThumbs(context)) {
            val window = resources.configuration.screenHeightDp * density
            height = (window * MAX_WINDOW_PART_LANDSCAPE)
                .coerceIn(height * LANDSCAPE_MIN_PART, height)
        }
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(height.toInt(), heightMeasureSpec))
    }

    private fun int(key: String, default: Int) =
        if (key == dragKey) dragValue
        else Settings.Secure.getIntForUser(
            context.contentResolver, key, default, UserHandle.USER_CURRENT)

    private fun flag(key: String, default: Boolean) = int(key, if (default) 1 else 0) != 0

    /** A length in tenths of a dp, in pixels. */
    private fun dp10(key: String, default: Int) = int(key, default) / 10f * density

    /** A text size in tenths of an sp, in pixels. */
    private fun sp10(key: String, default: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, int(key, default) / 10f, resources.displayMetrics)

    /** Puts the hole as far along the stage as it is along the screen. */
    private fun updateHole() {
        holePath = null
        val display = uprightDisplay(this)
        val path = display?.let { DisplayCutout.fromResourcesForDisplay(resources, it)?.cutoutPath }
        if (display != null && path != null && !path.isEmpty) {
            path.computeBounds(holeBounds, true)
            val x = holeBounds.centerX()
            val shift = x / display.logicalWidth * width - x
            holeBounds.offset(shift, 0f)
            holePath = Path(path).apply { offset(shift, 0f) }
        }
        if (holePath == null) {
            val radius = NO_HOLE_RADIUS_DP * density
            holeBounds.set(width / 2f - radius, radius, width / 2f + radius, radius * 3)
        }
    }

    private fun updateLook() {
        enabled = flag("cutout_progress_enabled", false)

        val colorMode = int("cutout_progress_ring_color_mode", 0).coerceIn(0, COLOR_CUSTOM)
        ringColor = when (colorMode) {
            COLOR_ACCENT -> accentColor()
            COLOR_RAINBOW -> RAINBOW[0]
            else -> int("cutout_progress_ring_color", 0xFF2196F3.toInt())
        }
        opacity = int("cutout_progress_opacity", 90).coerceIn(0, 100)
        val stroke = dp10("cutout_progress_stroke_width_dp10", 20)
        ringPaint.strokeWidth = stroke
        clockwise = flag("cutout_progress_clockwise", true)
        easing = int("cutout_progress_easing", 0)
        glowRadius = if (flag("cutout_progress_glow_enabled", false))
            dp10("cutout_progress_glow_radius_dp10", 40) else 0f

        showTrack = flag("cutout_progress_bg_ring_enabled", true)
        trackOpacity = int("cutout_progress_bg_ring_opacity", 30).coerceIn(0, 100)
        trackPaint.color = int("cutout_progress_bg_ring_color", 0xFF808080.toInt())
        trackPaint.strokeWidth = stroke
        errorPaint.color = int("cutout_progress_error_color", 0xFFF44336.toInt())
        errorPaint.strokeWidth = stroke * 1.5f

        finishStyle = int("cutout_progress_finish_style", FINISH_POP).coerceIn(0, FINISH_SNAP)
        useFlash = flag("cutout_progress_finish_use_flash", true)
        flashColor = int("cutout_progress_finish_flash_color", Color.WHITE)
        shinePaint.color = flashColor
        shinePaint.strokeWidth = stroke * 1.2f
        pulseMs = 0
        styleMs = 0
        if (finishStyle != FINISH_SNAP) {
            if (flag("cutout_progress_completion_pulse", true)) pulseMs = 2 * PULSE_MS
            styleMs = (int("cutout_progress_finish_hold_ms", 500) +
                int("cutout_progress_finish_exit_ms", 500)).coerceIn(0, MAX_STYLE_MS).toLong()
        }

        showPercent = flag("cutout_progress_percent_enabled", false)
        percentPosition = int("cutout_progress_percent_position", 0).coerceIn(0, LAST_POSITION)
        percentPaint.textSize = sp10("cutout_progress_percent_size_sp10", 80)
        percentPaint.typeface = typeface(flag("cutout_progress_percent_bold", true))
        percentX = dp10("cutout_progress_percent_offset_x", 0)
        percentY = dp10("cutout_progress_percent_offset_y", 0)

        showFileName = flag("cutout_progress_filename_enabled", false)
        fileName = truncate(SAMPLE_FILE_NAME, int("cutout_progress_filename_max_chars", 20),
            int("cutout_progress_filename_truncate", 0))
        fileNamePosition = int("cutout_progress_filename_position", 4).coerceIn(0, LAST_POSITION)
        fileNamePaint.textSize = sp10("cutout_progress_filename_size_sp10", 70)
        fileNamePaint.typeface = typeface(flag("cutout_progress_filename_bold", false))
        fileNameX = dp10("cutout_progress_filename_offset_x", 0)
        fileNameY = dp10("cutout_progress_filename_offset_y", 0)

        updateRing()
        rainbow = if (colorMode != COLOR_RAINBOW) null
            else SweepGradient(ringBounds.centerX(), ringBounds.centerY(), RAINBOW, null).apply {
                setLocalMatrix(Matrix().apply {
                    setRotate(-90f, ringBounds.centerX(), ringBounds.centerY())
                })
            }
        updateBadge()
        updateAnimation()
        invalidate()
    }

    private fun updateRing() {
        val gap = int("cutout_progress_ring_gap_x1000", 1000) / 1000f
        gapBounds.set(holeBounds)
        gapBounds.inset(holeBounds.width() * (1 - gap) / 2, holeBounds.height() * (1 - gap) / 2)

        capsule = flag("cutout_progress_path_mode", false)
        var halfWidth = gapBounds.width() / 2
        var halfHeight = gapBounds.height() / 2
        if (!capsule) {
            halfWidth = max(halfWidth, halfHeight)
            halfHeight = halfWidth
        }
        halfWidth *= int("cutout_progress_ring_scale_x_x1000", 1000) / 1000f
        halfHeight *= int("cutout_progress_ring_scale_y_x1000", 1000) / 1000f
        val x = gapBounds.centerX() + dp10("cutout_progress_ring_offset_x_dp10", 0)
        val y = gapBounds.centerY() + dp10("cutout_progress_ring_offset_y_dp10", 0)
        ringBounds.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)

        // Starts at the middle of the top edge, as the circle does.
        val b = ringBounds
        val d = min(b.width(), b.height())
        outline.rewind()
        outline.moveTo(x, b.top)
        if (b.width() >= b.height()) {
            outline.arcTo(b.right - d, b.top, b.right, b.bottom, -90f, 180f, false)
            outline.arcTo(b.left, b.top, b.left + d, b.bottom, 90f, 180f, false)
        } else {
            outline.arcTo(b.left, b.top, b.right, b.top + d, -90f, 90f, false)
            outline.arcTo(b.left, b.bottom - d, b.right, b.bottom, 0f, 180f, false)
            outline.arcTo(b.left, b.top, b.right, b.top + d, 180f, 90f, false)
        }
        outline.close()
        outlineMeasure.setPath(outline, false)
    }

    /** CountBadgePainter */
    private fun updateBadge() {
        showBadge = flag("cutout_progress_show_count_badge", false)
        badgePaint.color = withLightness(ringColor) { it * .25f }
        badgePaint.alpha = opacity * 255 / 100 * 230 / 255
        badgeTextPaint.color = if (ColorUtils.calculateLuminance(ringColor) > .4f) Color.WHITE
            else withLightness(ringColor) { it + (1 - it) * .8f }
        badgeTextPaint.alpha = opacity * 255 / 100
        // The size counts as dp here, although its setting says sp.
        badgeTextPaint.textSize = dp10("cutout_progress_badge_text_size_sp10", 100)
        val halfWidth = max(badgeTextPaint.measureText(SAMPLE_COUNT) + 12 * density,
            20 * density) / 2
        val x = gapBounds.centerX() + dp10("cutout_progress_badge_offset_x_dp10", 0)
        val top = gapBounds.bottom + 4 * density + dp10("cutout_progress_badge_offset_y_dp10", 0)
        badgeBounds.set(x - halfWidth, top, x + halfWidth,
            top + badgeTextPaint.textSize + 6 * density)
    }

    /** The accent color of SystemUI, whose theme is not the one of Settings. */
    private fun accentColor(): Int =
        if (resources.configuration.isNightModeActive) {
            brighten(context.getColor(android.R.color.system_accent1_100), .5f)
        } else {
            context.getColor(android.R.color.system_accent1_600)
        }

    private fun updateAnimation() {
        val run = visible && enabled && ValueAnimator.areAnimatorsEnabled()
        if (run == (animator != null)) return
        animator?.cancel()
        animator = null
        clock = STILL_MS
        if (!run) return
        clock = 0
        animator = TimeAnimator().apply {
            setTimeListener { _, _, delta ->
                clock += delta
                if (clock >= PROGRESS_MS + pulseMs + styleMs + PAUSE_MS) clock = 0
                invalidate()
            }
            start()
        }
    }

    /** Sets what the finish style looks like [time] ms after the download is done. */
    private fun updateFinish(time: Long) {
        finishing = time >= 0 && time < pulseMs + styleMs
        finishAlpha = 1f
        finishScale = 1f
        flash = if (finishing) 1f else 0f
        highlight = -1
        if (!finishing) return
        if (time < pulseMs) {
            val part = easeInOut.getInterpolation(time % PULSE_MS / PULSE_MS.toFloat())
            finishAlpha = 1f - PULSE_DEPTH * if (time < PULSE_MS) part else 1f - part
            return
        }
        val position = (time - pulseMs) / styleMs.toFloat()
        if (finishStyle == FINISH_SEGMENTED) {
            flash = SEGMENTED_FLASH
            if (position < .6f) highlight = (position / .6f * (SEGMENTS + 2)).toInt()
            else finishAlpha = 1f - easeInOut.getInterpolation((position - .6f) / .4f)
        } else if (position < .4f) {
            finishScale = 1f + POP_GROWTH * overshoot.getInterpolation(position / .4f)
        } else {
            val out = easeInOut.getInterpolation((position - .4f) / .6f)
            finishScale = 1f + POP_GROWTH * (1f - out * .5f)
            finishAlpha = 1f - out
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)
        holePath?.let { canvas.drawPath(it, holePaint) }
        if (!enabled) return

        if (clock < 0) {
            // Blinks twice.
            val phase = (clock + ERROR_MS) * 4f / ERROR_MS % 2f
            errorPaint.alpha = ((if (phase < 1f) phase else 2f - phase) * 255).toInt()
            drawPart(canvas, 0f, 1f, errorPaint)
            return
        }

        updateFinish(clock - PROGRESS_MS)
        val percent = if (clock < PROGRESS_MS) (clock * 100 / PROGRESS_MS).toInt() else 0
        if (percent == 0 && !finishing) return

        canvas.save()
        canvas.scale(finishScale, finishScale, gapBounds.centerX(), gapBounds.centerY())
        val color = if (flash == 0f) ringColor else ColorUtils.blendARGB(
            ringColor, if (useFlash) flashColor else brighten(ringColor, flash), flash)
        ringPaint.color = color
        ringPaint.alpha = (opacity * 2.55f * finishAlpha).toInt()
        ringPaint.setShadowLayer(glowRadius, 0f, 0f, color)
        ringPaint.shader = if (finishing) null else rainbow
        if (!finishing) {
            if (showTrack) {
                trackPaint.alpha = trackOpacity * 255 / 100
                drawPart(canvas, 0f, 1f, trackPaint)
            }
            val progress = eased(percent / 100f)
            if (clockwise) drawPart(canvas, 0f, progress, ringPaint)
            else drawPart(canvas, 1f - progress, 1f, ringPaint)
            drawLabels(canvas, percent)
        } else if (finishStyle == FINISH_SEGMENTED) {
            shinePaint.alpha = (255 * finishAlpha).toInt()
            for (i in 0 until SEGMENTS) {
                val start = i / SEGMENTS.toFloat()
                drawPart(canvas, start, start + SEGMENT_LENGTH,
                    if (i == highlight || i == highlight - 1) shinePaint else ringPaint)
            }
        } else {
            drawPart(canvas, 0f, 1f, ringPaint)
        }
        if (showBadge) {
            val radius = badgeBounds.height() / 2
            canvas.drawRoundRect(badgeBounds, radius, radius, badgePaint)
            canvas.drawText(SAMPLE_COUNT, badgeBounds.centerX(), badgeBounds.centerY() -
                (badgeTextPaint.ascent() + badgeTextPaint.descent()) / 2, badgeTextPaint)
        }
        canvas.restore()
    }

    /** Draws the ring from [start] to [end], which count clockwise from the top. */
    private fun drawPart(canvas: Canvas, start: Float, end: Float, paint: Paint) {
        if (!capsule) {
            canvas.drawArc(ringBounds, 360f * start - 90f, 360f * (end - start), false, paint)
        } else if (end - start >= 1f) {
            canvas.drawPath(outline, paint)
        } else {
            val length = outlineMeasure.length
            segment.rewind()
            outlineMeasure.getSegment(start * length, end * length, segment, true)
            canvas.drawPath(segment, paint)
        }
    }

    private fun drawLabels(canvas: Canvas, percent: Int) {
        if (showPercent) {
            val text = PERCENTS[percent]
            drawLabel(canvas, text, percentPosition, percentPaint.measureText(text) / 2,
                percentX, percentY, percentPaint)
        }
        // SystemUI leaves the name out when it counts more downloads than one. Both are shown
        // here, so each can be set.
        if (showFileName) {
            // The name is drawn from its left end, so on the left it ends at the ring.
            val shift = if (fileNamePosition == LEFT) fileNamePaint.measureText(fileName) else 0f
            drawLabel(canvas, fileName, fileNamePosition, shift, fileNameX, fileNameY,
                fileNamePaint)
        }
    }

    /** [sideShift] keeps the text clear of the sides of the ring. */
    private fun drawLabel(
        canvas: Canvas, text: String, position: Int, sideShift: Float, offsetX: Float,
        offsetY: Float, paint: Paint,
    ) {
        val pad = 4 * density
        val x = when (position) {
            RIGHT -> ringBounds.right + sideShift + pad
            LEFT -> ringBounds.left - sideShift - pad
            TOP, BOTTOM -> ringBounds.centerX()
            TOP_RIGHT, BOTTOM_RIGHT -> ringBounds.right + pad
            else -> ringBounds.left - pad
        }
        val y = when (position) {
            RIGHT, LEFT -> ringBounds.centerY() + paint.textSize / 3
            TOP, TOP_RIGHT, TOP_LEFT -> ringBounds.top - pad
            else -> ringBounds.bottom + paint.textSize + pad
        }
        paint.color = ringColor
        paint.alpha = opacity * 255 / 100
        canvas.drawText(text, x + offsetX, y + offsetY, paint)
    }

    private fun eased(value: Float): Float = when (easing) {
        1 -> value * value
        2 -> 1f - (1f - value) * (1f - value)
        3 -> if (value < .5f) 2 * value * value else 1f - 2 * (1f - value) * (1f - value)
        else -> value
    }

    private companion object {
        const val COLOR_ACCENT = 0
        const val COLOR_RAINBOW = 1
        const val COLOR_CUSTOM = 2
        val RAINBOW = intArrayOf(
            0xFFFF0000.toInt(), 0xFFFF7F00.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(),
            0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFF8B00FF.toInt(), 0xFFFF0000.toInt(),
        )

        const val FINISH_POP = 0
        const val FINISH_SEGMENTED = 1
        const val FINISH_SNAP = 2

        // Label positions
        const val RIGHT = 0
        const val LEFT = 1
        const val TOP = 2
        const val BOTTOM = 3
        const val TOP_RIGHT = 4
        const val TOP_LEFT = 5
        const val BOTTOM_RIGHT = 6
        const val LAST_POSITION = 7

        /** The radius and the top of the ring on a display without a camera. */
        const val NO_HOLE_RADIUS_DP = 15f

        const val PROGRESS_MS = 4000L
        const val PAUSE_MS = 500L
        /** Shown when animations are off. */
        const val STILL_MS = PROGRESS_MS * 64 / 100

        // OverlayAnimationHelper
        const val ERROR_MS = 600L
        const val PULSE_MS = 400L
        const val PULSE_DEPTH = .3f
        const val MAX_STYLE_MS = 800
        const val POP_INTENSITY = 1.5f
        const val POP_GROWTH = .08f * POP_INTENSITY
        const val SEGMENTED_FLASH = .4f * POP_INTENSITY
        const val SEGMENTS = 12
        /** 24 of the 30 degrees that each segment has with its gap. */
        const val SEGMENT_LENGTH = 24f / 360f

        const val MAX_WINDOW_PART_LANDSCAPE = .19f
        const val LANDSCAPE_MIN_PART = .5f

        const val SAMPLE_FILE_NAME = "Synkaeon-17.0-arm64.zip"
        const val SAMPLE_COUNT = "3"
        val PERCENTS = Array(101) { "$it%" }

        fun strokePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        fun typeface(bold: Boolean): Typeface =
            if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

        fun brighten(color: Int, amount: Float) =
            ColorUtils.blendARGB(color, Color.WHITE, amount)

        inline fun withLightness(color: Int, change: (Float) -> Float): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            hsl[2] = change(hsl[2])
            return ColorUtils.HSLToColor(hsl)
        }

        fun truncate(text: String, max: Int, mode: Int): String {
            if (text.length <= max) return text
            val kept = max - 1
            if (kept <= 0) return "\u2026"
            return when (mode) {
                1 -> "\u2026" + text.takeLast(kept)
                2 -> text.take(kept) + "\u2026"
                else -> text.take((kept + 1) / 2) + "\u2026" + text.takeLast(kept / 2)
            }
        }
    }
}

/**
 * The display of [view] as it is when it is upright. The camera is then at the top, also in
 * landscape, where a device can hide it from windows.
 */
internal fun uprightDisplay(view: View): DisplayInfo? {
    val info = DisplayInfo()
    if (view.display?.getDisplayInfo(info) != true) return null
    val width = info.naturalWidth
    val height = info.naturalHeight
    info.logicalWidth = width
    info.logicalHeight = height
    info.rotation = Surface.ROTATION_0
    return info
}

/** What stands in for an app behind the status bar in [view]: light in the light theme. */
internal fun previewBackdrop(view: View): Shader {
    val night = view.resources.configuration.isNightModeActive
    val start =
        if (night) android.R.color.system_accent1_800 else android.R.color.system_accent1_100
    val end =
        if (night) android.R.color.system_accent3_600 else android.R.color.system_accent3_200
    return LinearGradient(0f, 0f, view.width.toFloat(), view.height.toFloat(),
        view.context.getColor(start), view.context.getColor(end), Shader.TileMode.CLAMP)
}
