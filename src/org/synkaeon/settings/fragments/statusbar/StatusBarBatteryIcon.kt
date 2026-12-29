/*
 * SPDX-FileCopyrightText: Synkaeon
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.PathParser
import android.util.TypedValue
import kotlin.math.ceil
import kotlin.math.min

/**
 * The battery icon of the status bar, as UnifiedBattery of SystemUI draws it. It is drawn in the
 * units of BatteryFrame, which are one sp each at the height the status bar gives the icon.
 */
internal class StatusBarBatteryIcon(context: Context) {

    var style = STYLE_DEFAULT
    var showsLevel = false
    var level = 0
    var isCharging = false

    private val unit =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, HEIGHT, context.resources.displayMetrics) / HEIGHT
    private val density = context.resources.displayMetrics.density
    private val errorColor = context.getColor(com.android.internal.R.color.materialColorError)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = RING_WIDTH
    }
    private val cutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        blendMode = BlendMode.CLEAR
    }
    private val levelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 6f, context.resources.displayMetrics) / unit
        typeface = Typeface.create(Typeface.DEFAULT, 700, false)
    }
    private val dots = DashPathEffect(floatArrayOf(3 * density / unit, 2 * density / unit), 0f)
    private val body = RectF(FRAME, FRAME, FRAME + BODY_WIDTH, FRAME + BODY_HEIGHT)
    private val ring = RectF(RING_INSET, RING_INSET, HEIGHT - RING_INSET, HEIGHT - RING_INSET)
    private val layer = RectF()
    private val bolt = path(BOLT)
    private val boltBounds = RectF().also { bolt.computeBounds(it, true) }
    private val cap = path(CAP)
    private val digits = DIGITS.mapValues { Glyph(path(it.value.path), it.value.width, it.value.height) }

    private val isCircle get() = style == STYLE_CIRCLE || style == STYLE_CIRCLE_DOTTED

    /** The width in pixels. */
    val width: Float
        get() = unit * when {
            isCircle -> HEIGHT
            isCharging -> FRAME_WIDTH + BOLT_WIDTH * (1 - BOLT_OVERLAP) - FRAME
            else -> FRAME_WIDTH + CAP_WIDTH
        }

    fun draw(canvas: Canvas, left: Float, centerY: Float, isRtl: Boolean) {
        canvas.save()
        canvas.translate(left, centerY - HEIGHT * unit / 2)
        canvas.scale(unit, unit)
        // The bolt cuts its outline out of what is below it.
        layer.set(0f, 0f, width / unit, HEIGHT)
        canvas.saveLayer(layer, null)
        if (isCircle) drawCircle(canvas) else drawBattery(canvas, isRtl)
        canvas.restore()
        canvas.restore()
    }

    private fun drawBattery(canvas: Canvas, isRtl: Boolean) {
        val background = if (showsLevel) BACKGROUND_WITH_LEVEL else BACKGROUND
        canvas.save()
        if (isRtl) canvas.translate(layer.right - FRAME_WIDTH, 0f)
        paint.color = background
        canvas.drawRoundRect(body, BODY_RADIUS, BODY_RADIUS, paint)

        val filled = ceil(level / 100f * BODY_WIDTH)
        canvas.save()
        if (isRtl) canvas.clipRect(body.right - filled, body.top, body.right, body.bottom)
        else canvas.clipRect(body.left, body.top, body.left + filled, body.bottom)
        paint.color = when {
            isCharging -> CHARGING
            level <= LOW_LEVEL -> LOW
            else -> Color.WHITE
        }
        canvas.drawRoundRect(body, BODY_RADIUS, BODY_RADIUS, paint)
        canvas.restore()
        if (showsLevel) drawLevel(canvas)
        canvas.restore()

        canvas.save()
        if (isCharging) {
            canvas.translate(
                if (isRtl) 0f else FRAME_WIDTH - BOLT_OVERLAP * BOLT_WIDTH - FRAME,
                (HEIGHT - BOLT_HEIGHT) / 2)
            drawBolt(canvas)
        } else {
            canvas.translate(if (isRtl) CAP_WIDTH else FRAME_WIDTH, (HEIGHT - CAP_HEIGHT) / 2)
            if (isRtl) canvas.scale(-1f, 1f)
            paint.color = background
            canvas.drawPath(cap, paint)
        }
        canvas.restore()
    }

    private fun drawLevel(canvas: Canvas) {
        val tens = digits.getValue(level / 10)
        val ones = digits.getValue(level % 10)
        paint.color = LEVEL
        var x = body.centerX() - (tens.width + DIGIT_GAP + ones.width) / 2
        for (i in 0..1) {
            val digit = if (i == 0) tens else ones
            canvas.save()
            canvas.translate(x, body.centerY() - digit.height / 2)
            canvas.drawPath(digit.path, paint)
            canvas.restore()
            x += digit.width + DIGIT_GAP
        }
    }

    private fun drawCircle(canvas: Canvas) {
        ringPaint.pathEffect = null
        ringPaint.color = BACKGROUND
        canvas.drawOval(ring, ringPaint)
        ringPaint.color = when {
            isCharging -> CHARGING
            level <= LOW_LEVEL -> errorColor
            else -> Color.WHITE
        }
        if (style == STYLE_CIRCLE_DOTTED) ringPaint.pathEffect = dots
        canvas.drawArc(ring, 270f, 3.6f * level, false, ringPaint)

        if (isCharging) {
            val inset = RING_WIDTH * 2 + FRAME
            val size = HEIGHT - 2 * inset
            val scale = min(size / BOLT_WIDTH, size / BOLT_HEIGHT)
            canvas.save()
            canvas.translate(inset, inset)
            canvas.scale(scale, scale)
            canvas.translate((size - boltBounds.width() * scale) / 2,
                (size - boltBounds.height() * scale) / 2)
            drawBolt(canvas)
            canvas.restore()
        } else if (showsLevel) {
            canvas.drawText(LEVELS[level], HEIGHT / 2,
                (HEIGHT - levelPaint.ascent() - levelPaint.descent()) / 2, levelPaint)
        }
    }

    private fun drawBolt(canvas: Canvas) {
        canvas.drawPath(bolt, cutoutPaint)
        paint.color = Color.WHITE
        canvas.drawPath(bolt, paint)
    }

    private fun path(data: String): Path = PathParser.createPathFromPathData(data)

    private class GlyphData(val path: String, val width: Float, val height: Float)

    private class Glyph(val path: Path, val width: Float, val height: Float)

    companion object {
        // BatteryRepository
        const val STYLE_DEFAULT = 0
        const val STYLE_CIRCLE = 1
        const val STYLE_TEXT = 2
        const val STYLE_CIRCLE_DOTTED = 3

        /** BatteryInteractor */
        private const val LOW_LEVEL = 20

        // BatteryFrame
        private const val HEIGHT = 15f
        private const val FRAME = 1f
        private const val BODY_WIDTH = 24f
        private const val BODY_HEIGHT = 13f
        private const val BODY_RADIUS = 4f
        private const val FRAME_WIDTH = BODY_WIDTH + 2 * FRAME
        private const val CAP_WIDTH = 1.5f
        private const val CAP_HEIGHT = 6.03f

        // UnifiedBattery
        private const val BOLT_OVERLAP = .2f
        private const val DIGIT_GAP = .8f
        private const val RING_WIDTH = BODY_HEIGHT / 6.5f
        private const val RING_INSET = FRAME + RING_WIDTH / 2

        // BatteryColors.DarkTheme
        private const val CHARGING = 0xFF18CC47.toInt()
        private const val LOW = 0xFFFF0E01.toInt()
        private const val BACKGROUND = 0x73FFFFFF
        private const val BACKGROUND_WITH_LEVEL = 0x8CFFFFFF.toInt()
        private const val LEVEL = 0xBF000000.toInt()

        private val LEVELS = Array(100) { it.toString() }

        private const val CAP =
            "M0.3333,-0.0037L0,-0.0037L0,6.0234L0.3333,6.0234C0.9777,6.0234 1.5,5.501" +
                "1 1.5,4.8567L1.5,1.163C1.5,0.5187 0.9777,-0.0037 0.3333,-0.0037Z"

        // BatteryGlyph
        private const val BOLT_WIDTH = 8f
        private const val BOLT_HEIGHT = 9f
        private const val BOLT =
            "M7.672,3.375L4.302,3.375L5.038,0.563C5.113,0.281 4.91,0 4.633,0C4.515,0 " +
                "4.398,0.056 4.324,0.146L0.09,5.051C-0.102,5.276 0.047,5.625 0.335,5.625L" +
                "3.705,5.625L2.969,8.438C2.895,8.719 3.097,9 3.374,9C3.492,9 3.609,8.944 " +
                "3.684,8.854L7.917,3.949C8.109,3.724 7.96,3.375 7.672,3.375Z"
        private val DIGITS = mapOf(
            0 to GlyphData(
                "M3.578,9.01C2.502,9.01 1.636,8.598 0.98,7.774C0.328,6.95 0.002,5.858 0.0" +
                    "02,4.498C0.002,3.138 0.328,2.048 0.98,1.228C1.636,0.408 2.502,-0.002 3.5" +
                    "78,-0.002C4.662,-0.002 5.532,0.408 6.188,1.228C6.844,2.048 7.172,3.138 7" +
                    ".172,4.498C7.172,5.858 6.844,6.95 6.188,7.774C5.532,8.598 4.662,9.01 3.5" +
                    "78,9.01ZM3.59,7.456C4.214,7.456 4.684,7.19 5,6.658C5.32,6.122 5.48,5.402" +
                    " 5.48,4.498C5.48,3.594 5.32,2.878 5,2.35C4.684,1.818 4.214,1.552 3.59,1." +
                    "552C2.966,1.552 2.494,1.818 2.174,2.35C1.854,2.878 1.694,3.594 1.694,4.4" +
                    "98C1.694,5.402 1.854,6.122 2.174,6.658C2.494,7.19 2.966,7.456 3.59,7.456" +
                    "Z",
                7.07f, 9.01f),
            1 to GlyphData(
                "M3.062,8.75C2.834,8.75 2.638,8.668 2.474,8.504C2.314,8.34 2.234,8.142 2." +
                    "234,7.91L2.234,2.252L1.16,3.032C0.996,3.148 0.816,3.19 0.62,3.158C0.424," +
                    "3.126 0.266,3.032 0.146,2.876C0.026,2.716 -0.018,2.534 0.014,2.33C0.046," +
                    "2.126 0.146,1.966 0.314,1.85L2.642,0.17C2.698,0.126 2.76,0.086 2.828,0.0" +
                    "5C2.9,0.014 2.992,-0.004 3.104,-0.004C3.328,-0.004 3.516,0.076 3.668,0.2" +
                    "36C3.82,0.392 3.896,0.584 3.896,0.812L3.896,7.91C3.896,8.142 3.814,8.34 " +
                    "3.65,8.504C3.486,8.668 3.29,8.75 3.062,8.75Z",
                3.89f, 8.75f),
            2 to GlyphData(
                "M0.922,8.8C0.662,8.8 0.442,8.714 0.262,8.542C0.086,8.366 -0.002,8.152 -0" +
                    ".002,7.9C-0.002,7.756 0.028,7.628 0.088,7.516C0.148,7.404 0.218,7.31 0.2" +
                    "98,7.234L2.77,4.762C3.166,4.378 3.482,4.022 3.718,3.694C3.958,3.366 4.07" +
                    "8,3.038 4.078,2.71C4.078,2.358 3.97,2.076 3.754,1.864C3.542,1.648 3.248," +
                    "1.54 2.872,1.54C2.628,1.54 2.426,1.578 2.266,1.654C2.106,1.73 1.96,1.84 " +
                    "1.828,1.984C1.696,2.124 1.58,2.276 1.48,2.44C1.384,2.604 1.244,2.714 1.0" +
                    "6,2.77C0.88,2.822 0.696,2.804 0.508,2.716C0.324,2.624 0.2,2.478 0.136,2." +
                    "278C0.072,2.078 0.094,1.854 0.202,1.606C0.31,1.358 0.494,1.104 0.754,0.8" +
                    "44C1.018,0.58 1.328,0.374 1.684,0.226C2.04,0.074 2.462,-0.002 2.95,-0.00" +
                    "2C3.79,-0.002 4.47,0.242 4.99,0.73C5.514,1.218 5.776,1.842 5.776,2.602C5" +
                    ".776,3.094 5.664,3.544 5.44,3.952C5.216,4.36 4.848,4.806 4.336,5.29L2.30" +
                    "8,7.258L2.326,7.3L5.314,7.3C5.522,7.3 5.7,7.374 5.848,7.522C5.996,7.67 6" +
                    ".07,7.846 6.07,8.05C6.07,8.254 5.996,8.43 5.848,8.578C5.7,8.726 5.522,8." +
                    "8 5.314,8.8L0.922,8.8Z",
                6.07f, 8.80f),
            3 to GlyphData(
                "M2.968,9.01C2.408,9.01 1.934,8.93 1.546,8.77C1.158,8.606 0.83,8.378 0.56" +
                    "2,8.086C0.298,7.794 0.128,7.526 0.052,7.282C-0.024,7.038 -0.022,6.83 0.0" +
                    "58,6.658C0.142,6.482 0.274,6.36 0.454,6.292C0.634,6.22 0.806,6.212 0.97," +
                    "6.268C1.138,6.32 1.262,6.422 1.342,6.574C1.426,6.722 1.54,6.876 1.684,7." +
                    "036C1.832,7.196 2.006,7.324 2.206,7.42C2.41,7.512 2.658,7.558 2.95,7.558" +
                    "C3.402,7.558 3.77,7.438 4.054,7.198C4.342,6.954 4.486,6.644 4.486,6.268C" +
                    "4.486,5.868 4.352,5.558 4.084,5.338C3.82,5.118 3.442,5.008 2.95,5.008L2." +
                    "77,5.008C2.59,5.008 2.434,4.944 2.302,4.816C2.174,4.688 2.11,4.536 2.11," +
                    "4.36C2.11,4.18 2.174,4.026 2.302,3.898C2.43,3.77 2.582,3.706 2.758,3.706" +
                    "L2.872,3.706C3.276,3.706 3.596,3.608 3.832,3.412C4.072,3.212 4.192,2.922" +
                    " 4.192,2.542C4.192,2.21 4.076,1.944 3.844,1.744C3.616,1.54 3.306,1.438 2" +
                    ".914,1.438C2.674,1.438 2.468,1.476 2.296,1.552C2.128,1.624 1.978,1.726 1" +
                    ".846,1.858C1.714,1.986 1.604,2.11 1.516,2.23C1.432,2.35 1.306,2.432 1.13" +
                    "8,2.476C0.974,2.516 0.806,2.492 0.634,2.404C0.466,2.312 0.354,2.176 0.29" +
                    "8,1.996C0.242,1.812 0.26,1.618 0.352,1.414C0.444,1.206 0.618,0.982 0.874" +
                    ",0.742C1.134,0.502 1.436,0.318 1.78,0.19C2.128,0.062 2.542,-0.002 3.022," +
                    "-0.002C3.918,-0.002 4.61,0.218 5.098,0.658C5.586,1.098 5.83,1.652 5.83,2" +
                    ".32C5.83,2.804 5.708,3.204 5.464,3.52C5.22,3.836 4.872,4.064 4.42,4.204L" +
                    "4.42,4.252C4.972,4.376 5.402,4.618 5.71,4.978C6.018,5.338 6.172,5.806 6." +
                    "172,6.382C6.172,7.126 5.89,7.75 5.326,8.254C4.766,8.758 3.98,9.01 2.968," +
                    "9.01Z",
                6.18f, 9.01f),
            4 to GlyphData(
                "M4.882,8.79C4.662,8.79 4.47,8.71 4.306,8.55C4.146,8.386 4.066,8.19 4.066" +
                    ",7.962L4.066,6.198L4.18,5.916L4.18,1.422L4.834,2.04L4.144,2.04L1.624,5.5" +
                    "26L4.726,5.526L5.116,5.46L6.19,5.46C6.386,5.46 6.554,5.53 6.694,5.67C6.8" +
                    "34,5.81 6.904,5.978 6.904,6.174C6.904,6.37 6.834,6.538 6.694,6.678C6.554" +
                    ",6.818 6.386,6.888 6.19,6.888L1,6.888C0.716,6.888 0.478,6.796 0.286,6.61" +
                    "2C0.094,6.428 -0.002,6.202 -0.002,5.934C-0.002,5.802 0.018,5.692 0.058,5" +
                    ".604C0.098,5.516 0.146,5.432 0.202,5.352L3.724,0.48C3.82,0.348 3.946,0.2" +
                    "36 4.102,0.144C4.262,0.048 4.436,-0 4.624,-0C4.928,-0 5.184,0.11 5.392,0" +
                    ".33C5.6,0.546 5.704,0.81 5.704,1.122L5.704,7.962C5.704,8.19 5.622,8.386 " +
                    "5.458,8.55C5.298,8.71 5.106,8.79 4.882,8.79Z",
                6.91f, 8.79f),
            5 to GlyphData(
                "M2.94,8.794C2.392,8.794 1.92,8.71 1.524,8.542C1.132,8.374 0.8,8.14 0.528" +
                    ",7.84C0.26,7.54 0.096,7.27 0.036,7.03C-0.024,6.79 -0.008,6.586 0.084,6.4" +
                    "18C0.176,6.25 0.306,6.134 0.474,6.07C0.642,6.006 0.808,5.998 0.972,6.046" +
                    "C1.14,6.094 1.266,6.188 1.35,6.328C1.434,6.468 1.542,6.618 1.674,6.778C1" +
                    ".81,6.934 1.976,7.06 2.172,7.156C2.368,7.252 2.606,7.3 2.886,7.3C3.346,7" +
                    ".3 3.716,7.164 3.996,6.892C4.276,6.62 4.416,6.256 4.416,5.8C4.416,5.36 4" +
                    ".278,5.006 4.002,4.738C3.726,4.47 3.38,4.336 2.964,4.336C2.728,4.336 2.5" +
                    "22,4.38 2.346,4.468C2.17,4.552 2.03,4.632 1.926,4.708C1.77,4.808 1.608,4" +
                    ".876 1.44,4.912C1.276,4.948 1.094,4.926 0.894,4.846C0.682,4.762 0.516,4." +
                    "614 0.396,4.402C0.28,4.19 0.236,3.968 0.264,3.736L0.624,0.904C0.652,0.65" +
                    "6 0.766,0.444 0.966,0.268C1.166,0.088 1.392,-0.002 1.644,-0.002L4.89,-0." +
                    "002C5.098,-0.002 5.274,0.072 5.418,0.22C5.566,0.364 5.64,0.536 5.64,0.73" +
                    "6C5.64,0.94 5.566,1.114 5.418,1.258C5.274,1.402 5.098,1.474 4.89,1.474L1" +
                    ".956,1.474L1.692,3.538L1.734,3.55C1.95,3.374 2.194,3.238 2.466,3.142C2.7" +
                    "42,3.042 3.052,2.992 3.396,2.992C4.16,2.992 4.796,3.256 5.304,3.784C5.81" +
                    "6,4.312 6.072,4.99 6.072,5.818C6.072,6.698 5.782,7.414 5.202,7.966C4.626" +
                    ",8.518 3.872,8.794 2.94,8.794Z",
                6.07f, 8.80f),
            6 to GlyphData(
                "M3.26,8.914C2.28,8.914 1.492,8.624 0.896,8.044C0.3,7.464 0.002,6.714 0.0" +
                    "02,5.794C0.002,5.194 0.156,4.612 0.464,4.048C0.772,3.484 1.23,2.854 1.83" +
                    "8,2.158L3.404,0.274C3.536,0.118 3.708,0.03 3.92,0.01C4.136,-0.014 4.324," +
                    "0.038 4.484,0.166C4.66,0.306 4.758,0.486 4.778,0.706C4.802,0.926 4.74,1." +
                    "118 4.592,1.282L3.548,2.548C3.352,2.78 3.034,3.04 2.594,3.328C2.158,3.61" +
                    "2 1.764,4.438 1.412,5.806L0.164,5.788C0.368,4.808 0.816,4.094 1.508,3.64" +
                    "6C2.2,3.198 2.948,2.974 3.752,2.974C4.524,2.974 5.174,3.242 5.702,3.778C" +
                    "6.234,4.314 6.5,4.996 6.5,5.824C6.5,6.696 6.198,7.43 5.594,8.026C4.994,8" +
                    ".618 4.216,8.914 3.26,8.914ZM3.254,7.456C3.718,7.456 4.096,7.31 4.388,7." +
                    "018C4.68,6.722 4.826,6.332 4.826,5.848C4.826,5.372 4.678,4.988 4.382,4.6" +
                    "96C4.09,4.404 3.714,4.258 3.254,4.258C2.79,4.258 2.41,4.402 2.114,4.69C1" +
                    ".818,4.978 1.67,5.364 1.67,5.848C1.67,6.328 1.818,6.716 2.114,7.012C2.41" +
                    ",7.308 2.79,7.456 3.254,7.456Z",
                6.50f, 8.91f),
            7 to GlyphData(
                "M1.322,8.536C1.114,8.432 0.976,8.268 0.908,8.044C0.844,7.82 0.868,7.606 " +
                    "0.98,7.402L4.136,1.546L4.112,1.504L0.758,1.504C0.546,1.504 0.366,1.43 0." +
                    "218,1.282C0.07,1.134 -0.004,0.958 -0.004,0.754C-0.004,0.546 0.07,0.368 0" +
                    ".218,0.22C0.366,0.072 0.546,-0.002 0.758,-0.002L5.06,-0.002C5.356,-0.002" +
                    " 5.604,0.094 5.804,0.286C6.008,0.478 6.11,0.716 6.11,1C6.11,1.108 6.094," +
                    "1.206 6.062,1.294C6.03,1.378 5.996,1.456 5.96,1.528L2.438,8.182C2.334,8." +
                    "386 2.172,8.522 1.952,8.59C1.732,8.662 1.522,8.644 1.322,8.536Z",
                6.11f, 8.64f),
            8 to GlyphData(
                "M3.15,9.01C2.19,9.01 1.424,8.766 0.852,8.278C0.284,7.79 0,7.164 0,6.4C0," +
                    "5.88 0.148,5.43 0.444,5.05C0.74,4.666 1.12,4.396 1.584,4.24L1.584,4.198C" +
                    "1.22,4.03 0.918,3.79 0.678,3.478C0.438,3.162 0.318,2.786 0.318,2.35C0.31" +
                    "8,1.654 0.578,1.088 1.098,0.652C1.618,0.216 2.302,-0.002 3.15,-0.002C4.0" +
                    "02,-0.002 4.686,0.216 5.202,0.652C5.722,1.088 5.982,1.654 5.982,2.35C5.9" +
                    "82,2.786 5.86,3.166 5.616,3.49C5.372,3.81 5.072,4.046 4.716,4.198L4.716," +
                    "4.24C5.18,4.396 5.56,4.658 5.856,5.026C6.156,5.394 6.306,5.85 6.306,6.39" +
                    "4C6.306,7.162 6.02,7.79 5.448,8.278C4.876,8.766 4.11,9.01 3.15,9.01ZM3.1" +
                    "5,7.6C3.618,7.6 3.986,7.476 4.254,7.228C4.522,6.98 4.656,6.658 4.656,6.2" +
                    "62C4.656,5.866 4.522,5.54 4.254,5.284C3.99,5.024 3.622,4.894 3.15,4.894C" +
                    "2.69,4.894 2.324,5.02 2.052,5.272C1.784,5.524 1.65,5.85 1.65,6.25C1.65,6" +
                    ".646 1.784,6.97 2.052,7.222C2.32,7.474 2.686,7.6 3.15,7.6ZM3.15,3.67C3.5" +
                    "34,3.67 3.838,3.564 4.062,3.352C4.29,3.14 4.404,2.862 4.404,2.518C4.404," +
                    "2.174 4.29,1.898 4.062,1.69C3.834,1.482 3.53,1.378 3.15,1.378C2.77,1.378" +
                    " 2.466,1.482 2.238,1.69C2.01,1.898 1.896,2.174 1.896,2.518C1.896,2.862 2" +
                    ".01,3.14 2.238,3.352C2.466,3.564 2.77,3.67 3.15,3.67Z",
                6.31f, 9.01f),
            9 to GlyphData(
                "M3.244,0.004C4.22,0.004 5.006,0.296 5.602,0.88C6.198,1.46 6.496,2.208 6." +
                    "496,3.124C6.496,3.724 6.342,4.306 6.034,4.87C5.73,5.434 5.272,6.066 4.66" +
                    ",6.766L3.1,8.644C2.964,8.8 2.79,8.888 2.578,8.908C2.366,8.932 2.178,8.88" +
                    " 2.014,8.752C1.838,8.612 1.74,8.434 1.72,8.218C1.7,7.998 1.762,7.804 1.9" +
                    "06,7.636L2.956,6.37C3.148,6.142 3.462,5.884 3.898,5.596C4.338,5.308 4.73" +
                    "4,4.48 5.086,3.112L6.334,3.13C6.13,4.11 5.682,4.824 4.99,5.272C4.298,5.7" +
                    "2 3.55,5.944 2.746,5.944C1.974,5.944 1.324,5.676 0.796,5.14C0.268,4.604 " +
                    "0.004,3.922 0.004,3.094C0.004,2.222 0.304,1.49 0.904,0.898C1.508,0.302 2" +
                    ".288,0.004 3.244,0.004ZM3.244,1.462C2.784,1.462 2.406,1.61 2.11,1.906C1." +
                    "818,2.198 1.672,2.586 1.672,3.07C1.672,3.55 1.818,3.936 2.11,4.228C2.406" +
                    ",4.52 2.784,4.666 3.244,4.666C3.708,4.666 4.088,4.522 4.384,4.234C4.68,3" +
                    ".942 4.828,3.556 4.828,3.076C4.828,2.592 4.68,2.202 4.384,1.906C4.088,1." +
                    "61 3.708,1.462 3.244,1.462Z",
                6.49f, 8.91f),
        )
    }
}
