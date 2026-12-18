package com.voxa.android

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var keyField: EditText
    private lateinit var langField: EditText
    private lateinit var dictField: EditText
    private lateinit var snippetField: EditText
    private lateinit var cleanSwitch: Switch
    private lateinit var enableBtn: TextView
    private lateinit var micBtn: TextView
    private lateinit var wordsView: TextView

    private val chips = mutableListOf<TextView>()
    private val modeTiles = mutableListOf<Pair<LinearLayout, Boolean>>()
    private val styles = listOf("neutral", "casual", "formal", "concise")
    private var styleIndex = 0
    private var heroPulse: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        setContentView(buildUi())
        loadValues()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        heroPulse?.start()
    }

    override fun onPause() {
        heroPulse?.cancel()
        saveValues()
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        refreshStatus()
    }

    // ------------------------------------------------------------------ ui

    private fun buildUi(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(24), dp(18), dp(44))

        root.addView(buildHero())

        // ---- setup
        val setup = section(root, "Get set up")
        enableBtn = stepRow(setup, 1, "Turn on the keyboard", "Enable Voxa in Android's keyboard list", false) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        micBtn = stepRow(setup, 2, "Allow the microphone", "So it can hear you", false) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        val pick = stepRow(setup, 3, "Switch to Voxa", "Pick it from the keyboard menu", true) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
        stylePill(pick, "Open", true)

        // ---- keyboard mode
        val mode = section(root, "Keyboard")
        val modeRow = LinearLayout(this)
        modeRow.orientation = LinearLayout.HORIZONTAL
        val full = modeTile("Full keyboard", "Letters, numbers and the mic", fullPreview(), true, true)
        val mic = modeTile("Mic only", "Just the mic, nothing else", micPreview(), false, false)
        modeRow.addView(full)
        modeRow.addView(mic)
        mode.addView(modeRow)
        mode.addView(caption("Takes effect the next time the keyboard opens.").apply { setPadding(0, dp(10), 0, 0) })

        // ---- key
        val keyCard = section(root, "Groq key")
        keyField = field(keyCard, "gsk_…", false)
        keyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyCard.addView(caption("Free at console.groq.com/keys. Audio goes to Groq only to be transcribed."))

        // ---- writing
        val writing = section(root, "Writing")
        writing.addView(label("Style"))
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8); bottomMargin = dp(8) }
        styles.forEachIndexed { i, s ->
            val chip = TextView(this)
            chip.text = s.replaceFirstChar { it.uppercase() }
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            chip.gravity = Gravity.CENTER
            chip.setPadding(0, dp(9), 0, dp(9))
            chip.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                if (i < styles.lastIndex) rightMargin = dp(8)
            }
            chip.setOnClickListener {
                styleIndex = i
                paintChips()
            }
            chips.add(chip)
            chipRow.addView(chip)
        }
        writing.addView(chipRow)

        cleanSwitch = Switch(this)
        cleanSwitch.text = "Auto clean-up"
        cleanSwitch.setTextColor(INK)
        cleanSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        cleanSwitch.thumbTintList = ColorStateList(states, intArrayOf(PINK, MUTE))
        cleanSwitch.trackTintList = ColorStateList(
            states,
            intArrayOf(Color.parseColor("#66ff2e93"), Color.parseColor("#33a899a2"))
        )
        cleanSwitch.setPadding(0, dp(8), 0, dp(4))
        writing.addView(cleanSwitch)
        writing.addView(caption("Removes fillers, fixes punctuation, handles \"2, actually 3\" and spoken lists."))

        writing.addView(label("Language").apply { setPadding(0, dp(14), 0, 0) })
        langField = field(writing, "auto-detect  (or en, es, fr…)", false)

        // ---- words
        val words = section(root, "Your words")
        words.addView(label("Dictionary"))
        dictField = field(words, "Names and terms, one per line", true)
        words.addView(label("Snippets").apply { setPadding(0, dp(10), 0, 0) })
        snippetField = field(words, "my email = me@example.com", true)

        // ---- try
        val tryCard = section(root, "Try it")
        field(tryCard, "Tap here, switch to Voxa, and talk", true)

        root.addView(caption("Changes save automatically.").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(BG)
        scroll.isFillViewport = true
        scroll.addView(root)
        return scroll
    }

    /** Big console-style panel, like the Talk panel in the desktop app. */
    private fun buildHero(): View {
        val hero = LinearLayout(this)
        hero.orientation = LinearLayout.HORIZONTAL
        hero.gravity = Gravity.CENTER_VERTICAL
        hero.setPadding(dp(20), dp(22), dp(20), dp(22))
        hero.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#3d1029"), Color.parseColor("#170b13"), BG)
        ).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), Color.parseColor("#4a1d38"))
        }

        val badge = FrameLayout(this)
        badge.clipChildren = false
        badge.layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))

        val halo = View(this)
        halo.background = oval(Color.parseColor("#2eff2e93"))
        halo.layoutParams = FrameLayout.LayoutParams(dp(88), dp(88), Gravity.CENTER)
        badge.addView(halo)

        val ring = View(this)
        ring.background = oval(Color.parseColor("#66ff2e93"))
        ring.layoutParams = FrameLayout.LayoutParams(dp(66), dp(66), Gravity.CENTER)
        badge.addView(ring)

        val core = FrameLayout(this)
        core.background = oval(PINK)
        core.layoutParams = FrameLayout.LayoutParams(dp(66), dp(66), Gravity.CENTER)
        val glyph = ImageView(this)
        glyph.setImageResource(R.drawable.ic_wave)
        glyph.setColorFilter(Color.WHITE)
        glyph.layoutParams = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER)
        core.addView(glyph)
        badge.addView(core)

        heroPulse = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.4f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.4f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.7f, 0f)
        ).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        }
        hero.addView(badge)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(16) }

        val title = TextView(this)
        title.text = "Voxa"
        title.setTextColor(INK)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        col.addView(title)

        val tagline = TextView(this)
        tagline.text = "Hold the mic. Speak. Let go."
        tagline.setTextColor(Color.parseColor("#e0cfd9"))
        tagline.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        col.addView(tagline)

        wordsView = TextView(this)
        wordsView.setTextColor(Color.parseColor("#e0cfd9"))
        wordsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        wordsView.setPadding(0, dp(14), 0, 0)
        col.addView(wordsView)

        hero.addView(col)
        return hero
    }

    private fun section(root: LinearLayout, title: String): LinearLayout {
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(4), dp(26), 0, dp(10))

        val bar = View(this)
        bar.background = rounded(PINK, null, 2)
        bar.layoutParams = LinearLayout.LayoutParams(dp(3), dp(13)).apply { rightMargin = dp(8) }
        head.addView(bar)

        val t = TextView(this)
        t.text = title.uppercase()
        t.setTextColor(MUTE)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        t.letterSpacing = 0.1f
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        head.addView(t)
        root.addView(head)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        card.background = rounded(CARD, LINE, 18)
        card.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        root.addView(card)
        return card
    }

    private fun stepRow(
        card: LinearLayout, n: Int, title: String, sub: String, last: Boolean, onClick: () -> Unit
    ): TextView {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(10), 0, dp(10))

        val num = TextView(this)
        num.text = n.toString()
        num.gravity = Gravity.CENTER
        num.setTextColor(PINK)
        num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        num.background = rounded(Color.TRANSPARENT, PINK, 99)
        num.layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { rightMargin = dp(12) }
        row.addView(num)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        val tv = TextView(this)
        tv.text = title
        tv.setTextColor(INK)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        col.addView(tv)
        col.addView(caption(sub))
        row.addView(col)

        val pill = TextView(this)
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        pill.gravity = Gravity.CENTER
        pill.setPadding(dp(16), dp(8), dp(16), dp(8))
        pill.setOnClickListener { onClick() }
        stylePill(pill, "Set up", true)
        row.addView(pill)
        card.addView(row)

        if (!last) {
            val divider = View(this)
            divider.setBackgroundColor(LINE)
            divider.layoutParams = LinearLayout.LayoutParams(MATCH, dp(1))
            card.addView(divider)
        }
        return pill
    }

    private fun stylePill(b: TextView, label: String, filled: Boolean) {
        b.text = label
        b.setTextColor(if (filled) Color.WHITE else MUTE)
        b.background = rounded(if (filled) PINK else Color.TRANSPARENT, if (filled) PINK else LINE, 99)
    }

    // ---------------------------------------------------- keyboard mode tiles

    private fun modeTile(title: String, sub: String, preview: View, full: Boolean, first: Boolean): LinearLayout {
        val tile = LinearLayout(this)
        tile.orientation = LinearLayout.VERTICAL
        tile.setPadding(dp(12), dp(12), dp(12), dp(14))
        tile.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (first) rightMargin = dp(10) }
        tile.setOnClickListener {
            prefs.fullKeyboard = full
            paintModes()
        }

        tile.addView(preview, LinearLayout.LayoutParams(MATCH, dp(58)))

        val t = TextView(this)
        t.text = title
        t.setTextColor(INK)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.setPadding(0, dp(12), 0, dp(2))
        tile.addView(t)
        tile.addView(caption(sub))

        modeTiles.add(tile to full)
        return tile
    }

    private fun fullPreview(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        for (n in intArrayOf(10, 9, 8)) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(2); bottomMargin = dp(2) }
            for (i in 0 until n) {
                val k = View(this)
                k.background = rounded(KEYC, null, 2)
                k.layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f).apply { leftMargin = dp(1); rightMargin = dp(1) }
                r.addView(k)
            }
            col.addView(r)
        }
        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.HORIZONTAL
        bottom.gravity = Gravity.CENTER_VERTICAL
        bottom.layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(2); bottomMargin = dp(2) }
        val left = View(this)
        left.background = rounded(KEYC, null, 2)
        left.layoutParams = LinearLayout.LayoutParams(0, MATCH, 2f).apply { rightMargin = dp(2) }
        val dot = View(this)
        dot.background = oval(PINK)
        dot.layoutParams = LinearLayout.LayoutParams(dp(11), dp(11)).apply { leftMargin = dp(2); rightMargin = dp(2) }
        val right = View(this)
        right.background = rounded(KEYC, null, 2)
        right.layoutParams = LinearLayout.LayoutParams(0, MATCH, 5f).apply { leftMargin = dp(2) }
        bottom.addView(left)
        bottom.addView(dot)
        bottom.addView(right)
        col.addView(bottom)
        return col
    }

    private fun micPreview(): View {
        val f = FrameLayout(this)
        val halo = View(this)
        halo.background = oval(Color.parseColor("#2eff2e93"))
        halo.layoutParams = FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER)
        f.addView(halo)
        val core = View(this)
        core.background = oval(PINK)
        core.layoutParams = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)
        f.addView(core)
        return f
    }

    private fun paintModes() {
        for ((tile, full) in modeTiles) {
            val on = prefs.fullKeyboard == full
            tile.background = rounded(
                if (on) Color.parseColor("#1c0f17") else BG,
                if (on) PINK else LINE,
                16,
                if (on) 2 else 1
            )
        }
    }

    // ------------------------------------------------------------ form bits

    private fun field(card: LinearLayout, hint: String, multiline: Boolean): EditText {
        val f = EditText(this)
        f.hint = hint
        f.setHintTextColor(MUTE)
        f.setTextColor(INK)
        f.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        f.background = rounded(BG, LINE, 12)
        f.setPadding(dp(12), dp(11), dp(12), dp(11))
        if (multiline) {
            f.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            f.minLines = 3
            f.gravity = Gravity.TOP
        } else {
            f.inputType = InputType.TYPE_CLASS_TEXT
            f.setSingleLine(true)
        }
        f.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6); bottomMargin = dp(6) }
        card.addView(f)
        return f
    }

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(INK)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        return t
    }

    private fun caption(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(MUTE)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        return t
    }

    private fun paintChips() {
        chips.forEachIndexed { i, chip ->
            val on = i == styleIndex
            chip.setTextColor(if (on) Color.WHITE else INK)
            chip.background = rounded(
                if (on) PINK else Color.TRANSPARENT,
                if (on) PINK else Color.parseColor("#5a3350"),
                99
            )
        }
    }

    // --------------------------------------------------------------- state

    private fun loadValues() {
        keyField.setText(prefs.apiKey)
        langField.setText(prefs.language)
        styleIndex = styles.indexOf(prefs.style).coerceAtLeast(0)
        paintChips()
        paintModes()
        cleanSwitch.isChecked = prefs.cleanup
        dictField.setText(prefs.dictionaryRaw)
        snippetField.setText(prefs.snippetsRaw)
    }

    private fun saveValues() {
        if (!::keyField.isInitialized) return
        prefs.apiKey = keyField.text.toString()
        prefs.language = langField.text.toString()
        prefs.style = styles[styleIndex.coerceIn(0, styles.lastIndex)]
        prefs.cleanup = cleanSwitch.isChecked
        prefs.dictionaryRaw = dictField.text.toString()
        prefs.snippetsRaw = snippetField.text.toString()
    }

    private fun refreshStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (enabled) stylePill(enableBtn, "On ✓", false) else stylePill(enableBtn, "Enable", true)
        if (mic) stylePill(micBtn, "Allowed ✓", false) else stylePill(micBtn, "Allow", true)

        val n = prefs.wordsDictated.toString()
        val s = SpannableString("$n words dictated")
        s.setSpan(ForegroundColorSpan(PINK), 0, n.length, 0)
        s.setSpan(StyleSpan(Typeface.BOLD), 0, n.length, 0)
        wordsView.text = s
    }

    // ------------------------------------------------------------- helpers

    private fun rounded(fill: Int, stroke: Int?, radiusDp: Int, strokeDp: Int = 1) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(strokeDp), stroke)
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
        private val CARD = Color.parseColor("#181318")
        private val LINE = Color.parseColor("#2e2230")
        private val KEYC = Color.parseColor("#3a2a38")
        private val INK = Color.parseColor("#f7f2f5")
        private val MUTE = Color.parseColor("#a899a2")
        private val PINK = Color.parseColor("#ff2e93")
    }
}
