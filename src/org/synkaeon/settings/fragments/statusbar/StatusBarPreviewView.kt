/*
 * SPDX-FileCopyrightText: Synkaeon
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.database.ContentObserver
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.icu.lang.UCharacter
import android.icu.text.DateTimePatternGenerator
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.text.style.AbsoluteSizeSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.LinearInterpolator

import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils

import com.android.internal.policy.SystemBarUtils

import com.android.settings.R

import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

import lineageos.providers.LineageSettings

import org.synkaeon.settings.utils.DeviceUtils

/**
 * The status bar, enlarged, with the look that Clock, StatusBarClockChip, NetworkTraffic,
 * UnifiedBattery and BatteryBar of SystemUI give it. It follows the stored settings while it is on
 * the screen, and [preview] shows a value that is not stored yet. The battery and the traffic are
 * samples, which [show] picks.
 */
class StatusBarPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** A state of the battery and the network. The speeds are in bytes per second. */
    enum class Scene(
        @StringRes val label: Int,
        val level: Int = 87,
        val isCharging: Boolean = false,
        val upload: Long = 85_000,
        val download: Long = 1_200_000,
    ) {
        BATTERY_NORMAL(R.string.status_bar_preview_normal),
        BATTERY_LOW(R.string.status_bar_preview_low, level = 12),
        BATTERY_CHARGING(R.string.charging_plug_preview_label, level = 64, isCharging = true),
        TRAFFIC_NONE(R.string.status_bar_preview_no_traffic, upload = 0, download = 0),
        TRAFFIC_UPLOAD(R.string.status_bar_preview_upload, upload = 640_000, download = 48_000),
        TRAFFIC_DOWNLOAD(R.string.status_bar_preview_download),
    }

    private val density = resources.displayMetrics.density
    private val sysUiRes: Resources =
        context.packageManager.getResourcesForApplication(SYSTEMUI_PACKAGE)
    private val chipNames = resources.getStringArray(R.array.statusbar_clock_chip_drawables)

    private val values = (SYSTEM_KEYS + LINEAGE_KEYS + SECURE_KEYS).toMutableMap()
    private var dateFormat: String? = null
    private var clockHidden = false
    private var batteryThemed = false
    private var scene = Scene.BATTERY_NORMAL

    /** Pixels of the preview for one of the status bar. */
    private var scale = SCALE
    private val barHeight = SystemBarUtils.getStatusBarHeight(context) * SCALE
    private val edge = EDGE_DP * density
    private val iconSpacing = sp(6f)
    private val batterySpacing = 6 * density
    private val percentSpacing = 4 * density
    private val rect = RectF()
    private val backdropPaint = Paint()

    // Clock
    private val clockPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(14f) }
    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var chip: Drawable? = null
    private var chipStyle = 0
    private var chipColors: Pair<Int, Int>? = null
    private var masksText = false
    private var clockFormat = SimpleDateFormat()
    private var clockLayout: StaticLayout? = null
    private var clockWidth = 0f
    private var clockHeight = 0f
    private var clockPosition = POSITION_LEFT

    // Network traffic
    private val trafficPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        density = resources.displayMetrics.density
        textSize = sp(14f)
        color = Color.WHITE
        isElegantTextHeight = false
        val body = resources.getString(com.android.internal.R.string.config_bodyFontFamily)
        typeface = Typeface.create(Typeface.create(body, Typeface.NORMAL), 700, false)
    }
    private var trafficLayout: StaticLayout? = null
    private var trafficArrow: Drawable? = null
    private var trafficWidth = 0f

    // Signal icons, which have no setting here
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val signalWidth = sp(16f)
    private val signalHeight = sp(12f)
    private val barGap = sp(2f).roundToInt()
    private val signalBars = floatArrayOf(sp(5f), sp(7.5f), sp(10f), sp(12f))
    private val wifi = sysUiDrawable("ic_wifi_3")
    private val wifiWidth =
        wifi?.let { signalHeight * it.intrinsicWidth / it.intrinsicHeight } ?: 0f

    // Battery
    private val battery = StatusBarBatteryIcon(context)
    private var showsBatteryIcon = true
    private var batteryText = ""
    private var batteryTextWidth = 0f
    private val batteryTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(14f)
        color = Color.WHITE
        typeface = Typeface.create("variable-body-medium-emphasized", Typeface.NORMAL)
    }

    // Battery bar
    private val batteryBarPaint = Paint()
    private var batteryBarThickness = 0f
    private var chargeAnimator: ValueAnimator? = null
    private var chargePhase = 0f
    private val chargeInterpolator = AccelerateInterpolator()

    private var isOnScreen = false
    private val isRtl get() = layoutDirection == LAYOUT_DIRECTION_RTL

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = applySettings()
    }

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            updateScale()
            invalidate()
            scheduleTick()
        }
    }

    /** Shows [scene] in place of the battery and the network of the device. */
    fun show(scene: Scene) {
        this.scene = scene
        updateLook()
    }

    /** Follows the stored settings. */
    fun applySettings() {
        val resolver = context.contentResolver
        SYSTEM_KEYS.forEach { (key, default) ->
            values[key] =
                Settings.System.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)
        }
        SECURE_KEYS.forEach { (key, default) ->
            values[key] =
                Settings.Secure.getIntForUser(resolver, key, default, UserHandle.USER_CURRENT)
        }
        LINEAGE_KEYS.forEach { (key, default) ->
            values[key] = LineageSettings.System.getIntForUser(
                resolver, key, default, UserHandle.USER_CURRENT)
        }
        dateFormat =
            Settings.System.getStringForUser(resolver, KEY_DATE_FORMAT, UserHandle.USER_CURRENT)
        clockHidden =
            Settings.Secure.getStringForUser(resolver, KEY_HIDDEN_ICONS, UserHandle.USER_CURRENT)
                ?.split(",")?.contains(CLOCK_SLOT) == true
        batteryThemed = StatusBarBattery.isIconThemeApplied(context)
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
        val uris = (SYSTEM_KEYS.keys + KEY_DATE_FORMAT + Settings.System.TIME_12_24)
            .map { Settings.System.getUriFor(it) } +
            (SECURE_KEYS.keys + KEY_HIDDEN_ICONS).map { Settings.Secure.getUriFor(it) } +
            LINEAGE_KEYS.keys.map { LineageSettings.System.getUriFor(it) }
        uris.forEach {
            context.contentResolver.registerContentObserver(
                it, false, observer, UserHandle.USER_ALL)
        }
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        isOnScreen = false
        updateAnimation()
        scheduleTick()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        isOnScreen = isVisible
        if (isVisible) {
            applySettings()
        } else {
            updateAnimation()
            scheduleTick()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        requestLayout()
        updateLook()
    }

    override fun onRtlPropertiesChanged(layoutDirection: Int) {
        super.onRtlPropertiesChanged(layoutDirection)
        updateLook()
    }

    /** The bar and the room the layout keeps below it, which is low enough for landscape too. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(barHeight.roundToInt() + paddingTop + paddingBottom, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        backdropPaint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            context.getColor(android.R.color.system_accent1_700),
            context.getColor(android.R.color.system_accent3_500), Shader.TileMode.CLAMP)
        updateLook()
    }

    private fun updateLook() {
        // The fields may not be there yet for a call from the constructor of View.
        if (width == 0) return
        updateChip()
        updateClockFormat()
        updateClock()
        updateTraffic()
        updateBattery()
        updateBatteryBar()
        updateScale()
        updateAnimation()
        scheduleTick()
        invalidate()
    }

    // Clock

    /** StatusBarClockChip */
    private fun updateChip() {
        chipStyle = value(KEY_CHIP)
        chip = null
        chipColors = null
        masksText = false
        clockPaint.color = Color.WHITE
        if (chipStyle == CHIP_GRADIENT) {
            var start = context.getColor(com.android.internal.R.color.materialColorPrimary)
            var end = context.getColor(com.android.internal.R.color.materialColorSecondary)
            if (value(KEY_CHIP_COLOR_MODE) == CHIP_COLORS_CUSTOM) {
                if (value(KEY_CHIP_START) != 0) start = value(KEY_CHIP_START)
                if (value(KEY_CHIP_END) != 0) end = value(KEY_CHIP_END)
            }
            chipColors = start to end
            masksText = value(KEY_CHIP_MASK) == CHIP_TEXT_MASK
            if (!masksText) {
                val middle =
                    ColorUtils.setAlphaComponent(ColorUtils.blendARGB(start, end, 0.5f), 255)
                if (ColorUtils.calculateContrast(Color.BLACK, middle) >
                        ColorUtils.calculateContrast(Color.WHITE, middle)) {
                    clockPaint.color = Color.BLACK
                }
            }
        } else if (chipStyle in 1 until chipNames.size) {
            chip = sysUiDrawable(chipNames[chipStyle])
            if (chipStyle == CHIP_LIGHT) clockPaint.color = CHIP_TEXT_DARK
        } else {
            chipStyle = 0
        }
    }

    private fun updateClockFormat() {
        clockPosition = value(KEY_CLOCK_POSITION)
        if (clockPosition == POSITION_CENTER && (DeviceUtils.hasCenteredCutout(context) ||
                DynamicIslandChoice.get(context) == DynamicIslandChoice.ISLAND)) {
            clockPosition = POSITION_LEFT
        }
        // The compose clock has these options too, but the font of its own without the others.
        val isCustom = chipStyle != 0 || value(KEY_DATE_DISPLAY) != 0 || value(KEY_BOLD) != 0 ||
            value(KEY_PERIOD) != 0
        clockPaint.typeface = if (isCustom) {
            Typeface.create("variable-label-large-emphasized",
                if (value(KEY_BOLD) != 0) Typeface.BOLD else Typeface.NORMAL)
        } else {
            Typeface.create("variable-body-medium-emphasized", Typeface.NORMAL)
        }

        val skeleton = (if (DateFormat.is24HourFormat(context)) "Hm" else "hm") +
            if (value(KEY_SECONDS) != 0) "s" else ""
        val pattern = DateTimePatternGenerator
            .getInstance(resources.configuration.locales[0]).getBestPattern(skeleton)
        clockFormat = SimpleDateFormat(
            if (value(KEY_AM_PM) == AM_PM_NORMAL) pattern else markAmPm(pattern))
    }

    /** Puts marks around the AM/PM of [pattern] and the space before it, to find them later. */
    private fun markAmPm(pattern: String): String {
        var quoted = false
        val end = pattern.indexOfFirst {
            if (it == '\'') quoted = !quoted
            !quoted && it == 'a'
        }
        if (end < 0) return pattern
        var start = end
        while (start > 0 && UCharacter.isUWhiteSpace(pattern[start - 1].code)) start--
        return pattern.substring(0, start) + MARK_START + pattern.substring(start, end + 1) +
            MARK_END + pattern.substring(end + 1)
    }

    /** Clock.getSmallTime() */
    private fun clockText(now: Date): CharSequence {
        var time = clockFormat.format(now)
        if (value(KEY_PERIOD) != 0) time = time.replace(':', '.').replace('\uFF1A', '.')

        val text = SpannableStringBuilder(time)
        val dateDisplay = value(KEY_DATE_DISPLAY)
        if (dateDisplay != DATE_HIDDEN) {
            var date = DateFormat.format(dateFormat?.ifEmpty { null } ?: "EEE", now).toString()
            when (value(KEY_DATE_STYLE)) {
                DATE_LOWERCASE -> date = date.lowercase(Locale.getDefault())
                DATE_UPPERCASE -> date = date.uppercase(Locale.getDefault())
            }
            val isBefore = value(KEY_DATE_POSITION) == DATE_BEFORE
            if (isBefore) text.insert(0, "$date ") else text.append(" $date")
            if (dateDisplay == DATE_SMALL) {
                val start = if (isBefore) 0 else time.length + 1
                text.setSpan(RelativeSizeSpan(SMALL), start, start + date.length,
                    Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            }
        }

        val start = text.indexOf(MARK_START)
        var end = text.indexOf(MARK_END)
        if (start < 0 || end < start) return text
        if (value(KEY_AM_PM) == AM_PM_SMALL) {
            text.setSpan(RelativeSizeSpan(SMALL), start, end, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            text.delete(end, end + 1)
            text.delete(start, start + 1)
        } else {
            end++
            // Where AM/PM comes first, the whitespace after it goes with it.
            if (start == 0 || UCharacter.isUWhiteSpace(text[start - 1].code)) {
                while (end < text.length && UCharacter.isUWhiteSpace(text[end].code)) end++
            }
            text.delete(start, end)
        }
        return text
    }

    private fun updateClock() {
        if (clockHidden) {
            clockLayout = null
            clockWidth = 0f
            return
        }
        clockFormat.timeZone = TimeZone.getDefault()
        val text = clockText(Date())
        val textWidth = ceil(Layout.getDesiredWidth(text, clockPaint))
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, clockPaint, textWidth.toInt())
            .setIncludePad(false)
            .setMaxLines(1)
            .setTextDirection(if (isRtl) TextDirectionHeuristics.FIRSTSTRONG_RTL
                else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .build()
        clockLayout = layout
        clockWidth = textWidth + if (chipStyle != 0) 2 * CHIP_PADDING_DP * density else 0f
        clockHeight = max(sp(CONTAINER_HEIGHT_SP), layout.height.toFloat())

        chip?.setBounds(0, 0, clockWidth.roundToInt(), clockHeight.roundToInt())
        chipColors?.let { (start, end) ->
            // ClockChipGradientDrawable
            val angle = Math.toRadians(value(KEY_CHIP_ANGLE).toDouble())
            val dx = cos(angle).toFloat()
            val dy = -sin(angle).toFloat()
            val half = (abs(clockWidth * dx) + abs(clockHeight * dy)) / 2
            val x = clockWidth / 2
            val y = clockHeight / 2
            chipPaint.shader = LinearGradient(x - dx * half, y - dy * half, x + dx * half,
                y + dy * half, start, end, Shader.TileMode.CLAMP)
        }
    }

    /** Ticks as long as the clock is on the screen. */
    private fun scheduleTick() {
        removeCallbacks(tick)
        if (!isOnScreen || clockHidden) return
        val period = if (value(KEY_SECONDS) != 0) 1000L else 60_000L
        postDelayed(tick, period - System.currentTimeMillis() % period)
    }

    // Network traffic

    /** NetworkTraffic.Monitor.updateDisplay() */
    private fun updateTraffic() {
        trafficLayout = null
        trafficArrow = null
        trafficWidth = 0f
        if (value(KEY_TRAFFIC) == 0) return

        val mode = value(KEY_TRAFFIC_MODE)
        val upload = scene.upload
        val download = scene.download
        val threshold = max(0, value(KEY_TRAFFIC_THRESHOLD)) * KILO
        val isAbove = (mode != TRAFFIC_DOWNLOAD && upload > threshold) ||
            (mode != TRAFFIC_UPLOAD && download > threshold)
        if (value(KEY_TRAFFIC_AUTO_HIDE) != 0 && !isAbove) return

        val showsUpload = mode == TRAFFIC_UPLOAD || (mode == TRAFFIC_BOTH && upload > download)
        val hidesArrow = value(KEY_TRAFFIC_HIDE_ARROW) != 0
        if (!hidesArrow) {
            trafficArrow = sysUiDrawable(when {
                upload <= 0 && download <= 0 -> "stat_sys_network_traffic"
                showsUpload -> "stat_sys_network_traffic_up"
                else -> "stat_sys_network_traffic_down"
            })?.apply { setBounds(0, 0, intrinsicWidth, intrinsicHeight) }
        }
        trafficWidth = (if (hidesArrow) 18 else 30) * density
        val textWidth = trafficWidth.toInt() - (trafficArrow?.intrinsicWidth ?: 0)
        val text = trafficText(if (showsUpload) upload else download)
        trafficLayout = StaticLayout.Builder
            .obtain(text, 0, text.length, trafficPaint, max(0, textWidth))
            .setIncludePad(false)
            .setMaxLines(2)
            .setLineSpacing(0f, 0.95f)
            .setUseLineSpacingFromFallbacks(true)
            .setTextDirection(TextDirectionHeuristics.LTR)
            .setAlignment(if (isRtl) Layout.Alignment.ALIGN_NORMAL
                else Layout.Alignment.ALIGN_OPPOSITE)
            .build()
    }

    /** NetworkTraffic.Monitor.buildText() */
    private fun trafficText(bytes: Long): CharSequence {
        val isBits = value(KEY_TRAFFIC_UNITS) == 0
        val speed = if (isBits) bytes * 8 else bytes
        // The samples stay below a gigabit.
        val isMega = speed >= MEGA
        val number = speed / (if (isMega) MEGA else KILO).toDouble()
        val pattern = if (number >= 100) "##0" else if (number >= 10) "#0.#" else "0.##"
        val unit = sysUiString((if (isMega) "mega" else "kilo") +
            (if (isBits) "bits" else "bytes") + "persecond_short")
        val speedText = SpannableString(DecimalFormat(pattern).format(number))
        speedText.setSpan(AbsoluteSizeSpan(7, true), 0, speedText.length,
            Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        val unitText = SpannableString(unit)
        unitText.setSpan(AbsoluteSizeSpan(6, true), 0, unit.length,
            Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return TextUtils.concat(speedText, "\n", unitText)
    }

    // Battery

    private fun updateBattery() {
        val style = value(KEY_BATTERY_STYLE)
        val percent = value(KEY_BATTERY_PERCENT)
        battery.style = style
        battery.level = scene.level
        battery.isCharging = scene.isCharging
        battery.showsLevel = percent == PERCENT_INSIDE
        // The icon of a battery theme is drawn by code of SystemUI, so the level stands in for it.
        showsBatteryIcon = !batteryThemed && style != StatusBarBatteryIcon.STYLE_TEXT
        batteryText = if (showsBatteryIcon && percent != PERCENT_NEXT_TO) "" else {
            NumberFormat.getPercentInstance().format(scene.level / 100f) +
                if (!showsBatteryIcon && !batteryThemed && scene.isCharging) BOLT else ""
        }
        batteryTextWidth = batteryTextPaint.measureText(batteryText)
    }

    private fun batteryWidth(): Float =
        (if (showsBatteryIcon) battery.width else 0f) + batteryTextWidth +
            if (showsBatteryIcon && batteryText.isNotEmpty()) percentSpacing else 0f

    // Battery bar

    private fun updateBatteryBar() {
        batteryBarThickness = if (value(KEY_BAR) == 0) 0f
            else (value(KEY_BAR_THICKNESS) * density + 0.5f).toInt().toFloat()
        // BatteryBar.getColorForPercent()
        batteryBarPaint.color = when {
            scene.isCharging && value(KEY_BAR_USE_CHARGING_COLOR) != 0 ->
                value(KEY_BAR_CHARGING_COLOR)
            value(KEY_BAR_BLEND) != 0 -> blendedColor(value(KEY_BAR_COLOR),
                value(KEY_BAR_LOW_COLOR), value(KEY_BAR_BLEND_REVERSE) != 0, scene.level)
            else -> value(if (scene.level > BAR_LOW_LEVEL) KEY_BAR_COLOR else KEY_BAR_LOW_COLOR)
        }
    }

    /** BatteryBar.getBlendColorForPercent() */
    private fun blendedColor(fullColor: Int, emptyColor: Int, reversed: Boolean, level: Int): Int {
        val full = FloatArray(3)
        val empty = FloatArray(3)
        Color.colorToHSV(fullColor, full)
        Color.colorToHSV(emptyColor, empty)
        val part = level / 100f
        if (reversed) {
            if (empty[0] < full[0]) empty[0] += 360f
        } else if (empty[0] > full[0]) {
            full[0] += 360f
        }
        val blended = FloatArray(3) { empty[it] + (full[it] - empty[it]) * part }
        if (blended[0] > 360f) blended[0] -= 360f else if (blended[0] < 0f) blended[0] += 360f
        val emptyAlpha = Color.alpha(emptyColor)
        val alpha = (emptyAlpha + (Color.alpha(fullColor) - emptyAlpha) * part).toInt()
        return Color.HSVToColor(alpha, blended)
    }

    private fun updateAnimation() {
        val run = isOnScreen && value(KEY_BAR) != 0 && value(KEY_BAR_ANIMATE) != 0 &&
            scene.isCharging && ValueAnimator.areAnimatorsEnabled()
        if (run == (chargeAnimator != null)) return
        chargeAnimator?.cancel()
        chargeAnimator = null
        if (!run) return
        chargeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CHARGE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                // At most 60 frames a second, as in SystemUI
                val time = it.currentPlayTime % CHARGE_DURATION_MS
                val phase = chargeInterpolator.getInterpolation(
                    (time - time % CHARGE_FRAME_MS) / CHARGE_DURATION_MS.toFloat())
                if (phase != chargePhase) {
                    chargePhase = phase
                    invalidate()
                }
            }
            start()
        }
    }

    // Layout and drawing. Everything but the backdrop is in pixels of the real status bar.

    private fun endWidth(): Float =
        (if (trafficLayout != null) trafficWidth + iconSpacing else 0f) +
            signalWidth + iconSpacing +
            (if (wifi != null) wifiWidth + batterySpacing else 0f) +
            batteryWidth() +
            if (clockPosition == POSITION_RIGHT) clockWidth + 2 * CLOCK_PADDING_DP * density else 0f

    /** Shows less than the full size where the bar has more on it than fits the screen. */
    private fun updateScale() {
        val gap = MIN_GAP_DP * density
        val needed = when (clockPosition) {
            POSITION_RIGHT -> 2 * edge + endWidth()
            POSITION_CENTER -> 2 * (edge + endWidth() + gap) + clockWidth
            else -> 2 * edge + clockWidth + gap + endWidth()
        }
        scale = min(SCALE, width / needed).coerceAtLeast(1f)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPaint(backdropPaint)
        canvas.save()
        canvas.translate(0f, paddingTop.toFloat())
        canvas.scale(scale, scale)
        val barWidth = width / scale
        val centerY = barHeight / 2 / scale

        // The distance from the start side
        var x = barWidth - edge - endWidth()
        if (trafficLayout != null) {
            drawTraffic(canvas, toLeft(x, trafficWidth, barWidth), centerY)
            x += trafficWidth + iconSpacing
        }
        drawSignal(canvas, toLeft(x, signalWidth, barWidth), centerY)
        x += signalWidth + iconSpacing
        if (wifi != null) {
            canvas.save()
            canvas.translate(toLeft(x, wifiWidth, barWidth), centerY - signalHeight / 2)
            canvas.scale(wifiWidth / wifi.intrinsicWidth, signalHeight / wifi.intrinsicHeight)
            wifi.setBounds(0, 0, wifi.intrinsicWidth, wifi.intrinsicHeight)
            wifi.draw(canvas)
            canvas.restore()
            x += wifiWidth + batterySpacing
        }
        if (showsBatteryIcon) {
            battery.draw(canvas, toLeft(x, battery.width, barWidth), centerY, isRtl)
            x += battery.width + percentSpacing
        }
        if (batteryText.isNotEmpty()) {
            canvas.drawText(batteryText, toLeft(x, batteryTextWidth, barWidth),
                centerY - (batteryTextPaint.ascent() + batteryTextPaint.descent()) / 2,
                batteryTextPaint)
        }

        val clockX = when (clockPosition) {
            POSITION_RIGHT -> barWidth - edge - CLOCK_PADDING_DP * density - clockWidth
            POSITION_CENTER -> (barWidth - clockWidth) / 2
            else -> edge
        }
        drawClock(canvas, toLeft(clockX, clockWidth, barWidth), centerY)
        drawBatteryBar(canvas, barWidth)
        canvas.restore()
    }

    /** The left end of something [size] wide that starts [start] from the start side. */
    private fun toLeft(start: Float, size: Float, barWidth: Float) =
        if (isRtl) barWidth - start - size else start

    private fun drawClock(canvas: Canvas, left: Float, centerY: Float) {
        val layout = clockLayout ?: return
        canvas.save()
        canvas.translate(left, centerY - clockHeight / 2)
        rect.set(0f, 0f, clockWidth, clockHeight)
        if (masksText) canvas.saveLayer(rect, null)
        if (chipColors != null) {
            canvas.drawRoundRect(rect, clockHeight / 2, clockHeight / 2, chipPaint)
        }
        chip?.draw(canvas)
        canvas.translate((clockWidth - layout.width) / 2, (clockHeight - layout.height) / 2)
        // The text is punched out of the chip.
        if (masksText) clockPaint.blendMode = BlendMode.DST_OUT
        layout.draw(canvas)
        clockPaint.blendMode = null
        if (masksText) canvas.restore()
        canvas.restore()
    }

    private fun drawTraffic(canvas: Canvas, left: Float, centerY: Float) {
        val layout = trafficLayout ?: return
        val arrow = trafficArrow
        canvas.save()
        canvas.translate(
            if (isRtl && arrow != null) left + arrow.intrinsicWidth else left,
            centerY - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
        if (arrow == null) return
        canvas.save()
        canvas.translate(if (isRtl) left else left + trafficWidth - arrow.intrinsicWidth,
            centerY - arrow.intrinsicHeight / 2f)
        arrow.draw(canvas)
        canvas.restore()
    }

    /** MobileSignalIcon, with four bars and full signal */
    private fun drawSignal(canvas: Canvas, left: Float, centerY: Float) {
        val barWidth = (signalWidth - barGap * (signalBars.size - 1)) / signalBars.size
        val bottom = centerY + signalHeight / 2
        for (i in signalBars.indices) {
            val index = if (isRtl) signalBars.lastIndex - i else i
            val x = left + i * (barWidth + barGap)
            canvas.drawRoundRect(x, bottom - signalBars[index], x + barWidth, bottom,
                barWidth / 2, barWidth / 2, iconPaint)
        }
    }

    /** BatteryBarController.addBars() */
    private fun drawBatteryBar(canvas: Canvas, barWidth: Float) {
        if (batteryBarThickness == 0f) return
        when (value(KEY_BAR_STYLE)) {
            BAR_SYMMETRIC -> {
                drawBatteryBar(canvas, 0f, barWidth / 2, fromRight = true)
                drawBatteryBar(canvas, barWidth / 2, barWidth, fromRight = false)
            }
            BAR_REVERSE -> drawBatteryBar(canvas, 0f, barWidth, fromRight = !isRtl)
            else -> drawBatteryBar(canvas, 0f, barWidth, fromRight = isRtl)
        }
    }

    private fun drawBatteryBar(canvas: Canvas, left: Float, right: Float, fromRight: Boolean) {
        val full = right - left
        val filled = full * scene.level / 100
        drawBatteryBarPart(canvas, left, right, 0f, filled, fromRight)
        // SystemUI lays the moving part out past the end of the bar in a right-to-left language.
        if (chargeAnimator != null && !isRtl) {
            val start = full + (filled - full) * chargePhase
            drawBatteryBarPart(canvas, left, right, start,
                min(start + CHARGER_DP * density, full), fromRight)
        }
    }

    private fun drawBatteryBarPart(
        canvas: Canvas, left: Float, right: Float, start: Float, end: Float, fromRight: Boolean,
    ) {
        if (end <= start) return
        if (fromRight) {
            canvas.drawRect(right - end, 0f, right - start, batteryBarThickness, batteryBarPaint)
        } else {
            canvas.drawRect(left + start, 0f, left + end, batteryBarThickness, batteryBarPaint)
        }
    }

    private fun value(key: String) = values.getValue(key)

    private fun sp(value: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** An icon of SystemUI in the white of a status bar over a dark wallpaper. */
    private fun sysUiDrawable(name: String): Drawable? {
        val id = sysUiRes.getIdentifier(name, "drawable", SYSTEMUI_PACKAGE)
        if (id == 0) return null
        val drawable = sysUiRes.getDrawable(id, context.theme)
        if (name !in chipNames) drawable.mutate().setTint(Color.WHITE)
        return drawable
    }

    private fun sysUiString(name: String): String {
        val id = sysUiRes.getIdentifier(name, "string", SYSTEMUI_PACKAGE)
        return if (id == 0) "" else sysUiRes.getString(id)
    }

    companion object {
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"

        /** The scenes of a page about the battery. */
        @JvmField
        val BATTERY_SCENES =
            listOf(Scene.BATTERY_NORMAL, Scene.BATTERY_LOW, Scene.BATTERY_CHARGING)

        @JvmField
        val TRAFFIC_SCENES =
            listOf(Scene.TRAFFIC_NONE, Scene.TRAFFIC_UPLOAD, Scene.TRAFFIC_DOWNLOAD)

        private const val SCALE = 1.7f
        /** Keeps the bar out of the rounded corners of the stage. */
        private const val EDGE_DP = 11f
        private const val MIN_GAP_DP = 8f

        // Clock
        private const val KEY_CLOCK_POSITION = "status_bar_clock"
        private const val KEY_AM_PM = "status_bar_am_pm"
        private const val KEY_SECONDS = "clock_seconds"
        private const val KEY_PERIOD = "status_bar_clock_period_separator"
        private const val KEY_BOLD = "status_bar_clock_bold"
        private const val KEY_DATE_DISPLAY = "status_bar_clock_date_display"
        private const val KEY_DATE_POSITION = "status_bar_clock_date_position"
        private const val KEY_DATE_STYLE = "status_bar_clock_date_style"
        private const val KEY_DATE_FORMAT = "status_bar_clock_date_format"
        private const val KEY_HIDDEN_ICONS = "icon_blacklist"
        private const val CLOCK_SLOT = "clock"
        private const val POSITION_RIGHT = 0
        private const val POSITION_CENTER = 1
        private const val POSITION_LEFT = 2
        private const val AM_PM_NORMAL = 0
        private const val AM_PM_SMALL = 1
        private const val AM_PM_GONE = 2
        private const val DATE_HIDDEN = 0
        private const val DATE_SMALL = 1
        private const val DATE_BEFORE = 0
        private const val DATE_LOWERCASE = 1
        private const val DATE_UPPERCASE = 2
        private const val SMALL = 0.7f
        private const val MARK_START = "\uEF00"
        private const val MARK_END = "\uEF01"
        private const val CONTAINER_HEIGHT_SP = 22f
        private const val CLOCK_PADDING_DP = 4f

        // The chip of the clock
        private const val KEY_CHIP = "statusbar_clock_chip"
        private const val KEY_CHIP_COLOR_MODE = "statusbar_clock_chip_gradient_color_mode"
        private const val KEY_CHIP_START = "statusbar_clock_chip_gradient_start_color"
        private const val KEY_CHIP_END = "statusbar_clock_chip_gradient_end_color"
        private const val KEY_CHIP_ANGLE = "statusbar_clock_chip_gradient_angle"
        private const val KEY_CHIP_MASK = "statusbar_clock_chip_gradient_mask_text"
        private const val CHIP_LIGHT = 5
        private const val CHIP_GRADIENT = 13
        private const val CHIP_COLORS_CUSTOM = 1
        private const val CHIP_TEXT_MASK = 1
        private const val CHIP_TEXT_DARK = 0xFF1B1B1F.toInt()
        private const val CHIP_PADDING_DP = 8f

        // Network traffic
        private const val KEY_TRAFFIC = "network_traffic_enabled"
        private const val KEY_TRAFFIC_MODE = "network_traffic_mode"
        private const val KEY_TRAFFIC_AUTO_HIDE = "network_traffic_autohide"
        private const val KEY_TRAFFIC_THRESHOLD = "network_traffic_autohide_threshold"
        private const val KEY_TRAFFIC_UNITS = "network_traffic_units"
        private const val KEY_TRAFFIC_HIDE_ARROW = "network_traffic_hidearrow"
        private const val TRAFFIC_BOTH = 0
        private const val TRAFFIC_UPLOAD = 1
        private const val TRAFFIC_DOWNLOAD = 2
        private const val KILO = 1000L
        private const val MEGA = KILO * KILO

        // Battery
        private const val KEY_BATTERY_STYLE = "status_bar_battery_style"
        private const val KEY_BATTERY_PERCENT = "status_bar_show_battery_percent"
        private const val PERCENT_INSIDE = 1
        private const val PERCENT_NEXT_TO = 2
        private const val BOLT = "\u26A1"

        // Battery bar
        private const val KEY_BAR = "statusbar_battery_bar"
        private const val KEY_BAR_THICKNESS = "statusbar_battery_bar_thickness"
        private const val KEY_BAR_STYLE = "statusbar_battery_bar_style"
        private const val KEY_BAR_BLEND = "statusbar_battery_bar_blend_color"
        private const val KEY_BAR_BLEND_REVERSE = "statusbar_battery_bar_blend_color_reverse"
        private const val KEY_BAR_COLOR = "statusbar_battery_bar_color"
        private const val KEY_BAR_LOW_COLOR = "statusbar_battery_bar_battery_low_color"
        private const val KEY_BAR_ANIMATE = "statusbar_battery_bar_animate"
        private const val KEY_BAR_USE_CHARGING_COLOR =
            "statusbar_battery_bar_enable_charging_color"
        private const val KEY_BAR_CHARGING_COLOR = "statusbar_battery_bar_charging_color"
        private const val BAR_SYMMETRIC = 1
        private const val BAR_REVERSE = 2
        private const val BAR_LOW_LEVEL = 20
        private const val CHARGER_DP = 4f
        private const val CHARGE_DURATION_MS = 1000L
        private const val CHARGE_FRAME_MS = 1000L / 60

        private val SYSTEM_KEYS = mapOf(
            KEY_PERIOD to 0,
            KEY_BOLD to 0,
            KEY_DATE_DISPLAY to DATE_HIDDEN,
            KEY_DATE_POSITION to DATE_BEFORE,
            KEY_DATE_STYLE to 0,
            KEY_CHIP to 0,
            KEY_CHIP_COLOR_MODE to 0,
            KEY_CHIP_START to 0xFFFF6B6B.toInt(),
            KEY_CHIP_END to 0xFF4ECDC4.toInt(),
            KEY_CHIP_ANGLE to 0,
            KEY_CHIP_MASK to 0,
            KEY_TRAFFIC to 0,
            KEY_TRAFFIC_MODE to TRAFFIC_BOTH,
            KEY_TRAFFIC_AUTO_HIDE to 0,
            KEY_TRAFFIC_THRESHOLD to 0,
            KEY_TRAFFIC_UNITS to 1,
            KEY_TRAFFIC_HIDE_ARROW to 0,
            KEY_BAR to 0,
            KEY_BAR_THICKNESS to 2,
            KEY_BAR_STYLE to 0,
            KEY_BAR_BLEND to 1,
            KEY_BAR_BLEND_REVERSE to 0,
            KEY_BAR_COLOR to 0xFF76C124.toInt(),
            KEY_BAR_LOW_COLOR to 0xFFF90028.toInt(),
            KEY_BAR_ANIMATE to 1,
            KEY_BAR_USE_CHARGING_COLOR to 1,
            KEY_BAR_CHARGING_COLOR to 0xFFFFC90F.toInt(),
        )
        private val SECURE_KEYS = mapOf(KEY_SECONDS to 0)
        private val LINEAGE_KEYS = mapOf(
            KEY_CLOCK_POSITION to POSITION_LEFT,
            KEY_AM_PM to AM_PM_GONE,
            KEY_BATTERY_STYLE to StatusBarBatteryIcon.STYLE_DEFAULT,
            KEY_BATTERY_PERCENT to 0,
        )
    }
}
