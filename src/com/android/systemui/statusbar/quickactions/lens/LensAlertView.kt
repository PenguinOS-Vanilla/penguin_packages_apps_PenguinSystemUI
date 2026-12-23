/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.android.systemui.statusbar.quickactions.popups.shared.model.PopupActionModel
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class LensAlert(
    val id: String,
    val icon: Drawable?,
    val title: String,
    val source: String,
    val text: String,
    val actions: List<PopupActionModel>,
    val onOpen: (() -> Unit)?,
)

/** A heads-up that drips out of the lens as a card, or hangs from it on a thread. */
class LensAlertView(
    context: Context,
    private val scope: CoroutineScope,
    private val onGone: () -> Unit,
) : FrameLayout(context), SensorEventListener {

    private enum class State { Idle, Card, Hanging, Leaving }

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val ink = LensInk()
    private lateinit var origin: LensOrigin
    private var state = State.Idle
    private var expanded = false
    private var alert: LensAlert? = null
    private var script: Job? = null
    private var timeout: Job? = null

    private val holeRadius = LensSpring(0f, 200f, 22f)
    private val dropY = LensSpring(0f)
    private val dropRadius = LensSpring(0f)
    private val cardY = LensSpring(0f, 150f, 17f)
    private val cardWidth = LensSpring(0f, 150f, 18f)
    private val cardHeight = LensSpring(0f, 150f, 18f)
    private val content = LensSpring(0f, 300f, 30f)
    private val beadX = LensSpring(0f, 90f, 7f)
    private val beadY = LensSpring(0f, 140f, 11f)
    private val beadScale = LensSpring(0f, 260f, 20f)
    private val springs =
        listOf(
            holeRadius, dropY, dropRadius, cardY, cardWidth, cardHeight, content, beadX, beadY,
            beadScale,
        )

    private val card = RectF()
    private val thread = Path()
    private val rim =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(0.6f)
        }
    private val beadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val threadPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

    private val icon = roundedImage(dp(11f))
    private val title = text(14f, Color.WHITE, bold = true)
    private val source = text(12f, 0xFF9AA0AE.toInt())
    private val line = text(13.5f, 0xFFCFD3DC.toInt())
    private val message = text(14f, 0xFFD7DAE2.toInt(), lines = 6)
    private val actions = LinearLayout(context)
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val beadIcon = roundedImage(dp(15f))

    private val sensors = context.getSystemService(SensorManager::class.java)
    private var tilt = 0f

    private var frames = false
    private var lastFrame = 0L
    private val frame =
        object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                if (!frames) return
                val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
                lastFrame = now
                step(seconds, now / 1e9f)
                if (state == State.Hanging || springs.any { !it.settled }) {
                    Choreographer.getInstance().postFrameCallback(this)
                } else {
                    frames = false
                }
            }
        }

    private val touchable =
        ViewTreeObserver.OnComputeInternalInsetsListener { info ->
            info.setTouchableInsets(ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION)
            val area = Rect()
            when (state) {
                State.Card -> card.roundOut(area)
                State.Hanging -> {
                    val reach = dp(30f)
                    area.set(
                        (beadX.value - reach).toInt(),
                        (beadY.value - reach).toInt(),
                        (beadX.value + reach).toInt(),
                        (beadY.value + reach).toInt(),
                    )
                }
                else -> {}
            }
            info.touchableRegion.set(Region(area))
        }

    init {
        setWillNotDraw(false)
        val names =
            LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(title, LinearLayout.LayoutParams(WRAP, WRAP).apply { weight = 0f })
                addView(
                    source,
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(6f).toInt() },
                )
            }
        title.maxWidth = dp(190f).toInt()
        val texts =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(names, LinearLayout.LayoutParams(MATCH, WRAP))
                addView(line, LinearLayout.LayoutParams(MATCH, WRAP))
            }
        val row =
            LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(14f).toInt(), 0, dp(14f).toInt(), 0)
                addView(icon, LinearLayout.LayoutParams(dp(38f).toInt(), dp(38f).toInt()))
                addView(
                    texts,
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12f).toInt() },
                )
            }
        body.addView(row, LinearLayout.LayoutParams(MATCH, dp(CARD_HEIGHT).toInt()))
        body.addView(
            message,
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                marginStart = dp(16f).toInt()
                marginEnd = dp(16f).toInt()
            },
        )
        body.addView(
            actions,
            LinearLayout.LayoutParams(MATCH, dp(36f).toInt()).apply {
                setMargins(dp(14f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(14f).toInt())
            },
        )
        addView(body, LayoutParams(cardWidthPx(), WRAP))
        addView(beadIcon, LayoutParams(dp(30f).toInt(), dp(30f).toInt()))
        body.alpha = 0f
        beadIcon.alpha = 0f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnComputeInternalInsetsListener(touchable)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnComputeInternalInsetsListener(touchable)
        sensors?.unregisterListener(this)
        script?.cancel()
        timeout?.cancel()
        frames = false
        super.onDetachedFromWindow()
    }

    fun show(alert: LensAlert, cord: Boolean) {
        val updating = this.alert?.id == alert.id && (state == State.Card || state == State.Hanging)
        bind(alert)
        if (updating) {
            if (state == State.Card && !expanded) closeAfter(CARD_MILLIS)
            return
        }
        if (state == State.Card) {
            closeAfter(CARD_MILLIS)
            return
        }
        script?.cancel()
        timeout?.cancel()
        sensors?.unregisterListener(this)
        origin = lensOrigin()
        holeRadius.snapTo(if (origin.virtual) 0f else origin.radius)
        dropY.snapTo(origin.y)
        dropRadius.snapTo(if (origin.virtual) 0f else origin.radius * 0.9f)
        cardY.snapTo(origin.y)
        cardWidth.snapTo(0f)
        cardHeight.snapTo(0f)
        content.snapTo(0f)
        beadScale.snapTo(0f)
        if (cord) hang() else drip()
    }

    fun dismiss() {
        when (state) {
            State.Card -> retract()
            State.Hanging -> absorb()
            else -> {}
        }
    }

    private fun drip() {
        state = State.Card
        expanded = false
        run {
            val r = origin.radius
            if (origin.virtual) {
                holeRadius.target = r
                delay(180)
                dropRadius.snapTo(r * 0.9f)
            }
            dropY.target = origin.y + r * 2.6f
            dropRadius.target = r * 1.3f
            wake()
            delay(420)
            pour(r * 2.4f, dropY.value - r * 1.2f, dp(CARD_HEIGHT))
            dropY.target = restY() + dp(CARD_HEIGHT) / 2f
            dropRadius.target = r
            if (origin.virtual) holeRadius.target = 0f
            wake()
            delay(260)
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            content.target = 1f
            wake()
            announce()
            closeAfter(CARD_MILLIS)
        }
    }

    private fun pour(size: Float, top: Float, height: Float) {
        cardWidth.snapTo(size)
        cardHeight.snapTo(size)
        cardY.snapTo(top)
        cardWidth.target = cardWidthPx().toFloat()
        cardHeight.target = height
        cardY.target = restY()
    }

    private fun retract() {
        timeout?.cancel()
        state = State.Leaving
        run {
            val r = origin.radius
            content.target = 0f
            wake()
            delay(160)
            if (origin.virtual) holeRadius.target = r
            cardWidth.target = r * 2.4f
            cardHeight.target = r * 2.4f
            cardY.target = origin.y + r * 0.6f
            dropY.target = origin.y + r * 1.6f
            dropRadius.target = r * 1.1f
            wake()
            delay(380)
            cardY.target = origin.y - r * 1.2f
            cardWidth.target = 0f
            cardHeight.target = 0f
            dropY.target = origin.y
            dropRadius.target = if (origin.virtual) 0f else r * 0.9f
            if (origin.virtual) {
                delay(220)
                holeRadius.target = 0f
            }
            wake()
            delay(450)
            gone()
        }
    }

    private fun hang() {
        state = State.Hanging
        expanded = false
        dropRadius.snapTo(0f)
        beadX.snapTo(origin.x)
        beadY.snapTo(origin.y)
        beadY.target = hangY()
        beadScale.target = 1f
        tilt = 0f
        sensors
            ?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        wake()
        announce()
        timeout?.cancel()
        timeout =
            scope.launch {
                delay(CORD_MILLIS)
                if (state == State.Hanging) absorb()
            }
    }

    private fun absorb() {
        timeout?.cancel()
        sensors?.unregisterListener(this)
        state = State.Leaving
        run {
            beadX.target = origin.x
            beadY.target = origin.y
            beadScale.target = 0.1f
            wake()
            delay(420)
            gone()
        }
    }

    private fun openFromCord() {
        sensors?.unregisterListener(this)
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        pour(dp(BEAD_RADIUS) * 2f, beadY.value - dp(BEAD_RADIUS), dp(CARD_HEIGHT))
        beadScale.target = 0f
        state = State.Card
        content.target = 1f
        expand()
    }

    private fun expand() {
        expanded = true
        line.visibility = View.GONE
        message.visibility = if (message.text.isNullOrBlank()) View.GONE else View.VISIBLE
        actions.visibility = if (actions.childCount > 0) View.VISIBLE else View.GONE
        body.measure(
            MeasureSpec.makeMeasureSpec(cardWidthPx(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val bottom = if (actions.visibility == View.GONE) dp(16f) else 0f
        cardHeight.target = body.measuredHeight + bottom
        cardY.target = restY()
        wake()
        closeAfter(OPEN_MILLIS)
    }

    private fun gone() {
        state = State.Idle
        alert = null
        onGone()
    }

    private fun bind(alert: LensAlert) {
        this.alert = alert
        icon.setImageDrawable(alert.icon)
        beadIcon.setImageDrawable(alert.icon?.constantState?.newDrawable(resources) ?: alert.icon)
        title.text = alert.title
        source.text = alert.source
        line.text = alert.text.replace('\n', ' ')
        message.text = alert.text
        actions.removeAllViews()
        alert.actions.take(3).forEachIndexed { index, action ->
            actions.addView(
                text(13f, Color.WHITE).apply {
                    text = action.label
                    gravity = Gravity.CENTER
                    setPadding(dp(8f).toInt(), 0, dp(8f).toInt(), 0)
                    background =
                        GradientDrawable().apply {
                            cornerRadius = dp(18f)
                            setColor(0xFF23252D.toInt())
                        }
                    setOnClickListener {
                        action.onClick()
                        dismiss()
                    }
                },
                LinearLayout.LayoutParams(0, MATCH, 1f).apply {
                    if (index > 0) marginStart = dp(8f).toInt()
                },
            )
        }
        if (expanded) {
            expand()
        } else {
            line.visibility = if (alert.text.isBlank()) View.GONE else View.VISIBLE
            message.visibility = View.GONE
            actions.visibility = View.GONE
        }
    }

    private fun announce() {
        val alert = alert ?: return
        contentDescription = "${alert.source}: ${alert.title}. ${alert.text}"
        announceForAccessibility(contentDescription)
    }

    private fun closeAfter(millis: Long) {
        timeout?.cancel()
        timeout =
            scope.launch {
                delay(millis)
                if (state == State.Card) retract()
            }
    }

    private fun run(block: suspend () -> Unit) {
        script?.cancel()
        script = scope.launch { block() }
    }

    private fun restY() =
        if (origin.virtual) dp(30f) else origin.y + origin.radius + dp(19f)

    private fun hangY() = origin.y.coerceAtLeast(0f) + dp(98f)

    private fun cardWidthPx(): Int {
        val screen = resources.configuration.windowConfiguration.maxBounds.width()
        return minOf(screen - dp(24f), dp(400f)).toInt()
    }

    private fun wake() {
        if (!ValueAnimator.areAnimatorsEnabled()) springs.forEach { it.snapTo(it.target) }
        if (frames) return
        frames = true
        lastFrame = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun step(seconds: Float, now: Float) {
        if (state == State.Hanging && !dragging) {
            val length = beadY.value - origin.y
            beadX.target = origin.x + length * tilt + dp(5f) * sin(now * 1.25f)
        }
        repeat(STEPS) { springs.forEach { it.step(seconds / STEPS) } }
        place()
        invalidate()
    }

    private fun place() {
        val width = cardWidth.value.coerceAtLeast(0f)
        val height = cardHeight.value.coerceAtLeast(0f)
        card.set(
            origin.x - width / 2f,
            cardY.value,
            origin.x + width / 2f,
            cardY.value + height,
        )
        val shown = content.value.coerceIn(0f, 1f)
        body.alpha = shown
        body.translationX = card.left
        body.translationY = card.top
        body.clipBounds = Rect(0, 0, width.toInt(), height.toInt())
        val scale = beadScale.value.coerceAtLeast(0f)
        beadIcon.alpha = ((scale - 0.2f) / 0.5f).coerceIn(0f, 1f)
        beadIcon.scaleX = scale
        beadIcon.scaleY = scale
        beadIcon.translationX = beadX.value - dp(15f)
        beadIcon.translationY = beadY.value - dp(15f)
    }

    override fun onDraw(canvas: Canvas) {
        if (state == State.Idle) return
        val corner = minOf(card.height() / 2f, dp(26f))
        drawThread(canvas)
        ink.draw(
            canvas,
            origin,
            holeRadius.value,
            dropY.value,
            dropRadius.value,
            card,
            corner,
        )
        rim.color = Color.argb((content.value.coerceIn(0f, 1f) * 28).toInt(), 255, 255, 255)
        canvas.drawRoundRect(card, corner, corner, rim)
        val radius = dp(BEAD_RADIUS) * beadScale.value.coerceAtLeast(0f)
        if (radius > 1f) {
            canvas.drawCircle(beadX.value, beadY.value, radius, beadPaint)
            rim.color = Color.argb(36, 255, 255, 255)
            canvas.drawCircle(beadX.value, beadY.value, radius, rim)
        }
    }

    private fun drawThread(canvas: Canvas) {
        if (state != State.Hanging) return
        val top = origin.y.coerceAtLeast(0f) + if (origin.virtual) 0f else origin.radius - dp(1f)
        val end = beadY.value - dp(BEAD_RADIUS)
        if (end - top < dp(3f)) return
        thread.reset()
        thread.moveTo(origin.x, top)
        thread.quadTo(
            origin.x + (beadX.value - origin.x) * 0.25f,
            (top + end) / 2f,
            beadX.value,
            end,
        )
        threadPaint.strokeWidth = dp(2.6f)
        threadPaint.color = 0x40000000
        canvas.drawPath(thread, threadPaint)
        threadPaint.strokeWidth = dp(1.3f)
        threadPaint.color = 0xCCFFFFFF.toInt()
        canvas.drawPath(thread, threadPaint)
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var pastOpen = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(event) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                return abs(event.y - downY) > slop
            }
        }
        return state == State.Hanging
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (state == State.Card && expanded) retract()
            return false
        }
        if (event.actionMasked != MotionEvent.ACTION_DOWN) velocity?.addMovement(event)
        when (state) {
            State.Hanging -> pullCord(event)
            State.Card -> dragCard(event)
            else -> return false
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    private fun flingDp(): Float {
        velocity?.computeCurrentVelocity(1000)
        return (velocity?.yVelocity ?: 0f) / density
    }

    private fun pullCord(event: MotionEvent) {
        val open = origin.y + dp(OPEN_PULL)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                pastOpen = false
                timeout?.cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                beadX.snapTo(event.x)
                beadY.snapTo(event.y.coerceAtLeast(origin.y + dp(20f)))
                if ((event.y > open) != pastOpen) {
                    pastOpen = !pastOpen
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                val fling = flingDp()
                val tapped = abs(event.x - downX) < slop && abs(event.y - downY) < slop
                when {
                    fling < -600f || beadY.value < origin.y + dp(40f) -> absorb()
                    tapped || beadY.value > open || fling > 900f -> openFromCord()
                    else -> {
                        beadX.target = origin.x
                        beadY.target = hangY()
                        timeout =
                            scope.launch {
                                delay(CORD_MILLIS)
                                if (state == State.Hanging) absorb()
                            }
                    }
                }
            }
        }
    }

    private fun dragCard(event: MotionEvent) {
        val moved = event.y - downY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> timeout?.cancel()
            MotionEvent.ACTION_MOVE -> {
                cardY.target = restY() + if (moved < 0) moved else moved * 0.25f
                wake()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val fling = flingDp()
                cardY.target = restY()
                wake()
                when {
                    moved < -dp(24f) || (moved < -slop && fling < -400f) -> retract()
                    moved > dp(24f) && !expanded -> {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        expand()
                    }
                    abs(moved) < slop && abs(event.x - downX) < slop &&
                        event.actionMasked == MotionEvent.ACTION_UP -> {
                        val open = alert?.onOpen
                        if (open != null) {
                            open()
                            retract()
                        } else {
                            expand()
                        }
                    }
                    else -> closeAfter(if (expanded) OPEN_MILLIS else CARD_MILLIS)
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val down = event.values[1]
        val lean = if (down > 2f) (-event.values[0] / down).coerceIn(-0.7f, 0.7f) else 0f
        tilt += (lean - tilt) * 0.25f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun text(size: Float, color: Int, bold: Boolean = false, lines: Int = 1) =
        TextView(context).apply {
            textSize = size
            setTextColor(color)
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
            typeface =
                Typeface.create("google-sans-text", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
            setPadding(0, dp(1.5f).toInt(), 0, dp(1.5f).toInt())
        }

    private fun roundedImage(radius: Float) =
        ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
        }

    private companion object {
        const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
        const val STEPS = 4
        const val CARD_HEIGHT = 70f
        const val BEAD_RADIUS = 23f
        const val OPEN_PULL = 210f
        const val CARD_MILLIS = 4_500L
        const val OPEN_MILLIS = 8_000L
        const val CORD_MILLIS = 12_000L
    }
}
