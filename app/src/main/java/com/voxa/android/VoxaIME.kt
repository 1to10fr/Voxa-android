package com.voxa.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.sqrt

/**
 * Voxa keyboard: hold the mic to talk, release to insert cleaned-up text.
 * Tap the mic once for hands-free mode, tap again to stop.
 */
class VoxaIME : InputMethodService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs

    private var kb: VoxaKeyboardView? = null

    private var recorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var recordStartedAt = 0L
    private var pressedAt = 0L
    private var locked = false
    private var busy = false

    private val idleHint = "Hold the mic to talk"
    private val resetStatus = Runnable { if (!busy && recorder == null) kb?.setStatus(idleHint) }

    private val levelPoll = object : Runnable {
        override fun run() {
            val r = recorder ?: return
            val amp = runCatching { r.maxAmplitude }.getOrDefault(0)
            kb?.pushLevel(sqrt(amp / 16000f))
            handler.postDelayed(this, 70)
        }
    }

    private val repeatDelete = object : Runnable {
        override fun run() {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    override fun onCreateInputView(): View {
        val v = VoxaKeyboardView(this)
        v.listener = object : VoxaKeyboardView.Listener {
            override fun onKeyText(text: String) {
                currentInputConnection?.commitText(text, 1)
                refreshAutoShift()
            }

            override fun onBackspace(down: Boolean) {
                if (down) {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    handler.postDelayed(repeatDelete, 400)
                } else {
                    handler.removeCallbacks(repeatDelete)
                }
            }

            override fun onEnter() = pressEnter()
            override fun onSwitchKeyboard() = switchKeyboard()
            override fun onOpenSettings() = openSettings()
            override fun onMic(view: View, e: MotionEvent) = onMicTouch(view, e)
        }
        v.setCompact(!prefs.fullKeyboard)
        kb = v
        return v
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        kb?.setCompact(!prefs.fullKeyboard)
        kb?.resetLayer(cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE)
        refreshAutoShift()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        refreshAutoShift()
    }

    private fun refreshAutoShift() {
        val info = currentInputEditorInfo ?: return
        val ic = currentInputConnection ?: return
        val caps = info.inputType != 0 && ic.getCursorCapsMode(info.inputType) != 0
        kb?.setAutoShift(caps)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        cancelRecording()
    }

    override fun onDestroy() {
        cancelRecording()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- touch

    private fun onMicTouch(view: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                if (busy) return true
                if (locked) {            // second tap ends hands-free mode
                    locked = false
                    finishRecording()
                    return true
                }
                pressedAt = SystemClock.uptimeMillis()
                startRecording()
                if (recorder != null) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            MotionEvent.ACTION_UP -> {
                if (locked || busy || recorder == null) return true
                val held = SystemClock.uptimeMillis() - pressedAt
                if (held < TAP_MS) {     // quick tap = lock hands-free
                    locked = true
                    setStatus("Listening · tap mic to stop")
                } else {
                    finishRecording()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (!locked && recorder != null) finishRecording()
            }
        }
        return true
    }

    // ------------------------------------------------------------ recording

    private fun hasMic() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()

    private fun startRecording() {
        if (!hasMic()) {
            setStatus("Allow the microphone in Voxa settings", true)
            openSettings()
            return
        }
        if (prefs.apiKey.isBlank()) {
            setStatus("Add your Groq API key in Voxa settings", true)
            openSettings()
            return
        }
        val file = File(cacheDir, "voxa_${System.currentTimeMillis()}.m4a")
        val r = newRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16000)
            r.setAudioEncodingBitRate(64000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            runCatching { r.release() }
            file.delete()
            setStatus("Microphone unavailable", true)
            return
        }
        recorder = r
        audioFile = file
        recordStartedAt = SystemClock.uptimeMillis()
        setRecordingUi(true)
        setStatus("Listening…")
        handler.post(levelPoll)
    }

    private fun finishRecording() {
        val r = recorder ?: return
        val file = audioFile
        val duration = SystemClock.uptimeMillis() - recordStartedAt
        recorder = null
        audioFile = null
        locked = false
        handler.removeCallbacks(levelPoll)

        var ok = true
        try {
            r.stop()
        } catch (e: RuntimeException) {
            ok = false
        }
        r.release()
        setRecordingUi(false)

        if (!ok || file == null || duration < MIN_RECORDING_MS) {
            file?.delete()
            setStatus("Too short", true)
            return
        }
        process(file)
    }

    private fun cancelRecording() {
        val r = recorder ?: return
        recorder = null
        locked = false
        handler.removeCallbacks(levelPoll)
        runCatching { r.stop() }
        runCatching { r.release() }
        audioFile?.delete()
        audioFile = null
        setRecordingUi(false)
        setStatus(idleHint)
    }

    // ------------------------------------------------------------- pipeline

    private fun process(file: File) {
        busy = true
        setStatus("Transcribing…")
        scope.launch {
            try {
                runPipeline(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: GroqClient.GroqException) {
                setStatus(e.message ?: "Groq error", true)
            } catch (e: IOException) {
                setStatus("Network error", true)
            } catch (e: Exception) {
                setStatus("Something went wrong", true)
            } finally {
                file.delete()
                busy = false
            }
        }
    }

    private suspend fun runPipeline(file: File) {
        val client = GroqClient(prefs.apiKey)

        val raw = withContext(Dispatchers.IO) {
            client.transcribe(file, prefs.language, TextProcessor.whisperPrompt(prefs.dictionary))
        }
        if (raw.isBlank()) {
            setStatus("Didn't catch that", true)
            return
        }

        // "Hey Voxa, make this formal"
        TextProcessor.wakeCommand(raw)?.let { instruction ->
            runCommandMode(client, instruction)
            setStatus(idleHint)
            return
        }

        // "new line", "press enter"
        TextProcessor.simpleCommand(raw)?.let { cmd ->
            when (cmd) {
                TextProcessor.Simple.NEWLINE -> currentInputConnection?.commitText("\n", 1)
                TextProcessor.Simple.PARAGRAPH -> currentInputConnection?.commitText("\n\n", 1)
                TextProcessor.Simple.ENTER -> pressEnter()
            }
            setStatus(idleHint)
            return
        }

        var text = raw
        if (prefs.cleanup) {
            setStatus("Cleaning up…")
            val cleaned = runCatching {
                withContext(Dispatchers.IO) {
                    client.chat(Models.CLEANUP, TextProcessor.cleanupPrompt(prefs.style, prefs.dictionary), raw)
                }
            }.getOrNull()
            if (!cleaned.isNullOrBlank()) text = cleaned
        }
        text = TextProcessor.inlineCommands(text)
        text = TextProcessor.applySnippets(text, prefs.snippets)

        insert(text)
        prefs.wordsDictated += text.trim().split(Regex("\\s+")).size
        setStatus(idleHint)
    }

    private suspend fun runCommandMode(client: GroqClient, instruction: String) {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        val hasSelection = !selected.isNullOrEmpty()
        val target = if (hasSelection) selected!! else ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty()

        setStatus("Editing…")
        val out = withContext(Dispatchers.IO) {
            client.chat(Models.COMMAND, TextProcessor.COMMAND_PROMPT, TextProcessor.commandUser(instruction, target))
        }
        if (out.isBlank()) {
            setStatus("No result", true)
            return
        }
        val live = currentInputConnection ?: return
        if (hasSelection) {
            live.commitText(out, 1)
        } else {
            live.beginBatchEdit()
            if (target.isNotEmpty()) live.deleteSurroundingText(target.length, 0)
            live.commitText(out, 1)
            live.endBatchEdit()
        }
    }

    // --------------------------------------------------------------- output

    private fun insert(text: String) {
        val ic = currentInputConnection ?: return
        if (text.isEmpty()) return
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val needSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            before.last() !in "([{\"'" &&
            !text.first().isWhitespace() &&
            text.first() !in ",.!?;:)]}"
        ic.commitText(if (needSpace) " $text" else text, 1)
    }

    private fun pressEnter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val noEnterAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    // ------------------------------------------------------------------ ui

    private fun setRecordingUi(on: Boolean) {
        kb?.setRecording(on)
    }

    private fun setStatus(msg: String, autoReset: Boolean = false) {
        kb?.setStatus(msg)
        handler.removeCallbacks(resetStatus)
        if (autoReset) handler.postDelayed(resetStatus, 2500)
    }

    private fun switchKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val switched = Build.VERSION.SDK_INT >= 28 && switchToPreviousInputMethod()
        if (!switched) imm.showInputMethodPicker()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        private const val TAP_MS = 300L
        private const val MIN_RECORDING_MS = 400L
    }
}
