/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.lockscreen

import android.animation.ValueAnimator
import android.app.WallpaperManager
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import android.util.AttributeSet
import android.util.Log
import android.util.Size
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator

import com.android.internal.policy.SystemBarUtils

import com.android.settings.R

import java.io.File
import java.util.Calendar
import java.util.concurrent.Callable

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import org.synkaeon.settings.utils.PreviewStage

/**
 * The lock screen in small: the wallpaper, the clock and the subject of the depth wallpaper over
 * them, with the look that WallpaperDepthUtils and FadeBottomDrawable of SystemUI give it. It is
 * the whole screen, as the fade and the inset count from the bottom edge. It follows the stored
 * settings while it is on the screen, and [preview] shows a value that is not stored yet.
 */
class WallpaperDepthPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    // The depth wallpaper shows in portrait only.
    private val screen = context.getSystemService(WindowManager::class.java)!!
        .maximumWindowMetrics.bounds.let {
            Point(min(it.width(), it.height()), max(it.width(), it.height()))
        }

    private val values = DEFAULTS.toMutableMap()
    private val bounds = RectF()
    private val wallpaperPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val backdropPaint = Paint()
    private val subjectPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(android.R.color.system_accent1_100)
        textAlign = Paint.Align.CENTER
        typeface = clockTypeface()
        fontVariationSettings = CLOCK_AXES
    }
    private var hours = ""
    private var minutes = ""
    private var hoursBaseline = 0f
    private var minutesBaseline = 0f

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var wallpaperJob: Job? = null
    private var subjectJob: Job? = null
    private var wallpaper: Bitmap? = null
    private var subject: Bitmap? = null
    private var wallpaperId: Int? = null
    private var subjectPath: String? = null

    private var visible = false
    private var animator: ValueAnimator? = null
    private var phase = 0f
    private var shiftX = 0f
    private var shiftY = 0f

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = applySettings()
    }

    /** Follows the stored settings. */
    fun applySettings() {
        DEFAULTS.forEach { (key, default) ->
            values[key] = Settings.System.getIntForUser(
                context.contentResolver, key, default, UserHandle.USER_CURRENT)
        }
        val now = Calendar.getInstance()
        hours = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH" else "hh", now)
            .toString()
        minutes = DateFormat.format("mm", now).toString()
        loadImages()
        updateLook()
    }

    /** Shows the setting [key] at [value] until the settings change. */
    fun preview(key: String, value: Int) {
        if (key !in values) return
        values[key] = value
        updateLook()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (DEFAULTS.keys + KEY_SUBJECT).forEach {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(it), false, observer, UserHandle.USER_ALL)
        }
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        scope.coroutineContext.cancelChildren()
        wallpaper = null
        subject = null
        wallpaperId = null
        subjectPath = null
        updateLook()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        if (isVisible) applySettings() else updateAnimation()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        requestLayout()
    }

    /**
     * It has the shape of the screen, and is as high as the other previews may be. It leaves most
     * of a low window, such as one in landscape, to the settings below it.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val landscape = !PreviewStage.hasRoomAboveThumbs(context)
        val window = resources.configuration.screenHeightDp * density
        val minHeight = resources.getDimension(R.dimen.preview_stage_height_compact) *
            if (landscape) LANDSCAPE_MIN_PART else 1f
        val height = min(resources.getDimension(R.dimen.preview_stage_height_tall),
            window * if (landscape) MAX_WINDOW_PART_LANDSCAPE else MAX_WINDOW_PART)
            .coerceAtLeast(minHeight)
        setMeasuredDimension(
            resolveSize((height * screen.x / screen.y).roundToInt(), widthMeasureSpec),
            resolveSize(height.roundToInt(), heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        backdropPaint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            context.getColor(android.R.color.system_accent1_700),
            context.getColor(android.R.color.system_accent3_500), Shader.TileMode.CLAMP)
        layoutClock()
        wallpaperId = null
        subjectPath = null
        loadImages()
        updateLook()
    }

    override fun onDraw(canvas: Canvas) {
        val wallpaper = wallpaper
        if (wallpaper == null) canvas.drawRect(bounds, backdropPaint)
        else canvas.drawBitmap(wallpaper, null, bounds, wallpaperPaint)

        val showSubject = hasSubject()
        val x = shiftX * sin(phase)
        val y = shiftY * sin(2 * phase)
        if (showSubject && wallpaper != null && animator != null) {
            // The layer that moves lies over the real wallpaper, which stays.
            canvas.save()
            canvas.translate(x * BACKGROUND_MULTIPLIER, y * BACKGROUND_MULTIPLIER)
            canvas.drawBitmap(wallpaper, null, bounds, wallpaperPaint)
            canvas.restore()
        }

        canvas.drawText(hours, bounds.centerX(), hoursBaseline, clockPaint)
        canvas.drawText(minutes, bounds.centerX(), minutesBaseline, clockPaint)

        if (showSubject) {
            canvas.save()
            canvas.translate(x * FOREGROUND_MULTIPLIER, y * FOREGROUND_MULTIPLIER)
            canvas.drawRect(bounds, subjectPaint)
            canvas.restore()
        }
    }

    private fun hasSubject() = values.getValue(KEY_ENABLED) != 0 && subject != null

    /** [value] dp of the screen in pixels of the preview. */
    private fun dp(value: Float) = value * density * height / screen.y

    /** The large clock, hours over minutes, between the smartspace and the lock icon. */
    private fun layoutClock() {
        val screenHeightDp = screen.y / density
        clockPaint.textSize = dp(when {
            screenHeightDp >= 800 -> 200f
            screenHeightDp >= 700 -> 170f
            else -> 150f
        })
        val digit = Rect().also { clockPaint.getTextBounds("0", 0, 1, it) }.height()
        val top = SystemBarUtils.getStatusBarHeight(context) / density / 2 + SMARTSPACE_DP
        val center = dp((top + screenHeightDp - LOCK_ICON_DP) / 2)
        hoursBaseline = center - dp(DIGIT_GAP_DP) / 2
        minutesBaseline = center + dp(DIGIT_GAP_DP) / 2 + digit
    }

    private fun clockTypeface(): Typeface {
        val id = resources.getIdentifier("config_clockFontFamily", "string", "android")
        return Typeface.create(
            if (id != 0) resources.getString(id) else "google-sans-flex-clock", Typeface.NORMAL)
    }

    private fun updateLook() {
        val sensitivity = values.getValue(KEY_SENSITIVITY).coerceIn(0, 100) / 100f
        val reach = 1f - .5f * (.7f * sensitivity * sensitivity + .3f * sensitivity)
        shiftX = dp(MAX_X_DP) * reach
        shiftY = dp(MAX_Y_DP) * reach
        subjectPaint.shader = subject?.let { subjectShader(it) }
        subjectPaint.alpha =
            (values.getValue(KEY_OPACITY) * 2.55f).roundToInt().coerceIn(0, 255)
        updateAnimation()
        invalidate()
    }

    /** The subject, faded out above the line that the inset cuts it at. */
    private fun subjectShader(bitmap: Bitmap): Shader {
        val image = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        image.setLocalMatrix(Matrix().apply {
            setScale(bounds.width() / bitmap.width, bounds.height() / bitmap.height)
        })
        val cut = height - dp(values.getValue(KEY_INSET).coerceAtLeast(0).toFloat())
        val fadeStart = cut - dp(values.getValue(KEY_FADE).coerceAtLeast(0).toFloat())
        val curve = .2f + values.getValue(KEY_CURVE).coerceIn(0, 100) / 100f * .8f
        val colors = IntArray(GRADIENT_STOPS + 1) {
            val visibility = 1f - (it / GRADIENT_STOPS.toFloat()).pow(curve)
            Color.argb((visibility * 255).roundToInt(), 255, 255, 255)
        }
        val mask = LinearGradient(0f, fadeStart, 0f, cut, colors, null, Shader.TileMode.CLAMP)
        return ComposeShader(image, mask, PorterDuff.Mode.DST_IN)
    }

    /** Stands in for tilting the device. */
    private fun updateAnimation() {
        val run = visible && hasSubject() && values.getValue(KEY_SPATIAL) != 0 &&
            ValueAnimator.areAnimatorsEnabled()
        if (run == (animator != null)) return
        animator?.cancel()
        animator = null
        phase = 0f
        if (!run) return
        animator = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
            duration = SHIFT_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Decodes what has changed since the last time, at the size of the preview. */
    private fun loadImages() {
        if (!isAttachedToWindow || width == 0 || height == 0) return
        val w = width
        val h = height

        val id = currentWallpaperId()
        if (id != wallpaperId) {
            wallpaperId = id
            wallpaperJob?.cancel()
            wallpaperJob = scope.launch {
                wallpaper = withContext(Dispatchers.IO) { loadWallpaper(w, h) }
                invalidate()
            }
        }

        val path = Settings.System.getStringForUser(
            context.contentResolver, KEY_SUBJECT, UserHandle.USER_CURRENT).orEmpty()
        if (path != subjectPath) {
            subjectPath = path
            subjectJob?.cancel()
            subjectJob = scope.launch {
                subject = if (path.isEmpty()) null
                    else withContext(Dispatchers.IO) { loadSubject(path, w, h) }
                updateLook()
            }
        }
    }

    private fun currentWallpaperId(): Int = try {
        val manager = WallpaperManager.getInstance(context)
        manager.getWallpaperId(WallpaperManager.FLAG_LOCK).takeIf { it > 0 }
            ?: manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    } catch (e: Exception) {
        -1
    }

    /** Null for a live wallpaper, which has no picture. */
    private fun loadWallpaper(w: Int, h: Int): Bitmap? = try {
        val manager = WallpaperManager.getInstance(context)
        val which = if (manager.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0)
            WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM
        if (manager.getWallpaperInfo(which) != null) {
            null
        } else {
            manager.getWallpaperFile(which)?.use { file ->
                val source = ImageDecoder.createSource(Callable {
                    AssetFileDescriptor(file, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
                })
                decode(source, w, h) { visiblePart(manager, which, it) }
            } ?: (manager.getBuiltInDrawable(w, h, true, .5f, .5f) as? BitmapDrawable)?.bitmap
        }
    } catch (e: Exception) {
        Log.w(TAG, "No wallpaper to show", e)
        null
    }

    private fun loadSubject(path: String, w: Int, h: Int): Bitmap? = try {
        decode(ImageDecoder.createSource(File(path)), w, h) { Rect(0, 0, it.width, it.height) }
    } catch (e: Exception) {
        Log.w(TAG, "No subject to show", e)
        null
    }

    /** The part of a wallpaper of [size] on the screen. More of it can be there to scroll. */
    private fun visiblePart(manager: WallpaperManager, which: Int, size: Size): Rect {
        val full = Rect(0, 0, size.width, size.height)
        val part = manager.getBitmapCrops(listOf(screen), which, false).firstOrNull()
        if (part == null || !part.intersect(full)) return full
        val visibleWidth = (part.height() * screen.x / screen.y.toFloat()).roundToInt()
        if (part.width() > visibleWidth) {
            if (resources.configuration.layoutDirection == LAYOUT_DIRECTION_RTL) {
                part.left = part.right - visibleWidth
            } else {
                part.right = part.left + visibleWidth
            }
        }
        return part
    }

    /** Fills [w] x [h] with the middle of the part of the image that [partOf] picks. */
    private fun decode(
        source: ImageDecoder.Source, w: Int, h: Int, partOf: (Size) -> Rect,
    ): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val part = partOf(info.size)
        val scale = max(w / part.width().toFloat(), h / part.height().toFloat())
        val scaledWidth = ceil(info.size.width * scale).toInt().coerceAtLeast(w)
        val scaledHeight = ceil(info.size.height * scale).toInt().coerceAtLeast(h)
        val left = (part.exactCenterX() * scale - w / 2f).roundToInt()
            .coerceIn(0, scaledWidth - w)
        val top = (part.exactCenterY() * scale - h / 2f).roundToInt()
            .coerceIn(0, scaledHeight - h)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(scaledWidth, scaledHeight)
        decoder.crop = Rect(left, top, left + w, top + h)
    }

    companion object {
        private const val TAG = "WallpaperDepthPreview"

        private const val KEY_SUBJECT = "depth_wallpaper_subject_image_uri"
        private const val KEY_ENABLED = "depth_wallpaper_enabled"
        private const val KEY_OPACITY = "depth_wallpaper_opacity"
        private const val KEY_FADE = "depth_wallpaper_bottom_fade"
        private const val KEY_CURVE = "depth_wallpaper_fade_curve"
        private const val KEY_INSET = "depth_wallpaper_bottom_inset"
        private const val KEY_SPATIAL = "depth_wallpaper_spatial_effect"
        private const val KEY_SENSITIVITY = "depth_wallpaper_spatial_sensitivity"
        private val DEFAULTS = mapOf(
            KEY_ENABLED to 0,
            KEY_OPACITY to 100,
            KEY_FADE to 100,
            KEY_CURVE to 50,
            KEY_INSET to 180,
            KEY_SPATIAL to 0,
            KEY_SENSITIVITY to 100,
        )

        private const val MAX_WINDOW_PART = .38f
        private const val MAX_WINDOW_PART_LANDSCAPE = .19f
        private const val LANDSCAPE_MIN_PART = .5f

        // FadeBottomDrawable
        private const val GRADIENT_STOPS = 16

        // SpatialEffectController
        private const val MAX_X_DP = 24f
        private const val MAX_Y_DP = 18f
        private const val BACKGROUND_MULTIPLIER = .5f
        private const val FOREGROUND_MULTIPLIER = .6f
        private const val SHIFT_DURATION_MS = 8000L

        // The default clock
        private const val CLOCK_AXES = "'wght' 500, 'wdth' 100, 'ROND' 100"
        private const val SMARTSPACE_DP = 104f
        /** The lock icon and the margin below it. */
        private const val LOCK_ICON_DP = 72f + 74f
        private const val DIGIT_GAP_DP = 8f
    }
}
