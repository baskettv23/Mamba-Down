package com.baskettv23.mambadown.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArraySet

object AppLog {
    enum class Level { INFO, WARN, ERROR }
    data class Entry(val time: Long, val level: Level, val tag: String, val msg: String)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries
    private val secrets = CopyOnWriteArraySet<String>()
    private val paramRx = Regex("(token|api_key|apikey|access_token|refresh_token|client_secret|code)=([^&\\s\"]+)", RegexOption.IGNORE_CASE)
    private val bearerRx = Regex("Bearer\\s+\\S+")

    fun addSecret(s: String?) {
        if (!s.isNullOrBlank() && s.length >= 6) secrets.add(s)
    }

    fun redact(m: String): String {
        var r = m
        for (s in secrets) r = r.replace(s, "•••")
        r = paramRx.replace(r) { "${it.groupValues[1]}=•••" }
        r = bearerRx.replace(r, "Bearer •••")
        return r
    }

    fun log(level: Level, tag: String, msg: String) {
        val e = Entry(System.currentTimeMillis(), level, tag.uppercase(), redact(msg))
        _entries.update { (listOf(e) + it).take(500) }
        val p = when (level) { Level.INFO -> android.util.Log.INFO; Level.WARN -> android.util.Log.WARN; Level.ERROR -> android.util.Log.ERROR }
        android.util.Log.println(p, "MambaDown/$tag", e.msg)
    }

    fun i(tag: String, msg: String) = log(Level.INFO, tag, msg)
    fun w(tag: String, msg: String) = log(Level.WARN, tag, msg)
    fun e(tag: String, msg: String) = log(Level.ERROR, tag, msg)
    fun clear() { _entries.value = emptyList() }
}
