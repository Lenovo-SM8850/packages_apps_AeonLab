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
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.DisplayCutout
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator

import com.android.settings.R

import java.util.function.Consumer

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

import org.synkaeon.settings.utils.PreviewStage

/**
 * The top of the upright screen with the Dynamic Island of a sample track, as the capsule around
 * the camera or as the media card that opens from it. Sizes are those of
 * StatusBarDynamicIslandChip, StatusBarPopup and RedesignedMediaView of SystemUI. It follows the
 * stored settings while it is on the screen, and [preview] shows a value that is not stored yet.
 *
 * All drawing is in dp of the screen: the canvas is scaled to them.
 */
class DynamicIslandPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val isTablet = resources.configuration.smallestScreenWidthDp >= 600
    /** The part of the stage that the buttons take. */
    private val buttonsHeight = resources.getDimension(R.dimen.synk_group_height) +
        2 * resources.getDimension(R.dimen.preview_stage_gap)

    private val backdropPaint = Paint()
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val titlePaint = textPaint(17f, 600, Color.WHITE)
    private val artistPaint = textPaint(14.5f, 400, 0x8CFFFFFF.toInt())
    private val timePaint = textPaint(12f, 500, 0x99FFFFFF.toInt())
    private val note = context.getDrawable(R.drawable.ic_music_note)!!.mutate().apply {
        setTint(Color.WHITE)
        setBounds(-12, -12, 12, 12)
    }
    private val artShader =
        LinearGradient(0f, 0f, 1f, 1f, ART_START, ART_END, Shader.TileMode.CLAMP)
    private val glowShaders = Array(GLOW_TONES.size) {
        val tone = GLOW_TONES[it]
        RadialGradient(0f, 0f, 1f,
            intArrayOf(tone or 0xD9000000.toInt(), tone or 0x59000000, tone),
            floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    }
    private val blurNode = RenderNode("DynamicIslandPreview")
    private var blurRadius = 0f
    private var blurEnabled = false
    private val sweep by lazy { EdgeSweep() }

    // The screen
    private var screenWidth = 0f
    private var holePath: Path? = null
    private var holeSize = DEFAULT_HOLE_SIZE
    private var cutoutBottom = 0f
    private var isCentered = false
    private var cameraX = 0f
    private var islandY = DEFAULT_CENTER_Y

    private var enabled = false
    private var widthScale = 1f
    private var heightScale = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private var statusGlow = false
    private var colorMode = COLOR_MODE_DEFAULT
    private var padding = 0f

    private var expanded = false
    private var dragKey: String? = null
    private var dragValue = 0

    private val capsule = RectF()
    private var slot = 0f
    private val card = RectF()
    private var headerHeight = 0f
    private val shape = Path()
    private val icon = Path()
    private val wave = Path()
    private var timeWidth = 0f
    private var title: CharSequence = ""
    private var artist: CharSequence = ""
    private var rimShader: Shader? = null
    private var cardTint: Shader? = null

    private var visible = false
    private var animator: TimeAnimator? = null
    private var clock = 0L
    private var glowStart = 0L

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = updateLook()
    }
    private val blurListener = Consumer<Boolean> {
        blurEnabled = it
        invalidate()
    }

    /** Shows the card instead of the capsule. */
    fun setExpanded(value: Boolean) {
        expanded = value
        updateAnimation()
        invalidate()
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
        KEYS.forEach {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(it), false, observer, UserHandle.USER_ALL)
        }
        context.getSystemService(WindowManager::class.java)!!
            .addCrossWindowBlurEnabledListener(blurListener)
        updateScreen()
        applySettings()
    }

    override fun onDetachedFromWindow() {
        context.getSystemService(WindowManager::class.java)!!
            .removeCrossWindowBlurEnabledListener(blurListener)
        context.contentResolver.unregisterContentObserver(observer)
        visible = false
        updateAnimation()
        blurNode.discardDisplayList()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        updateAnimation()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateBackdrop()
        updateScreen()
        updateLook()
        requestLayout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateBackdrop()
    }

    /** It leaves most of a low window, such as one in landscape, to the settings below it. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val landscape = !PreviewStage.hasRoomAboveThumbs(context)
        val window = resources.configuration.screenHeightDp * density
        val height = min(resources.getDimension(R.dimen.preview_stage_height_tall),
            window * if (landscape) MAX_WINDOW_PART_LANDSCAPE else MAX_WINDOW_PART)
            .coerceAtLeast(MIN_HEIGHT * density)
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(height.toInt(), heightMeasureSpec))
    }

    private fun int(key: String, default: Int) =
        if (key == dragKey) dragValue
        else Settings.System.getIntForUser(
            context.contentResolver, key, default, UserHandle.USER_CURRENT)

    /** A text size in sp of the screen, in dp. */
    private fun sp(value: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics) / density

    private fun textPaint(size: Float, weight: Int, textColor: Int) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
            .apply {
                textSize = sp(size)
                typeface = Typeface.create(Typeface.DEFAULT, weight, false)
                color = textColor
            }

    private fun updateBackdrop() {
        backdropPaint.shader = previewBackdrop(this)
        val night = resources.configuration.isNightModeActive
        shapePaint.color = context.getColor(
            if (night) android.R.color.system_accent1_400 else android.R.color.system_accent1_300)
        blurNode.discardDisplayList()
    }

    private fun updateScreen() {
        val display = uprightDisplay(this) ?: return
        screenWidth = display.logicalWidth / density
        val cutout = DisplayCutout.fromResourcesForDisplay(resources, display)
        holePath = cutout?.cutoutPath?.let {
            Path(it).apply { transform(Matrix().apply { setScale(1 / density, 1 / density) }) }
        }
        val hole = cutout?.boundingRectTop?.takeUnless { it.isEmpty }
        cameraX = if (hole != null) hole.exactCenterX() / density else screenWidth / 2
        isCentered = hole != null && cameraX / screenWidth in 0.35f..0.65f
        holeSize = if (hole != null) hole.width() / density else DEFAULT_HOLE_SIZE
        islandY = if (hole != null) hole.exactCenterY() / density else DEFAULT_CENTER_Y
        cutoutBottom = if (hole != null) hole.bottom / density else 0f
    }

    private fun updateLook() {
        enabled = int(Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND, 0) != 0
        widthScale = (int(KEY_WIDTH_SCALE, 100) / 100f).coerceIn(SCALE_MIN, SCALE_MAX)
        heightScale = (int(KEY_HEIGHT_SCALE, 100) / 100f).coerceIn(SCALE_MIN, SCALE_MAX)
        offsetX = int(KEY_OFFSET_X_DP10, 0).coerceIn(-200, 200) / 10f
        offsetY = int(KEY_OFFSET_Y_DP10, 0).coerceIn(-200, 200) / 10f
        val glow = int(KEY_STATUS_GLOW, 0) != 0
        if (glow && !statusGlow) glowStart = clock
        statusGlow = glow
        colorMode = int(KEY_POPUP_COLOR_MODE, COLOR_MODE_DEFAULT)
        padding = int(KEY_CARD_PADDING, 0).coerceIn(0, 24).toFloat()
        layoutCapsule()
        layoutCard()
        updateAnimation()
        invalidate()
    }

    /** The size of CosIsland and of the media chip in it. */
    private fun layoutCapsule() {
        val base = max(30f, holeSize + 4)
        val height = if (heightScale >= 1f) {
            base * heightScale
        } else {
            val least = max(holeSize, 24f).coerceAtMost(base)
            least + (base - least) * (heightScale - SCALE_MIN) / (1f - SCALE_MIN)
        }
        slot = max(16f, height * 2 / 3)
        val content = 2 * slot + if (isCentered) holeSize + 8 else 8f
        val inset = height - slot
        val least = maxOf(height, content + inset, (if (isTablet) 164f else 100f) * widthScale)
        val width = (content * max(widthScale, 1f) + inset)
            .coerceIn(least, max(least, 202f * widthScale))
        val x = (if (isCentered) cameraX else screenWidth / 2) + offsetX
        val y = islandY + offsetY
        capsule.set(x - width / 2, y - height / 2, x + width / 2, y + height / 2)
    }

    /** The place that StatusBarPopup gives the card, and the size of RedesignedMediaView. */
    private fun layoutCard() {
        val margin = int(KEY_CARD_SIDE_MARGIN, 8).coerceIn(0, 48).toFloat()
        val topOffset = int(KEY_CARD_TOP_OFFSET, 0).coerceIn(-24, 100)
        var top = capsule.top - POPUP_PADDING
        if (int(KEY_COVER_CUTOUT, 0) == 0) top = max(top, cutoutBottom)
        top = max(top + topOffset, -POPUP_PADDING) + POPUP_PADDING

        val width = min(if (isTablet) 380f else 420f, screenWidth - 2 * margin).coerceAtLeast(1f)
        val center = if (isCentered) cameraX else capsule.centerX()
        val left = min(center - width / 2, screenWidth - margin - width).coerceAtLeast(margin)

        val textHeight = lineHeight(titlePaint) + 3 + lineHeight(artistPaint)
        headerHeight = max(56f, textHeight)
        val height = 18 + headerHeight + 23 + 17 + 66 + 2 * padding
        card.set(left, top, left + width, top + height)

        shape.rewind()
        shape.addRoundRect(card, CARD_CORNER, CARD_CORNER, Path.Direction.CW)
        rimShader = LinearGradient(0f, card.top, 0f, card.bottom, RIM_COLORS, RIM_STOPS,
            Shader.TileMode.CLAMP)
        cardTint = LinearGradient(0f, height * .4f, 0f, height, 0x006A2F81, 0x809041B0.toInt(),
            Shader.TileMode.CLAMP)

        val contentWidth = width - 2 * padding
        val textWidth = max(contentWidth - 148, 1f)
        title = TextUtils.ellipsize(context.getString(R.string.dynamic_island_preview_song),
            titlePaint, textWidth, TextUtils.TruncateAt.END)
        artist = TextUtils.ellipsize(context.getString(R.string.dynamic_island_preview_artist),
            artistPaint, textWidth, TextUtils.TruncateAt.END)
        timeWidth = timePaint.measureText("00:00") + 1

        // The played part of SquigglyProgress
        wave.rewind()
        wave.moveTo(-10f, 1.5f)
        var x = -10f
        var y = 1.5f
        while (x < contentWidth) {
            wave.cubicTo(x + 5, y, x + 5, -y, x + 10, -y)
            x += 10
            y = -y
        }
    }

    private fun lineHeight(paint: Paint) = paint.descent() - paint.ascent()

    /** Only the capsule moves. */
    private fun updateAnimation() {
        val run = visible && enabled && !expanded && ValueAnimator.areAnimatorsEnabled()
        if (run == (animator != null)) return
        animator?.cancel()
        animator = null
        clock = 0
        glowStart = 0
        if (!run) return
        animator = TimeAnimator().apply {
            setTimeListener { _, total, _ ->
                clock = total
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        drawBackdrop(canvas)
        val unit = density * if (expanded) cardZoom() else CAPSULE_ZOOM
        val left = (width - screenWidth * unit) / 2
        canvas.save()
        canvas.translate(left, 0f)
        canvas.scale(unit, unit)
        if (enabled) {
            if (expanded) drawCard(canvas, left, unit) else drawCapsule(canvas)
        }
        holePath?.let { canvas.drawPath(it, fill(Color.BLACK)) }
        canvas.restore()
    }

    /**
     * Fits the card as it is by default, so that its settings change its size and place. It
     * shrinks only for a card that would reach the buttons.
     */
    private fun cardZoom(): Float {
        val cardBottom =
            max(cutoutBottom + POPUP_PADDING + CARD_HEIGHT, card.bottom) + POPUP_PADDING
        return minOf(1f, width / (screenWidth * density),
            (height - buttonsHeight) / (cardBottom * density))
    }

    /** A backdrop with shapes, so that the glass of the card shows its blur. */
    private fun drawBackdrop(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, backdropPaint)
        canvas.drawCircle(w * .28f, h * .55f, h * .24f, shapePaint)
        canvas.drawCircle(w * .7f, h * .3f, h * .18f, shapePaint)
    }

    private fun fill(color: Int) = paint.apply { this.color = color }

    private fun stroke(width: Float, color: Int) = strokePaint.apply {
        strokeWidth = width
        this.color = color
    }

    private fun drawCapsule(canvas: Canvas) {
        val radius = capsule.height() / 2
        canvas.drawRoundRect(capsule, radius, radius, fill(Color.BLACK))
        canvas.drawRoundRect(capsule, radius, radius, fill(ART_TINT))

        val inset = (capsule.height() - slot) / 2
        val start = capsule.left + inset
        val end = capsule.right - inset - slot
        val top = capsule.top + inset
        drawArt(canvas, if (isLayoutRtl) end else start, top, slot, slot / 2)
        drawVoicePrint(canvas, if (isLayoutRtl) start else end, top)

        val glowTime = (clock - glowStart) % (EdgeSweep.DURATION_MS + GLOW_PAUSE_MS)
        if (statusGlow && animator != null && glowTime < EdgeSweep.DURATION_MS) {
            // The light is measured in pixels of the screen.
            canvas.save()
            canvas.translate(capsule.left, capsule.top)
            canvas.scale(1 / density, 1 / density)
            sweep.draw(canvas, capsule.width() * density, capsule.height() * density,
                glowTime / EdgeSweep.DURATION_MS.toFloat())
            canvas.restore()
        }

        strokeInside(canvas, capsule, radius, 0f, stroke(1.3f, 0x40959595))
    }

    private fun strokeInside(
        canvas: Canvas, bounds: RectF, radius: Float, inset: Float, paint: Paint,
    ) {
        val d = inset + paint.strokeWidth / 2
        canvas.drawRoundRect(bounds.left + d, bounds.top + d, bounds.right - d, bounds.bottom - d,
            radius, radius, paint)
    }

    private fun drawArt(canvas: Canvas, left: Float, top: Float, size: Float, radius: Float) {
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(size, size)
        paint.shader = artShader
        canvas.drawRoundRect(0f, 0f, 1f, 1f, radius / size, radius / size, fill(Color.WHITE))
        paint.shader = null
        canvas.restore()
        drawNote(canvas, left + size / 2, top + size / 2, size * .55f)
    }

    private fun drawNote(canvas: Canvas, x: Float, y: Float, size: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(size / 24, size / 24)
        note.draw(canvas)
        canvas.restore()
    }

    /** Stands in for the animation of CosVoicePrint, and has its dots without animations. */
    private fun drawVoicePrint(canvas: Canvas, left: Float, top: Float) {
        val unit = slot / 26
        val phase = clock % VOICE_MS / VOICE_MS.toFloat() * 2 * PI.toFloat()
        for (i in 0 until 6) {
            var half = 1.25f * unit
            if (animator != null) {
                half += (.5f + .5f * sin(phase * (1 + i % 2) + i * 1.7f)) * VOICE_REACH[i] * unit
            }
            val x = left + (.5f + 4.5f * i) * unit
            val y = top + slot / 2
            canvas.drawRoundRect(x, y - half, x + 2.5f * unit, y + half, 1.25f * unit, 1.25f * unit,
                fill(0xCCFFFFFF.toInt()))
        }
    }

    private fun drawCard(canvas: Canvas, stageLeft: Float, unit: Float) {
        canvas.save()
        canvas.clipPath(shape)
        drawCardSurface(canvas, stageLeft, unit)
        canvas.translate(card.left, card.top)
        drawArtGlow(canvas)
        canvas.translate(padding, padding)
        drawPlayer(canvas, card.width() - 2 * padding)
        canvas.restore()

        if (colorMode == COLOR_MODE_SOLID_BLACK) return
        strokeInside(canvas, card, CARD_CORNER, 0f, stroke(.8f, 0x59000000))
        strokePaint.shader = rimShader
        strokeInside(canvas, card, CARD_CORNER, .8f, stroke(1f, Color.WHITE))
        strokePaint.shader = null
    }

    /** PopupSurface */
    private fun drawCardSurface(canvas: Canvas, stageLeft: Float, unit: Float) {
        val heavy = colorMode == COLOR_MODE_BLUR
        if (colorMode == COLOR_MODE_SOLID_BLACK) {
            canvas.drawRect(card, fill(Color.BLACK))
        } else if (!blurEnabled || !canvas.isHardwareAccelerated) {
            canvas.drawRect(card, fill(0xE62C2C2E.toInt()))
        } else {
            canvas.save()
            canvas.scale(1 / unit, 1 / unit)
            canvas.translate(-stageLeft, 0f)
            canvas.drawRenderNode(blurredBackdrop((if (heavy) 34 else 14) * unit))
            canvas.restore()
            canvas.drawRect(card, fill(if (heavy) 0xB3000000.toInt() else 0x99000000.toInt()))
        }
    }

    private fun blurredBackdrop(radius: Float): RenderNode {
        if (!blurNode.hasDisplayList()) {
            blurNode.setPosition(0, 0, width, height)
            drawBackdrop(blurNode.beginRecording())
            blurNode.endRecording()
        }
        if (blurRadius != radius) {
            blurRadius = radius
            blurNode.setRenderEffect(
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
        }
        return blurNode
    }

    /** The colors of the art at the bottom of the card, as MediaArtworkEffects has them. */
    private fun drawArtGlow(canvas: Canvas) {
        val w = card.width()
        val h = card.height()
        paint.shader = cardTint
        canvas.drawRect(0f, h * .4f, w, h, fill(Color.WHITE))
        for (i in glowShaders.indices) {
            canvas.save()
            canvas.translate(GLOW_X[i] * w, GLOW_Y[i] * h)
            canvas.scale(GLOW_WIDTH[i] * w, GLOW_HEIGHT[i] * h)
            paint.shader = glowShaders[i]
            paint.alpha = GLOW_ALPHA[i]
            canvas.drawCircle(0f, 0f, 1f, paint)
            canvas.restore()
        }
        paint.shader = null
    }

    /** RedesignedMediaView, which is left to right in every language. */
    private fun drawPlayer(canvas: Canvas, width: Float) {
        drawArt(canvas, 18f, 18f, 56f, 12f)
        canvas.drawRoundRect(width - 50, 18f, width - 18, 50f, 9f, 9f, fill(0x2EFFFFFF))
        drawNote(canvas, width - 34, 34f, 18f)

        val textHeight = lineHeight(titlePaint) + 3 + lineHeight(artistPaint)
        var y = 18 + (headerHeight - textHeight) / 2
        canvas.drawText(title, 0, title.length, 88f, y - titlePaint.ascent(), titlePaint)
        y += lineHeight(titlePaint) + 3
        canvas.drawText(artist, 0, artist.length, 88f, y - artistPaint.ascent(), artistPaint)

        val seekY = 18 + headerHeight + 23
        val baseline = seekY - (timePaint.ascent() + timePaint.descent()) / 2
        canvas.drawText("1:42", 18f, baseline, timePaint)
        canvas.drawText("3:34", width - 18 - timeWidth, baseline, timePaint)
        val barStart = 28 + timeWidth
        val barLength = width - 56 - 2 * timeWidth
        if (barLength > 0) {
            val played = barLength * 102 / 214
            canvas.save()
            canvas.translate(barStart, seekY)
            canvas.drawLine(played, 0f, barLength, 0f, stroke(2f, 0x4DFFFFFF))
            canvas.clipRect(0f, -4f, played, 4f)
            canvas.drawPath(wave, stroke(2f, Color.WHITE))
            canvas.restore()
            canvas.drawRoundRect(barStart + played - 2, seekY - 8, barStart + played + 2, seekY + 8,
                2f, 2f, fill(Color.WHITE))
        }

        val buttonsY = seekY + 17 + 26
        val row = width - 36
        canvas.drawCircle(18 + row * .5f, buttonsY, 26f, fill(0x24FFFFFF))
        drawPause(canvas, 18 + row * .5f, buttonsY)
        drawSkip(canvas, 18 + row * .3f, buttonsY, -1)
        drawSkip(canvas, 18 + row * .7f, buttonsY, 1)
    }

    private fun drawPause(canvas: Canvas, x: Float, y: Float) {
        val size = 52 * .4f
        val bar = size * .22f
        val gap = size * .09f
        fill(Color.WHITE)
        canvas.drawRoundRect(x - gap - bar, y - size * .4f, x - gap, y + size * .4f,
            bar * .35f, bar * .35f, paint)
        canvas.drawRoundRect(x + gap, y - size * .4f, x + gap + bar, y + size * .4f,
            bar * .35f, bar * .35f, paint)
    }

    private fun drawSkip(canvas: Canvas, x: Float, y: Float, direction: Int) {
        val size = 43.68f * .5f
        val tip = x + .26f * size * direction
        val base = x - .26f * size * direction
        val half = .36f * size
        icon.rewind()
        icon.moveTo(base, y - half)
        icon.lineTo(tip, y)
        icon.lineTo(base, y + half)
        icon.close()
        canvas.drawPath(icon, fill(Color.WHITE))
        val bar = .11f * size
        val near = tip + direction * bar * .9f
        val far = near + direction * bar
        canvas.drawRoundRect(min(near, far), y - half, max(near, far), y + half,
            bar / 2, bar / 2, paint)
    }

    /** The light that ColorOSEdgeSweep of SystemUI runs around a capsule, with its shader. */
    private class EdgeSweep {
        private val glow = Layer(4.33f, .704f, floatArrayOf(0f, .8f, 0f, .6f))
        private val line = Layer(9.23f, .678f, floatArrayOf(0f, .4f, 0f, .2f))

        fun draw(canvas: Canvas, width: Float, height: Float, progress: Float) {
            val turn = START_TURN + (1f - START_TURN) * ease(progress, 0f, TRAVEL_END)
            val rise = ease(progress, 0f, RISE_END)

            val glowLevel = rise * (1f - ease(progress, HOLD_END, TRAVEL_END))
            glow.draw(canvas, width, height, turn, 0f, min(height / 2, 60f),
                .4f * glowLevel, .5f * glowLevel)

            val lineLevel = rise * (1f - ease(progress, HOLD_END, 1f))
            val lineWidth = 2f + 10f * rise * (1f - ease(progress, HOLD_END, NARROW_END))
            line.draw(canvas, width, height, turn, 1f, lineWidth, lineLevel, lineLevel)
        }

        private fun ease(progress: Float, start: Float, end: Float) =
            EASE.getInterpolation(((progress - start) / (end - start)).coerceIn(0f, 1f))

        private class Layer(curve: Float, curveMix: Float, spread: FloatArray) {
            private val shader = RuntimeShader(SOURCE).apply {
                setFloatUniform("uCurve", curve, curveMix)
                setFloatUniform("uSpread", spread)
            }
            private val paint = Paint()

            fun draw(
                canvas: Canvas, width: Float, height: Float, turn: Float, inset: Float,
                band: Float, nearAlpha: Float, farAlpha: Float,
            ) {
                shader.setFloatUniform("uSize", width, height)
                shader.setFloatUniform("uTurn", turn)
                shader.setFloatUniform("uBand", inset, inset + band)
                shader.setFloatUniform("uAlpha", nearAlpha, farAlpha)
                paint.shader = shader
                canvas.drawRect(0f, 0f, width, height, paint)
            }
        }

        companion object {
            const val DURATION_MS = 1200L
            private const val START_TURN = .25f
            private const val RISE_END = .125f
            private const val HOLD_END = .5f
            private const val NARROW_END = .683f
            private const val TRAVEL_END = .833f
            private val EASE = PathInterpolator(.33f, 0f, .67f, 1f)

            private const val SOURCE = """
                uniform float2 uSize;
                uniform float uTurn;
                uniform float2 uBand;
                uniform float4 uSpread;
                uniform float2 uAlpha;
                uniform float2 uCurve;

                float capsule(float2 p, float2 e) {
                    float2 q = sqrt(p * p + 1.0);
                    float r = e.y;
                    float scale = r / 80.0;
                    float s = q.x - max(e.x - r, 0.0);
                    float k = 26.6 * scale;
                    float soft = 0.5 * (s + sqrt(s * s + k * k));
                    float alongEnd = 1.0 - smoothstep(0.0, max(70.0 * scale, 1e-3), abs(s));
                    float acrossEnd = smoothstep(r - max(60.0 * scale, 1e-3), r, q.y);
                    float x = mix(max(s, 0.0), soft, clamp(alongEnd * acrossEnd, 0.0, 1.0));
                    return length(float2(x, q.y)) - r;
                }

                half4 main(float2 xy) {
                    float2 extent = uSize * 0.5;
                    float2 pos = xy - extent;
                    float d = capsule(pos, extent);
                    float shape = smoothstep(0.0, -2.0, d);
                    if (shape <= 0.001 || d < -uBand.y) {
                        return half4(0.0);
                    }
                    float perimeter = (extent.x + extent.y) * 2.0;
                    float lightAt = mod(uTurn + extent.x / perimeter * 0.5 + 0.5, 1.0);
                    float2 dir = normalize(pos);
                    float2 dirAbs = abs(dir);
                    float2 onBox = min(dirAbs.xy * extent.yx / max(float2(0.001), dirAbs.yx),
                        extent) * sign(dir);
                    float side = (lightAt <= 0.5 ? 1.0 : -1.0)
                        * dot(float2(-extent.y, extent.x), onBox);
                    float lightDistance = perimeter * min(lightAt, 1.0 - lightAt) * 2.0;
                    float2 fromCorner = abs(onBox - extent);
                    float here = fromCorner.x + fromCorner.y;
                    float toNear = side >= 0.0 ? abs(lightDistance - here) : lightDistance + here;
                    toNear = min(2.0 * perimeter - toNear, toNear);
                    float near = smoothstep(uSpread.y * perimeter, uSpread.x * perimeter, toNear);
                    float far = smoothstep(uSpread.w * perimeter, uSpread.z * perimeter,
                        perimeter - toNear);
                    float band = smoothstep(-uBand.y, -uBand.x, d);
                    band = mix(band, pow(band, uCurve.x), uCurve.y);
                    float a = clamp((uAlpha.x * near + uAlpha.y * far) * band, 0.0, 1.0);
                    return half4(a, a, a, a) * shape;
                }
            """
        }
    }

    companion object {
        const val KEY_WIDTH_SCALE = "status_bar_dynamic_island_width_scale"
        const val KEY_HEIGHT_SCALE = "status_bar_dynamic_island_height_scale"
        const val KEY_OFFSET_X_DP10 = "status_bar_dynamic_island_offset_x_dp10"
        const val KEY_OFFSET_Y_DP10 = "status_bar_dynamic_island_offset_y_dp10"
        const val KEY_STATUS_GLOW = "status_bar_dynamic_island_status_glow"
        const val KEY_POPUP_COLOR_MODE = "status_bar_dynamic_island_popup_color_mode"
        const val KEY_COVER_CUTOUT = "status_bar_dynamic_island_cover_cutout"
        const val KEY_CARD_TOP_OFFSET = "status_bar_dynamic_island_card_top_offset"
        const val KEY_CARD_SIDE_MARGIN = "status_bar_dynamic_island_card_side_margin"
        const val KEY_CARD_PADDING = "status_bar_dynamic_island_card_padding"
        private val KEYS = listOf(
            Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND, KEY_WIDTH_SCALE, KEY_HEIGHT_SCALE,
            KEY_OFFSET_X_DP10, KEY_OFFSET_Y_DP10, KEY_STATUS_GLOW, KEY_POPUP_COLOR_MODE,
            KEY_COVER_CUTOUT, KEY_CARD_TOP_OFFSET, KEY_CARD_SIDE_MARGIN, KEY_CARD_PADDING,
        )

        private const val SCALE_MIN = .7f
        private const val SCALE_MAX = 1.4f
        private const val COLOR_MODE_DEFAULT = 0
        private const val COLOR_MODE_BLUR = 1
        private const val COLOR_MODE_SOLID_BLACK = 2

        // DynamicIslandCutoutSpec: the hole that is assumed without a camera, and where the
        // middle of the island is then
        private const val DEFAULT_HOLE_SIZE = 20f
        private const val DEFAULT_CENTER_Y = 24.5f

        private const val POPUP_PADDING = 8f
        private const val CARD_CORNER = 28f
        private const val CARD_HEIGHT = 180f

        // LiquidGlass.rimShader
        private val RIM_COLORS = intArrayOf(0xE6FFFFFF.toInt(), 0x0FFFFFFF, 0x05FFFFFF, 0x0AFFFFFF,
            0x66FFFFFF)
        private val RIM_STOPS = floatArrayOf(0f, .18f, .5f, .82f, 1f)

        // The sample art, and what SystemUI derives from its colors
        private const val ART_START = 0xFFA855F7.toInt()
        private const val ART_END = 0xFFC026D3.toInt()
        private const val ART_TINT = 0x1AA037CC
        private val GLOW_TONES = intArrayOf(0xC86AED, 0xFF51E0, 0x7A56EB)
        private val GLOW_X = floatArrayOf(.16f, .52f, .86f)
        private val GLOW_Y = floatArrayOf(.95f, .89f, .89f)
        private val GLOW_WIDTH = floatArrayOf(.41f, .41f, .34f)
        private val GLOW_HEIGHT = floatArrayOf(.38f, .335f, .3f)
        private val GLOW_ALPHA = intArrayOf(233, 140, 215)

        private const val GLOW_PAUSE_MS = 1200L
        private const val VOICE_MS = 1800L
        /** How far each bar grows to either side, in 26ths of the slot. */
        private val VOICE_REACH = floatArrayOf(3f, 6f, 7f, 6f, 6.5f, 4f)

        private const val CAPSULE_ZOOM = 1.5f
        private const val MAX_WINDOW_PART = .38f
        private const val MAX_WINDOW_PART_LANDSCAPE = .24f
        private const val MIN_HEIGHT = 136f
    }
}
