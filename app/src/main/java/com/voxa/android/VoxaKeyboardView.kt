package com.voxa.android

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full QWERTY keyboard in the Voxa look: near-black, hot pink, with the mic
 * sitting right in the bottom row.
 */
class VoxaKeyboardView(context: Context) : LinearLayout(context) {

    interface Listener {
        fun onKeyText(text: String)
        fun onBackspace(down: Boolean)
        fun onEnter()
        fun onSwitchKeyboard()
        fun onOpenSettings()
        fun onMic(view: View, e: MotionEvent): Boolean
    }

    var listener: Listener? = null

    private enum class Layer { LETTERS, SYM1, SYM2 }
    private enum class Shift { OFF, ONCE, LOCK }

    private var layer = Layer.LETTERS
    private var shift = Shift.OFF
    private var lastShiftTap = 0L
    private var compact = false
    private var recordingNow = false

    private val letterKeys = mutableListOf<TextView>()
    private var shiftKey: TextView? = null

    private val keysHost = LinearLayout(context)
    private val statusText = TextView(context)
    private val wave = WaveView(context)

    private lateinit var micCell: FrameLayout
    private lateinit var micBtn: FrameLayout
    private lateinit var micIcon: ImageView
    private lateinit var ring: View
    private lateinit var pulse: ObjectAnimator

    init {
        orientation = VERTICAL
        setBackgroundColor(BG)
        clipChildren = false
        clipToPadding = false

        addView(buildStrip())
        addView(View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#99ff2e93"), Color.TRANSPARENT)
            )
            layoutParams = LayoutParams(MATCH, dp(1))
        })

        keysHost.orientation = VERTICAL
        keysHost.clipChildren = false
        keysHost.clipToPadding = false
        keysHost.setPadding(dp(4), dp(4), dp(4), dp(8))
        addView(keysHost, LayoutParams(MATCH, WRAP))

        buildMic()
        build()
    }

    // ------------------------------------------------------------ public api

    fun setStatus(text: String) {
        statusText.text = text
    }

    fun setRecording(on: Boolean) {
        recordingNow = on
        micBtn.background = oval(if (on) Color.WHITE else PINK)
        micIcon.setColorFilter(if (on) PINK else Color.WHITE, PorterDuff.Mode.SRC_IN)
        wave.visibility = if (on) VISIBLE else GONE
        if (on) {
            wave.clear()
            ring.visibility = VISIBLE
            pulse.start()
        } else {
            pulse.cancel()
            ring.alpha = 0f
            ring.scaleX = 1f
            ring.scaleY = 1f
            ring.visibility = INVISIBLE
        }
    }

    fun pushLevel(level: Float) = wave.push(level)

    /** Mic-only layout (true) or full keyboard (false). Ignored while recording. */
    fun setCompact(on: Boolean) {
        if (compact == on || recordingNow) return
        compact = on
        buildMic()
        build()
    }

    /** Called when a new text field gets focus. */
    fun resetLayer(numeric: Boolean) {
        val target = if (numeric) Layer.SYM1 else Layer.LETTERS
        shift = Shift.OFF
        if (layer != target) {
            layer = target
            build()
        } else {
            applyCase()
        }
    }

    /** Auto-capitalize at the start of sentences. */
    fun setAutoShift(cap: Boolean) {
        if (shift == Shift.LOCK) return
        val next = if (cap) Shift.ONCE else Shift.OFF
        if (next != shift) {
            shift = next
            applyCase()
        }
    }

    // ---------------------------------------------------------------- strip

    private fun buildStrip(): View {
        val strip = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(4), 0)
            setBackgroundResource(R.drawable.strip_bg)
            layoutParams = LayoutParams(MATCH, dp(44))
        }

        strip.addView(ImageView(context).apply {
            setImageResource(R.drawable.brand)
            layoutParams = LayoutParams(dp(22), dp(22))
        })

        statusText.apply {
            text = "Hold the mic to talk"
            setTextColor(Color.parseColor("#e0cfd9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(10) }
        }
        strip.addView(statusText)

        wave.apply {
            visibility = GONE
            layoutParams = LayoutParams(dp(120), dp(24)).apply { rightMargin = dp(4) }
        }
        strip.addView(wave)

        strip.addView(TextView(context).apply {
            text = "⚙"
            gravity = Gravity.CENTER
            setTextColor(MUTE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            layoutParams = LayoutParams(dp(44), MATCH)
            setOnClickListener { listener?.onOpenSettings() }
        })
        return strip
    }

    // ------------------------------------------------------------------ mic

    private fun buildMic() {
        if (this::pulse.isInitialized) pulse.cancel()

        val btn = dp(if (compact) 84 else 46)
        val halo = btn + dp(if (compact) 20 else 10)
        val glyph = (btn * 0.56f).toInt()

        micCell = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setOnTouchListener { v, e -> listener?.onMic(v, e) ?: false }
        }

        // static halo, like the soft ring around the Talk button in the app
        micCell.addView(View(context).apply {
            background = oval(Color.parseColor("#2eff2e93"))
            layoutParams = FrameLayout.LayoutParams(halo, halo, Gravity.CENTER)
        })

        ring = View(context).apply {
            background = oval(Color.parseColor("#66ff2e93"))
            layoutParams = FrameLayout.LayoutParams(btn, btn, Gravity.CENTER)
            alpha = 0f
            visibility = INVISIBLE
        }
        micCell.addView(ring)

        micBtn = FrameLayout(context).apply {
            background = oval(PINK)
            layoutParams = FrameLayout.LayoutParams(btn, btn, Gravity.CENTER)
        }
        micIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_wave)
            setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            layoutParams = FrameLayout.LayoutParams(glyph, glyph, Gravity.CENTER)
        }
        micBtn.addView(micIcon)
        micCell.addView(micBtn)

        pulse = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.5f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.5f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.7f, 0f)
        ).apply {
            duration = 1100
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        }
    }

    // ----------------------------------------------------------------- keys

    private fun build() {
        (micCell.parent as? ViewGroup)?.removeView(micCell)
        keysHost.removeAllViews()
        letterKeys.clear()
        shiftKey = null

        if (compact) buildCompact() else buildFull()
        applyCase()
    }

    private fun buildCompact() {
        micCell.layoutParams = LayoutParams(MATCH, dp(124))
        keysHost.addView(micCell)
        row(
            50,
            listOf(
                makeKey("🌐", 1f, FN, textSp = 16f, onUp = { listener?.onSwitchKeyboard() }),
                backspaceKey(1f),
                enterKey(1f)
            )
        )
    }

    private fun buildFull() {
        when (layer) {
            Layer.LETTERS -> {
                row(48, "qwertyuiop".map { letter(it) })
                row(48, listOf<View>(spacer(0.5f)) + "asdfghjkl".map { letter(it) } + spacer(0.5f))
                row(48, listOf<View>(shiftKey()) + "zxcvbnm".map { letter(it) } + backspaceKey())
                bottomRow("?123", Layer.SYM1, ".")
            }
            Layer.SYM1 -> {
                row(48, "1234567890".map { symbol(it) })
                row(48, "@#$%&-+()/".map { symbol(it) })
                row(48, listOf<View>(layerKey("=\\<", Layer.SYM2)) + "*\"':;!?".map { symbol(it) } + backspaceKey())
                bottomRow("ABC", Layer.LETTERS, ",")
            }
            Layer.SYM2 -> {
                row(48, "[]{}#%^*+=".map { symbol(it) })
                row(48, "_\\|~<>€£¥•".map { symbol(it) })
                row(48, listOf<View>(layerKey("123", Layer.SYM1)) + ".,?!'\"…".map { symbol(it) } + backspaceKey())
                bottomRow("ABC", Layer.LETTERS, ",")
            }
        }
    }

    private fun bottomRow(layerLabel: String, target: Layer, punct: String) {
        micCell.layoutParams = LayoutParams(0, MATCH, 1.6f)
        row(
            56,
            listOf(
                layerKey(layerLabel, target, 1.4f),
                makeKey("🌐", 1f, FN, textSp = 16f, onUp = { listener?.onSwitchKeyboard() }),
                micCell,
                makeKey("Voxa", 3.1f, KEY, textColor = MUTE, textSp = 13f, onUp = { listener?.onKeyText(" ") }),
                makeKey(punct, 1f, KEY, onUp = { listener?.onKeyText(punct) }),
                enterKey(1.4f)
            )
        )
    }

    private fun letter(c: Char): TextView {
        val key = makeKey(c.toString(), 1f, KEY, onUp = { typeChar(it.text.toString()) })
        key.tag = c.toString()
        letterKeys.add(key)
        return key
    }

    private fun symbol(c: Char) =
        makeKey(c.toString(), 1f, KEY, onUp = { listener?.onKeyText(it.text.toString()) })

    private fun layerKey(label: String, target: Layer, weight: Float = 1.5f) =
        makeKey(label, weight, FN, textSp = 14f, onUp = {
            layer = target
            build()
        })

    private fun enterKey(weight: Float) =
        makeKey("⏎", weight, PINK_DARK, textColor = PINK, textSp = 20f, onUp = { listener?.onEnter() })

    private fun backspaceKey(weight: Float = 1.5f) = makeKey(
        "⌫", weight, FN, textSp = 18f,
        onDown = { listener?.onBackspace(true) },
        onEnd = { listener?.onBackspace(false) }
    )

    private fun shiftKey(): TextView {
        val key = makeKey("⇧", 1.5f, FN, textSp = 20f, onUp = {
            val now = SystemClock.uptimeMillis()
            shift = when {
                shift == Shift.LOCK -> Shift.OFF
                now - lastShiftTap < 350 -> Shift.LOCK
                shift == Shift.ONCE -> Shift.OFF
                else -> Shift.ONCE
            }
            lastShiftTap = now
            applyCase()
        })
        shiftKey = key
        return key
    }

    private fun typeChar(s: String) {
        listener?.onKeyText(s)
        if (shift == Shift.ONCE) {
            shift = Shift.OFF
            applyCase()
        }
    }

    private fun applyCase() {
        for (k in letterKeys) {
            val base = k.tag as String
            k.text = if (shift == Shift.OFF) base else base.uppercase()
        }
        shiftKey?.let { k ->
            when (shift) {
                Shift.OFF -> {
                    k.background = keyBg(FN)
                    k.setTextColor(INK)
                }
                Shift.ONCE -> {
                    k.background = keyBg(PINK_DARK)
                    k.setTextColor(PINK)
                }
                Shift.LOCK -> {
                    k.background = keyBg(PINK)
                    k.setTextColor(Color.WHITE)
                }
            }
        }
    }

    // -------------------------------------------------------------- helpers

    private fun makeKey(
        label: String,
        weight: Float,
        fill: Int,
        textColor: Int = INK,
        textSp: Float = 20f,
        onDown: (() -> Unit)? = null,
        onUp: ((TextView) -> Unit)? = null,
        onEnd: (() -> Unit)? = null
    ): TextView {
        val key = TextView(context)
        key.text = label
        key.gravity = Gravity.CENTER
        key.setTextColor(textColor)
        key.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
        key.background = keyBg(fill)
        key.layoutParams = LayoutParams(0, MATCH, weight).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }
        key.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onDown?.invoke()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (e.x < 0 || e.y < 0 || e.x > v.width || e.y > v.height) v.isPressed = false
                }
                MotionEvent.ACTION_UP -> {
                    val fire = v.isPressed
                    v.isPressed = false
                    if (fire) onUp?.invoke(key)
                    onEnd?.invoke()
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    onEnd?.invoke()
                }
            }
            true
        }
        return key
    }

    private fun row(heightDp: Int, views: List<View>) {
        val r = LinearLayout(context).apply {
            orientation = HORIZONTAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LayoutParams(MATCH, dp(heightDp))
        }
        views.forEach { r.addView(it) }
        keysHost.addView(r)
    }

    private fun spacer(weight: Float) = View(context).apply { layoutParams = LayoutParams(0, MATCH, weight) }

    private fun keyBg(fill: Int): StateListDrawable {
        val pressed = if (fill == PINK) Color.parseColor("#d91e7a") else Color.parseColor("#4a1d38")
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), keyFace(pressed, 1))
            addState(intArrayOf(), keyFace(fill, 3))
        }
    }

    /** A key with a darker lip along the bottom edge, like the Talk button's inset shadow. */
    private fun keyFace(fill: Int, lipDp: Int): LayerDrawable {
        val lip = round(darken(fill))
        val face = round(fill)
        return LayerDrawable(arrayOf(lip, face)).apply { setLayerInset(1, 0, 0, 0, dp(lipDp)) }
    }

    private fun darken(c: Int) = Color.rgb(
        (Color.red(c) * 0.5f).toInt(),
        (Color.green(c) * 0.5f).toInt(),
        (Color.blue(c) * 0.5f).toInt()
    )

    private fun round(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(10).toFloat()
    }

    private fun oval(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        private val BG = Color.parseColor("#0b0a0b")
        private val KEY = Color.parseColor("#1f181f")
        private val FN = Color.parseColor("#151115")
        private val INK = Color.parseColor("#f7f2f5")
        private val MUTE = Color.parseColor("#a899a2")
        private val PINK = Color.parseColor("#ff2e93")
        private val PINK_DARK = Color.parseColor("#2b1424")
    }
}
