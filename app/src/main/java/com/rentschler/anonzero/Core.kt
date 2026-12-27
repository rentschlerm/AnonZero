package com.rentschler.anonzero

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

class App : Application() { override fun onCreate() { super.onCreate(); Core.init(this) } }

/** Saved lists, task log, reminders and settings. Everything stays on the phone. */
class Store(c: Context) : Lists {
    private val p = c.getSharedPreferences("elena", Context.MODE_PRIVATE)
    private fun arr(k: String): List<JSONObject> = JSONArray(p.getString(k, "[]")).let { a -> (0 until a.length()).map(a::getJSONObject) }
    private fun save(k: String, l: List<JSONObject>) { p.edit().putString(k, JSONArray(l).toString()).apply(); Core.changed() }

    @Synchronized override fun all() = arr("items").map { Item(it.getString("id"), it.getString("list"), it.getString("text"), it.getBoolean("done")) }
    private fun put(l: List<Item>) = save("items", l.map { JSONObject().put("id", it.id).put("list", it.list).put("text", it.text).put("done", it.done) })
    @Synchronized override fun add(list: String, text: String) = put(all() + Item(UUID.randomUUID().toString(), list, text, false))
    @Synchronized override fun setDone(id: String, done: Boolean) = put(all().map { if (it.id == id) it.copy(done = done) else it })
    @Synchronized override fun remove(id: String) = put(all().filter { it.id != id })
    @Synchronized override fun log(text: String) = save("log", (listOf(JSONObject().put("t", text).put("at", System.currentTimeMillis()).put("day", LocalDate.now().toString())) + arr("log")).take(60))
    fun logs() = arr("log").map { it.getLong("at") to it.getString("t") }
    override fun recent() = arr("log").filter { it.getString("day") == LocalDate.now().toString() }.map { it.getString("t") }

    data class Rem(val id: Int, val text: String, val at: Long)
    @Synchronized fun reminders() = arr("rem").map { Rem(it.getInt("id"), it.getString("text"), it.getLong("at")) }.sortedBy { it.at }
    private fun putRem(l: List<Rem>) = save("rem", l.map { JSONObject().put("id", it.id).put("text", it.text).put("at", it.at) })
    @Synchronized fun addReminder(text: String, at: Long): Rem { val id = p.getInt("nextRem", 1); p.edit().putInt("nextRem", id + 1).apply(); return Rem(id, text, at).also { putRem(reminders() + it) } }
    @Synchronized fun takeReminder(id: Int): Rem? = reminders().find { it.id == id }?.also { putRem(reminders() - it) }

    var name: String get() = p.getString("name", "Sofia")!!; set(v) { p.edit().putString("name", v).apply(); voice = emptyList(); Core.assistant.name = v; Core.changed() }
    var lang: String get() = p.getString("lang", "en-PH")!!; set(v) { p.edit().putString("lang", v).apply(); Core.changed() }
    /** How alike a voice must be, 0 to 1. */
    var strict: Float get() = p.getFloat("strict", 0.58f); set(v) { p.edit().putFloat("strict", v).apply(); Core.changed() }
    /** Wake service should be on. */
    var on: Boolean get() = p.getBoolean("on", false); set(v) { p.edit().putBoolean("on", v).apply(); Core.changed() }
    /** Voice prints from training. Empty means anyone can wake the assistant. */
    var voice: List<FloatArray>
        get() = JSONArray(p.getString("voice", "[]")).let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { v -> FloatArray(v.length()) { v.getDouble(it).toFloat() } } } }
        set(v) { p.edit().putString("voice", JSONArray(v.map { e -> JSONArray().also { a -> e.forEach { a.put(it.toDouble()) } } }).toString()).apply(); Core.changed() }
}

object Core {
    enum class State { IDLE, WAITING, LISTENING, THINKING, SPEAKING }
    lateinit var store: Store; lateinit var phone: AndroidPhone; lateinit var assistant: Assistant
    val main = Handler(Looper.getMainLooper())
    val talk = mutableListOf<Pair<Boolean, String>>() // true = the user
    var state = State.IDLE; private set
    var heard = ""; private set
    /** The screen is open, so other apps can be opened without extra permission. */
    var visible = false
    var listener: (() -> Unit)? = null

    fun init(c: Context) { store = Store(c); phone = AndroidPhone(c, store); assistant = Assistant(phone, store).also { it.name = store.name }; Voice.init(c) }
    fun changed() { main.post { listener?.invoke() } }
    fun set(s: State, words: String = "") { state = s; heard = words; changed() }
    fun say(me: Boolean, t: String) { talk += me to t; while (talk.size > 80) talk.removeAt(0); changed() }
}
