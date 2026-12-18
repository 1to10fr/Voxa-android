# Voxa for Android

Free voice dictation for Android. Hold the mic, speak, let go. Clean text lands wherever your cursor is.

Android has no system-wide "hold a key" hotkey like Windows, so Voxa is a **full keyboard** (QWERTY, numbers and symbols, shift, auto-capitalize) with the mic built into the bottom row. It uses the same look as the desktop app: near-black, hot pink, soft glow. Switch to it in any app, hold the mic, and the text is typed into the focused field.

## Build

1. Open this folder in **Android Studio** (Koala or newer) and let Gradle sync.
2. Plug in a phone (or start an emulator with a mic) and press **Run**.
   To get an installable file: **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## Build without Android Studio

Push this project to a GitHub repo. The included workflow (`.github/workflows/build.yml`) builds the APK in the cloud:

1. Go to the repo's **Actions** tab and open the latest **Build APK** run (or click **Run workflow**).
2. When it finishes, download the **voxa-debug-apk** artifact and unzip it.
3. Open `app-debug.apk` on your phone and allow "install unknown apps" when asked.

## Setup (2 minutes)

1. Open the **Voxa** app.
2. Tap **Enable the Voxa keyboard** and switch it on.
3. Tap **Allow the microphone**.
4. Paste a free **Groq API key** (console.groq.com/keys) and tap **Save**.
5. Tap any text field, switch to Voxa (the globe key, or **Switch to Voxa now**).
6. Hold the mic, speak, release.

## Full keyboard or mic only

In the Voxa app, under **Keyboard**, pick:

- **Full keyboard**: QWERTY, numbers, symbols and the mic.
- **Mic only**: just a big mic with globe, backspace and enter keys.

The change applies the next time the keyboard opens.

## Using it

- **Hold to talk**: hold the mic, release to insert.
- **Hands-free**: quick-tap the mic to start, tap again to stop.
- **Auto clean-up**: removes fillers, fixes punctuation, handles backtracking ("2, actually 3") and spoken lists.
- **Voice commands**: say just "new line", "new paragraph" or "press enter". Inside a longer dictation, "new line" and "new paragraph" insert breaks.
- **Command Mode**: start with "Hey Voxa", e.g. "Hey Voxa, make this formal". It rewrites the selected text, or if nothing is selected, the text before the cursor (up to 2000 characters).
- **Styles**: neutral, casual, formal, concise.
- **Dictionary**: names and terms Voxa should spell correctly.
- **Snippets**: `my email = me@example.com` expands when you say "my email". Use `\n` for line breaks.
- **Any language**: leave the language blank to auto-detect, or set a code like `es`.

## Privacy

Audio is recorded to a temporary file, sent to Groq with your own key to be transcribed, then deleted. Transcripts go to Groq's chat API for clean-up and Command Mode. Settings and your key are stored in the app's private storage on your phone. Voxa has no server of its own.

## Changing models

Model names are constants at the top of `GroqClient.kt` (`Models`). Check console.groq.com/docs/models if Groq retires one.

## Differences from the Windows version

- A keyboard instead of a global hotkey and tray icon.
- Tap-to-lock replaces double-tap-to-lock.
- A "words dictated" counter replaces the usage bar.
- Styles are four presets rather than custom ones.
