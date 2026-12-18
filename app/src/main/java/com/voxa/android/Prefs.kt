package com.voxa.android

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("voxa", Context.MODE_PRIVATE)

    private fun str(key: String, def: String = "") = sp.getString(key, def) ?: def
    private fun put(key: String, value: String) = sp.edit().putString(key, value).apply()

    var apiKey: String
        get() = str("apiKey").trim()
        set(v) = put("apiKey", v.trim())

    /** ISO-639-1 code such as "en" or "es". Blank = auto-detect. */
    var language: String
        get() = str("language").trim()
        set(v) = put("language", v.trim())

    /** One of: neutral, casual, formal, concise */
    var style: String
        get() = str("style", "neutral")
        set(v) = put("style", v)

    var cleanup: Boolean
        get() = sp.getBoolean("cleanup", true)
        set(v) = sp.edit().putBoolean("cleanup", v).apply()

    /** Custom words, one per line or comma-separated. */
    var dictionaryRaw: String
        get() = str("dictionary")
        set(v) = put("dictionary", v)

    /** Lines of "trigger = expansion". */
    var snippetsRaw: String
        get() = str("snippets")
        set(v) = put("snippets", v)

    /** true = full QWERTY keyboard with the mic; false = just the mic (compact). */
    var fullKeyboard: Boolean
        get() = sp.getBoolean("fullKeyboard", true)
        set(v) = sp.edit().putBoolean("fullKeyboard", v).apply()

    var wordsDictated: Long
        get() = sp.getLong("words", 0L)
        set(v) = sp.edit().putLong("words", v).apply()

    val dictionary: List<String>
        get() = dictionaryRaw.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }

    val snippets: List<Pair<String, String>>
        get() = snippetsRaw.lines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) return@mapNotNull null
            val trigger = line.substring(0, i).trim()
            val expansion = line.substring(i + 1).trim().replace("\\n", "\n")
            if (trigger.isEmpty() || expansion.isEmpty()) null else trigger to expansion
        }
}
