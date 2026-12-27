package com.muzrc.sempoamy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import com.muzrc.sempoamy.R
import com.muzrc.sempoamy.model.AbacusModel
import com.muzrc.sempoamy.model.AbacusType
import kotlin.math.abs
import kotlin.math.min

class AbacusView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface OnValueChangeListener {
        fun onValueChanged(totalValue: Long)
    }

    val model = AbacusModel()
    var onValueChangeListener: OnValueChangeListener? = null
    var hapticsEnabled: Boolean = true

    private var placeLabels: List<String> = emptyList()

    // Smooth animation state: animated progress (0f = inactive, 1f = active) per bead
    private val heavenAnim = Array(5) { FloatArray(2) }
    private val earthAnim = Array(5) { FloatArray(5) }
    private var isAnimating = false

    // Geometry cache
    private val frameRect = RectF()
    private val innerRect = RectF()
    private val beamRect = RectF()
    private val tempRect = RectF()
    private val beadPath = Path()

    private var colSpacing = 0f
    private var firstRodX = 0f
    private var heavenTopY = 0f
    private var heavenBottomY = 0f
    private var earthTopY = 0f
    private var earthBottomY = 0f
    private var beadWidth = 0f
    private var beadHeight = 0f
    private var topHeaderHeight = 0f
    private var bottomLabelHeight = 0f

    // Touch tracking
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var activeCol = -1
    private var activeIsHeaven = false
    private var activeBeadIndex = -1
    private var downY = 0f
    private var dragHandled = false

    // Colors
    private val colorFrameOuter = ContextCompat.getColor(context, R.color.abacus_frame_outer)
    private val colorFrameInner = ContextCompat.getColor(context, R.color.abacus_frame_inner)
    private val colorFrameBorder = ContextCompat.getColor(context, R.color.abacus_frame_border)
    private val colorRod = ContextCompat.getColor(context, R.color.abacus_rod)
    private val colorRodHighlight = ContextCompat.getColor(context, R.color.abacus_rod_highlight)
    private val colorBeam = ContextCompat.getColor(context, R.color.abacus_beam)
    private val colorBeamBorder = ContextCompat.getColor(context, R.color.abacus_beam_border)
    private val colorDot = ContextCompat.getColor(context, R.color.abacus_dot)

    private val colorHeavenInTop = ContextCompat.getColor(context, R.color.bead_heaven_inactive_top)
    private val colorHeavenInBot = ContextCompat.getColor(context, R.color.bead_heaven_inactive_bot)
    private val colorHeavenActTop = ContextCompat.getColor(context, R.color.bead_heaven_active_top)
    private val colorHeavenActBot = ContextCompat.getColor(context, R.color.bead_heaven_active_bot)

    private val colorEarthInTop = ContextCompat.getColor(context, R.color.bead_earth_inactive_top)
    private val colorEarthInBot = ContextCompat.getColor(context, R.color.bead_earth_inactive_bot)
    private val colorEarthActTop = ContextCompat.getColor(context, R.color.bead_earth_active_top)
    private val colorEarthActBot = ContextCompat.getColor(context, R.color.bead_earth_active_bot)

    private val colorDigitPillBg = ContextCompat.getColor(context, R.color.bead_digit_pill_bg)
    private val colorDigitPillActBg = ContextCompat.getColor(context, R.color.bead_digit_pill_active_bg)
    private val colorDigitText = ContextCompat.getColor(context, R.color.bead_digit_text)
    private val colorDigitActText = ContextCompat.getColor(context, R.color.bead_digit_active_text)
    private val colorLabelText = ContextCompat.getColor(context, R.color.bead_label_text)

    // Paints
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val paintBead = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paintGloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x44FFFFFF
    }
    private val paintBeadShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x33000000
    }
    private val paintDigitText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val paintLabelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    init {
        isClickable = true
        isFocusable = true
        loadDefaultLabels()
        syncAnimImmediate()
    }

    private fun loadDefaultLabels() {
        placeLabels = if (model.rodCount == 5) {
            listOf(
                context.getString(R.string.place_ten_thousands),
                context.getString(R.string.place_thousands),
                context.getString(R.string.place_hundreds),
                context.getString(R.string.place_tens),
                context.getString(R.string.place_ones)
            )
        } else {
            listOf(
                context.getString(R.string.place_thousands),
                context.getString(R.string.place_hundreds),
                context.getString(R.string.place_tens),
                context.getString(R.string.place_ones)
            )
        }
    }

    fun setAbacusType(type: AbacusType) {
        model.switchType(type)
        computeGeometry(width, height)
        startAnimation()
        notifyValueChanged()
    }

    fun setRodCount(count: Int) {
        model.resizeRods(count)
        loadDefaultLabels()
        computeGeometry(width, height)
        syncAnimImmediate()
        invalidate()
        notifyValueChanged()
    }

    fun resetBeads() {
        model.reset()
        startAnimation()
        notifyValueChanged()
    }

    fun setNumericValue(value: Long) {
        model.setValue(value)
        startAnimation()
        notifyValueChanged()
    }

    private fun syncAnimImmediate() {
        for (c in 0 until model.rodCount) {
            val rod = model.getRod(c)
            for (i in 0 until 2) {
                heavenAnim[c][i] = if (i < rod.activeHeaven) 1f else 0f
            }
            for (i in 0 until 5) {
                earthAnim[c][i] = if (i < rod.activeEarth) 1f else 0f
            }
        }
    }

    private fun startAnimation() {
        isAnimating = true
        postInvalidateOnAnimation()
    }

    private fun notifyValueChanged() {
        onValueChangeListener?.onValueChanged(model.getTotalValue())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeGeometry(w, h)
    }

    private fun computeGeometry(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density

        topHeaderHeight = 32f * density
        bottomLabelHeight = 24f * density

        val horizPad = 12f * density
        val frameBorderThickness = 9f * density

        frameRect.set(
            horizPad,
            topHeaderHeight,
            w - horizPad,
            h - bottomLabelHeight
        )
        innerRect.set(
            frameRect.left + frameBorderThickness,
            frameRect.top + frameBorderThickness,
            frameRect.right - frameBorderThickness,
            frameRect.bottom - frameBorderThickness
        )

        val innerHeight = innerRect.height().coerceAtLeast(100f)
        val beamHeight = (12f * density).coerceAtMost(innerHeight * 0.08f)

        // Proportionally allocate upper deck vs lower deck depending on Soroban (1:4) vs Suanpan (2:5)
        val heavenRatio = if (model.abacusType == AbacusType.SUANPAN) 0.34f else 0.28f
        val beamTop = innerRect.top + (innerHeight - beamHeight) * heavenRatio
        beamRect.set(innerRect.left, beamTop, innerRect.right, beamTop + beamHeight)

        val deckPad = 4f * density
        heavenTopY = innerRect.top + deckPad
        heavenBottomY = beamRect.top - deckPad
        earthTopY = beamRect.bottom + deckPad
        earthBottomY = innerRect.bottom - deckPad

        val cols = model.rodCount
        colSpacing = innerRect.width() / cols
        firstRodX = innerRect.left + colSpacing * 0.5f

        val heavenSlots = model.abacusType.maxHeaven + 1.15f
        val earthSlots = model.abacusType.maxEarth + 1.15f

        val maxBeadHFromHeaven = (heavenBottomY - heavenTopY) / heavenSlots
        val maxBeadHFromEarth = (earthBottomY - earthTopY) / earthSlots
        beadHeight = min(maxBeadHFromHeaven, maxBeadHFromEarth).coerceAtLeast(14f * density)

        val maxBeadW = colSpacing * 0.64f
        beadWidth = min(maxBeadW, beadHeight * 2.05f).coerceAtLeast(28f * density)

        paintDigitText.textSize = (14f * density).coerceAtMost(topHeaderHeight * 0.55f)
        paintLabelText.textSize = (12f * density).coerceAtMost(bottomLabelHeight * 0.62f)
    }

    private fun getRodX(col: Int): Float = firstRodX + col * colSpacing

    private fun getHeavenBeadCenterY(col: Int, beadIndexFromBeam: Int, progress: Float): Float {
        val maxH = model.abacusType.maxHeaven
        val gap = beadHeight * 0.06f
        val activeY = heavenBottomY - beadHeight * 0.5f - beadIndexFromBeam * (beadHeight + gap)
        val inactiveY = heavenTopY + beadHeight * 0.5f + (maxH - 1 - beadIndexFromBeam) * (beadHeight + gap)
        return inactiveY + (activeY - inactiveY) * progress
    }

    private fun getEarthBeadCenterY(col: Int, beadIndexFromBeam: Int, progress: Float): Float {
        val maxE = model.abacusType.maxEarth
        val gap = beadHeight * 0.06f
        val activeY = earthTopY + beadHeight * 0.5f + beadIndexFromBeam * (beadHeight + gap)
        val inactiveY = earthBottomY - beadHeight * 0.5f - (maxE - 1 - beadIndexFromBeam) * (beadHeight + gap)
        return inactiveY + (activeY - inactiveY) * progress
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val density = resources.displayMetrics.density
        var stillAnimating = false

        // Advance bead animations
        for (c in 0 until model.rodCount) {
            val rod = model.getRod(c)
            for (i in 0 until model.abacusType.maxHeaven) {
                val target = if (i < rod.activeHeaven) 1f else 0f
                val diff = target - heavenAnim[c][i]
                if (abs(diff) > 0.01f) {
                    heavenAnim[c][i] += diff * 0.34f
                    stillAnimating = true
                } else {
                    heavenAnim[c][i] = target
                }
            }
            for (i in 0 until model.abacusType.maxEarth) {
                val target = if (i < rod.activeEarth) 1f else 0f
                val diff = target - earthAnim[c][i]
                if (abs(diff) > 0.01f) {
                    earthAnim[c][i] += diff * 0.34f
                    stillAnimating = true
                } else {
                    earthAnim[c][i] = target
                }
            }
        }
        isAnimating = stillAnimating

        // 1. Top Per-Rod Digit Readout Pills
        val pillW = (colSpacing * 0.42f).coerceIn(32f * density, 58f * density)
        val pillH = topHeaderHeight * 0.72f
        val pillCenterY = topHeaderHeight * 0.46f
        for (c in 0 until model.rodCount) {
            val rx = getRodX(c)
            val digitVal = model.getColumnValue(c)
            tempRect.set(rx - pillW * 0.5f, pillCenterY - pillH * 0.5f, rx + pillW * 0.5f, pillCenterY + pillH * 0.5f)
            paintFill.color = if (digitVal > 0) colorDigitPillActBg else colorDigitPillBg
            canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, paintFill)

            paintDigitText.color = if (digitVal > 0) colorDigitActText else colorDigitText
            val textY = pillCenterY - (paintDigitText.descent() + paintDigitText.ascent()) * 0.5f
            canvas.drawText(digitVal.toString(), rx, textY, paintDigitText)
        }

        // 2. Outer Frame & Inner Recessed Board
        val cornerR = 16f * density
        paintFill.color = colorFrameOuter
        canvas.drawRoundRect(frameRect, cornerR, cornerR, paintFill)

        paintStroke.color = colorFrameBorder
        paintStroke.strokeWidth = 2f * density
        canvas.drawRoundRect(frameRect, cornerR, cornerR, paintStroke)

        val innerCornerR = 10f * density
        paintFill.color = colorFrameInner
        canvas.drawRoundRect(innerRect, innerCornerR, innerCornerR, paintFill)

        // 3. Vertical Metallic Rods
        val rodHalfW = (3.2f * density)
        for (c in 0 until model.rodCount) {
            val rx = getRodX(c)
            paintFill.color = colorRod
            canvas.drawRect(rx - rodHalfW, innerRect.top, rx + rodHalfW, innerRect.bottom, paintFill)
            paintFill.color = colorRodHighlight
            canvas.drawRect(rx - rodHalfW * 0.45f, innerRect.top, rx, innerRect.bottom, paintFill)
        }

        // 4. Reckoning Beam + Unit Markers (Ones & Thousands)
        paintFill.color = colorBeam
        canvas.drawRect(beamRect, paintFill)
        paintStroke.color = colorBeamBorder
        paintStroke.strokeWidth = 1.5f * density
        canvas.drawLine(beamRect.left, beamRect.top, beamRect.right, beamRect.top, paintStroke)
        canvas.drawLine(beamRect.left, beamRect.bottom, beamRect.right, beamRect.bottom, paintStroke)

        val dotRadius = (3.2f * density).coerceAtMost(beamRect.height() * 0.3f)
        paintFill.color = colorDot
        for (c in 0 until model.rodCount) {
            val placeFromRight = (model.rodCount - 1) - c
            if (placeFromRight == 0 || placeFromRight == 3) {
                canvas.drawCircle(getRodX(c), beamRect.centerY(), dotRadius, paintFill)
            }
        }

        // 5. Beads (Heaven & Earth)
        for (c in 0 until model.rodCount) {
            val rx = getRodX(c)
            val rod = model.getRod(c)

            // Heaven beads
            for (i in 0 until model.abacusType.maxHeaven) {
                val progress = heavenAnim[c][i]
                val cy = getHeavenBeadCenterY(c, i, progress)
                val isActive = i < rod.activeHeaven
                drawBead(
                    canvas = canvas,
                    cx = rx,
                    cy = cy,
                    topColor = if (isActive) colorHeavenActTop else colorHeavenInTop,
                    botColor = if (isActive) colorHeavenActBot else colorHeavenInBot,
                    isActive = isActive
                )
            }

            // Earth beads
            for (i in 0 until model.abacusType.maxEarth) {
                val progress = earthAnim[c][i]
                val cy = getEarthBeadCenterY(c, i, progress)
                val isActive = i < rod.activeEarth
                drawBead(
                    canvas = canvas,
                    cx = rx,
                    cy = cy,
                    topColor = if (isActive) colorEarthActTop else colorEarthInTop,
                    botColor = if (isActive) colorEarthActBot else colorEarthInBot,
                    isActive = isActive
                )
            }
        }

        // 6. Bottom Place Value Labels
        val labelY = height - bottomLabelHeight * 0.25f
        paintLabelText.color = colorLabelText
        for (c in 0 until model.rodCount) {
            if (c < placeLabels.size) {
                canvas.drawText(placeLabels[c], getRodX(c), labelY, paintLabelText)
            }
        }

        if (isAnimating) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawBead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        topColor: Int,
        botColor: Int,
        isActive: Boolean
    ) {
        val halfW = beadWidth * 0.5f
        val halfH = beadHeight * 0.5f
        val density = resources.displayMetrics.density

        // Subtle drop shadow
        tempRect.set(cx - halfW + 1f * density, cy - halfH + 2.5f * density, cx + halfW + 1f * density, cy + halfH + 2.5f * density)
        canvas.drawOval(tempRect, paintBeadShadow)

        // Gradient fill
        paintBead.shader = LinearGradient(
            cx, cy - halfH,
            cx, cy + halfH,
            topColor,
            botColor,
            Shader.TileMode.CLAMP
        )

        if (model.abacusType == AbacusType.SOROBAN) {
            // Sleek faceted biconical Soroban bead shape
            val bevelX = halfW * 0.68f
            beadPath.reset()
            beadPath.moveTo(cx - halfW, cy)
            beadPath.lineTo(cx - bevelX, cy - halfH)
            beadPath.lineTo(cx + bevelX, cy - halfH)
            beadPath.lineTo(cx + halfW, cy)
            beadPath.lineTo(cx + bevelX, cy + halfH)
            beadPath.lineTo(cx - bevelX, cy + halfH)
            beadPath.close()
            canvas.drawPath(beadPath, paintBead)

            if (isActive) {
                paintStroke.color = 0x66FFFFFF
                paintStroke.strokeWidth = 1.4f * density
                canvas.drawPath(beadPath, paintStroke)
            }
        } else {
            // Classic plump rounded Suanpan bead shape
            tempRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            canvas.drawRoundRect(tempRect, halfH, halfH, paintBead)

            if (isActive) {
                paintStroke.color = 0x66FFFFFF
                paintStroke.strokeWidth = 1.4f * density
                canvas.drawRoundRect(tempRect, halfH, halfH, paintStroke)
            }
        }

        // Specular glossy highlight on top half of bead
        tempRect.set(
            cx - halfW * 0.52f,
            cy - halfH * 0.72f,
            cx + halfW * 0.52f,
            cy - halfH * 0.16f
        )
        canvas.drawOval(tempRect, paintGloss)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = hitTestBead(event.x, event.y)
                if (hit != null) {
                    activeCol = hit.first
                    activeIsHeaven = hit.second
                    activeBeadIndex = hit.third
                    downY = event.y
                    dragHandled = false
                    return true
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (activeCol < 0 || dragHandled) return true
                val dy = event.y - downY
                if (abs(dy) >= touchSlop) {
                    val changed = if (activeIsHeaven) {
                        // Drag down -> activate toward beam; drag up -> deactivate away from beam
                        if (dy > 0) {
                            model.setHeavenActive(activeCol, activeBeadIndex + 1)
                        } else {
                            model.setHeavenActive(activeCol, activeBeadIndex)
                        }
                    } else {
                        // Drag up -> activate toward beam; drag down -> deactivate away from beam
                        if (dy < 0) {
                            model.setEarthActive(activeCol, activeBeadIndex + 1)
                        } else {
                            model.setEarthActive(activeCol, activeBeadIndex)
                        }
                    }
                    dragHandled = true
                    if (changed) {
                        triggerBeadFeedback()
                        startAnimation()
                        notifyValueChanged()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (activeCol >= 0 && !dragHandled) {
                    val changed = if (activeIsHeaven) {
                        model.toggleHeavenBead(activeCol, activeBeadIndex)
                    } else {
                        model.toggleEarthBead(activeCol, activeBeadIndex)
                    }
                    if (changed) {
                        triggerBeadFeedback()
                        startAnimation()
                        notifyValueChanged()
                    }
                    performClick()
                }
                resetTouchState()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                resetTouchState()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun resetTouchState() {
        activeCol = -1
        activeBeadIndex = -1
        dragHandled = false
    }

    private fun triggerBeadFeedback() {
        if (hapticsEnabled) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun hitTestBead(x: Float, y: Float): Triple<Int, Boolean, Int>? {
        if (x < innerRect.left || x > innerRect.right) return null
        val col = ((x - innerRect.left) / colSpacing).toInt().coerceIn(0, model.rodCount - 1)
        val rodX = getRodX(col)
        if (abs(x - rodX) > colSpacing * 0.48f) return null

        val hitHalfH = beadHeight * 0.65f

        if (y in innerRect.top..beamRect.top) {
            var bestIdx = -1
            var bestDist = Float.MAX_VALUE
            for (i in 0 until model.abacusType.maxHeaven) {
                val cy = getHeavenBeadCenterY(col, i, heavenAnim[col][i])
                val dist = abs(y - cy)
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && bestDist <= hitHalfH * 1.6f) {
                return Triple(col, true, bestIdx)
            }
        } else if (y in beamRect.bottom..innerRect.bottom) {
            var bestIdx = -1
            var bestDist = Float.MAX_VALUE
            for (i in 0 until model.abacusType.maxEarth) {
                val cy = getEarthBeadCenterY(col, i, earthAnim[col][i])
                val dist = abs(y - cy)
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && bestDist <= hitHalfH * 1.6f) {
                return Triple(col, false, bestIdx)
            }
        }
        return null
    }
}
