package com.voxa.android

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var statusView: TextView
    private lateinit var keyField: EditText
    private lateinit var langField: EditText
    private lateinit var styleSpinner: Spinner
    private lateinit var cleanSwitch: Switch
    private lateinit var dictField: EditText
    private lateinit var snippetField: EditText

    private val styles = listOf("neutral", "casual", "formal", "concise")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        title = "Voxa"
        setContentView(buildUi())
        loadValues()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onPause() {
        saveValues()
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        refreshStatus()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }

        fun label(text: String, size: Float = 14f, bold: Boolean = false) {
            root.addView(TextView(this).apply {
                this.text = text
                textSize = size
                if (bold) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(16), 0, dp(4))
            })
        }

        fun button(text: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                this.text = text
                isAllCaps = false
                setOnClickListener { onClick() }
            })
        }

        fun field(multiline: Boolean, hint: String): EditText = EditText(this).apply {
            this.hint = hint
            if (multiline) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 3
                gravity = Gravity.TOP
            } else {
                inputType = InputType.TYPE_CLASS_TEXT
                setSingleLine(true)
            }
            root.addView(this)
        }

        label("Voxa", 28f, true)
        label("Free voice dictation. Hold the mic, speak, let go.")

        statusView = TextView(this).apply { setPadding(0, dp(12), 0, 0) }
        root.addView(statusView)

        label("Setup", 18f, true)
        button("1. Enable the Voxa keyboard") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        button("2. Allow the microphone") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
        button("3. Switch to Voxa now") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }

        label("Groq API key (free at console.groq.com/keys)")
        keyField = field(false, "gsk_…").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        label("Language code (blank = auto-detect, e.g. en, es, fr)")
        langField = field(false, "auto")

        label("Style")
        styleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                styles.map { it.replaceFirstChar { c -> c.uppercase() } }
            )
            root.addView(this)
        }

        cleanSwitch = Switch(this).apply {
            text = "Auto clean-up (fillers, punctuation, backtrack, lists)"
            setPadding(0, dp(16), 0, dp(4))
            root.addView(this)
        }

        label("Dictionary (names and terms, one per line)")
        dictField = field(true, "Voxa\nKubernetes")

        label("Snippets (trigger = expansion, one per line)")
        snippetField = field(true, "my email = me@example.com")

        button("Save") {
            saveValues()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }

        label("Try it")
        field(true, "Tap here, switch to Voxa, and dictate").also { it.minLines = 2 }

        return ScrollView(this).apply { addView(root) }
    }

    private fun loadValues() {
        keyField.setText(prefs.apiKey)
        langField.setText(prefs.language)
        styleSpinner.setSelection(styles.indexOf(prefs.style).coerceAtLeast(0))
        cleanSwitch.isChecked = prefs.cleanup
        dictField.setText(prefs.dictionaryRaw)
        snippetField.setText(prefs.snippetsRaw)
    }

    private fun saveValues() {
        if (!::keyField.isInitialized) return
        prefs.apiKey = keyField.text.toString()
        prefs.language = langField.text.toString()
        prefs.style = styles[styleSpinner.selectedItemPosition.coerceIn(0, styles.lastIndex)]
        prefs.cleanup = cleanSwitch.isChecked
        prefs.dictionaryRaw = dictField.text.toString()
        prefs.snippetsRaw = snippetField.text.toString()
    }

    private fun refreshStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        statusView.text = buildString {
            append(if (enabled) "✓ Keyboard enabled" else "✗ Keyboard not enabled")
            append("\n")
            append(if (mic) "✓ Microphone allowed" else "✗ Microphone not allowed")
            append("\n")
            append("Words dictated: ${prefs.wordsDictated}")
        }
    }
}
