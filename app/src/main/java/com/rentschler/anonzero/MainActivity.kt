package com.rentschler.anonzero

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sin

class Orb(c: Context) : View(c) {
    var mode = Core.State.IDLE; set(v) { field = v; if (v == Core.State.IDLE || v == Core.State.WAITING) anim.cancel() else if (!anim.isStarted) anim.start(); invalidate() }
    private var phase = 0f
    private val anim = ValueAnimator.ofFloat(0f, 6.2832f).apply { duration = 1100; repeatCount = ValueAnimator.INFINITE; interpolator = null; addUpdateListener { phase = it.animatedValue as Float; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(k: Canvas) {
        val x = width / 2f; val y = height / 2f; val r = minOf(width, height) * .38f
        p.shader = null; p.color = 0x44FF6A4D; k.drawCircle(x, y, r * if (mode == Core.State.LISTENING) 1.22f + .06f * sin(phase) else 1.12f, p)
        p.color = -1; p.shader = RadialGradient(x - r * .3f, y - r * .4f, r * 1.4f, 0xFFFFB199.toInt(), 0xFFFF6A4D.toInt(), Shader.TileMode.CLAMP); k.drawCircle(x, y, r, p)
        p.shader = null; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * .1f
        listOf(.1f, .22f, .34f, .22f, .1f).forEachIndexed { i, h -> val m = if (mode == Core.State.SPEAKING || mode == Core.State.THINKING) .45f + .75f * abs(sin(phase + i)) else 1f; val bx = x + (i - 2) * r * .24f; k.drawLine(bx, y - r * h * m, bx, y + r * h * m, p) }
    }
}

class MainActivity : Activity() {
    private val night get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val bg get() = if (night) 0xFF211012.toInt() else -1
    private val ink get() = if (night) 0xFFFFEEEA.toInt() else 0xFF2B1214.toInt()
    private val soft get() = if (night) 0xFF3A1C1E.toInt() else 0xFFFFE4DD.toInt()
    private val dim get() = if (night) 0xFFD0A5A0.toInt() else 0xFF7A5553.toInt()
    private val deep get() = if (night) 0xFFFF9C86.toInt() else 0xFFA32A17.toInt()
    private val hot = 0xFFFF6A4D.toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int = 22) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private lateinit var title: TextView; private lateinit var orb: Orb; private lateinit var status: TextView; private lateinit var hands: Button; private lateinit var yes: LinearLayout
    private lateinit var log: LinearLayout; private lateinit var logScroll: ScrollView; private lateinit var pages: List<View>; private lateinit var tabs: List<Button>
    private lateinit var lists: LinearLayout; private lateinit var setup: LinearLayout
    private var page = 0; private var shown = emptyList<Pair<Boolean, String>>(); private var listKey: Any? = null
    private var samples: MutableList<FloatArray>? = null; private var trainNote = ""; private var startedForTraining = false

    private fun text(s: String, size: Float = 16f, color: Int = ink, bold: Boolean = false) = TextView(this).apply { text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private fun button(s: String, fill: Int = soft, color: Int = ink, f: () -> Unit) = Button(this).apply { text = s; isAllCaps = false; textSize = 15f; setTextColor(color); background = round(fill); stateListAnimator = null; minHeight = dp(46); minimumHeight = dp(46); minWidth = 0; minimumWidth = 0; setPadding(dp(16), 0, dp(16), 0); setOnClickListener { f() } }
    private fun col(vararg v: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; v.forEach { addView(it) } }
    private fun row(vararg v: View) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; v.forEach { addView(it) } }
    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f, top: Int = 0, start: Int = 0) = LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top); marginStart = dp(start) }
    private fun field(hint: String, send: (String) -> Unit) = EditText(this).apply {
        this.hint = hint; setSingleLine(); setTextColor(ink); setHintTextColor(dim); textSize = 16f; background = round(if (night) soft else 0xFFFFF4F1.toInt(), 16); setPadding(dp(14), dp(10), dp(14), dp(10)); minHeight = dp(46); imeOptions = EditorInfo.IME_ACTION_SEND
        setOnEditorActionListener { _, _, _ -> val t = text.toString().trim(); if (t.isNotEmpty()) { text.clear(); hideKeys(); send(t) }; true }
    }
    private fun withSend(e: EditText, label: String): View = row().apply { addView(e, lp(0, weight = 1f)); addView(button(label, hot, 0xFF2B0D07.toInt()) { e.onEditorAction(EditorInfo.IME_ACTION_SEND) }, lp(WRAP_CONTENT, start = 8)) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = text("", 24f, bold = true).apply { maxLines = 1 }
        tabs = listOf("Talk", "Lists", "Setup").mapIndexed { i, s -> button(s, 0) { show(i) }.apply { setPadding(dp(14), 0, dp(14), 0) } }
        val head = row().apply { setBackgroundColor(soft); setPadding(dp(16), dp(8), dp(10), dp(8)); addView(title, lp(0, weight = 1f)); tabs.forEach { addView(it, lp(WRAP_CONTENT)) } }

        orb = Orb(this).apply { contentDescription = "Talk"; setOnClickListener { tapOrb() } }
        status = text("", 16f, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0) }
        hands = button("") { toggle() }
        yes = row(button("Yes, do it", hot, 0xFF2B0D07.toInt()) { Voice.submit("yes") }, button("No", bg) { Voice.submit("no") }.apply { layoutParams = lp(WRAP_CONTENT, start = 8) }).apply { gravity = Gravity.CENTER }
        val stage = col().apply { setBackgroundColor(soft); gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, 0, 0, dp(16)); addView(orb, lp(h = dp(190))); addView(status, lp()); addView(yes, lp(top = 10)); addView(hands, lp(WRAP_CONTENT, top = 10)) }
        log = col().apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }; logScroll = ScrollView(this).apply { addView(log); isFillViewport = true }
        val ask = withSend(field("Or type here") { Voice.submit(it) }, "Send").apply { setPadding(dp(16), dp(8), dp(16), dp(10)) }
        val talk = col().apply { addView(stage, lp()); addView(logScroll, lp(h = 0, weight = 1f)); addView(ask, lp()) }
        lists = col().apply { setPadding(dp(16), dp(16), dp(16), dp(32)) }; setup = col().apply { setPadding(dp(16), dp(16), dp(16), dp(32)) }
        pages = listOf(talk, ScrollView(this).apply { addView(lists) }, ScrollView(this).apply { addView(setup) })
        setContentView(col().apply { setBackgroundColor(bg); addView(head, lp()); pages.forEach { addView(it, lp(h = 0, weight = 1f)) } })
        show(if (granted(Manifest.permission.RECORD_AUDIO)) 0 else 2)
    }
    override fun onResume() { super.onResume(); Core.visible = true; Core.listener = ::draw; if (Core.store.on && !WakeService.running && granted(Manifest.permission.RECORD_AUDIO)) startWake(); listKey = null; draw(); if (page == 2) drawSetup() }
    override fun onPause() { Core.visible = false; Core.listener = null; endTraining(); super.onPause() }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        if (r == 7 && granted(Manifest.permission.RECORD_AUDIO)) toggle()
        else if (g.any { it != PackageManager.PERMISSION_GRANTED } && p.none { shouldShowRequestPermissionRationale(it) }) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        drawSetup()
    }
    private fun hideKeys() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }
    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun show(i: Int) { hideKeys(); page = i; pages.forEachIndexed { n, v -> v.visibility = if (n == i) View.VISIBLE else View.GONE }; tabs.forEachIndexed { n, t -> t.background = round(if (n == i) bg else 0) }; listKey = null; if (i != 2) endTraining(); draw(); if (i == 2) drawSetup() }

    private fun tapOrb() {
        if (!granted(Manifest.permission.RECORD_AUDIO)) return requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 8)
        if (Voice.busy) Voice.stop() else Voice.turn()
    }
    private fun toggle() {
        if (WakeService.running) { Core.store.on = false; stopService(Intent(this, WakeService::class.java)); return draw() }
        val need = mutableListOf(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33) need += Manifest.permission.POST_NOTIFICATIONS
        if (!granted(Manifest.permission.RECORD_AUDIO)) return requestPermissions(need.toTypedArray(), 7)
        startWake()
    }
    private fun startWake() { Core.store.on = true; startForegroundService(Intent(this, WakeService::class.java)); Core.main.postDelayed({ if (!isDestroyed) { draw(); if (page == 2) drawSetup() } }, 400) }

    private fun draw() {
        val s = Core.store; title.text = s.name; orb.mode = Core.state
        status.text = when (Core.state) { Core.State.LISTENING -> Core.heard.ifEmpty { "Listening…" }; Core.State.THINKING -> "On it…"; Core.State.SPEAKING -> "Tap to stop"; else -> if (WakeService.running) "Say \"Hey ${s.name}\", wait for the beep" else "Tap the circle and talk" }
        hands.text = if (WakeService.running) "Listening for ${s.name}: on" else "Listening for ${s.name}: off"; hands.background = round(if (WakeService.running) ink else bg); hands.setTextColor(if (WakeService.running) bg else ink)
        yes.visibility = if (Core.assistant.waiting) View.VISIBLE else View.GONE
        if (shown != Core.talk) {
            shown = Core.talk.toList(); log.removeAllViews()
            shown.forEach { (me, t) -> log.addView(text(t, 16f, if (me) bg else ink).apply { background = round(if (me) ink else soft, 18); setPadding(dp(14), dp(10), dp(14), dp(10)); maxWidth = resources.displayMetrics.widthPixels * 8 / 10; setTextIsSelectable(true) }, lp(WRAP_CONTENT, top = 8).apply { gravity = if (me) Gravity.END else Gravity.START }) }
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
        if (shown.isEmpty() && log.childCount == 0) log.addView(text("Try: \"Add eggs and rice to groceries\", \"Remind me to call Mama at 5 pm\", or \"Buksan mo ang YouTube\".", 15f, dim))
        if (page == 1) drawLists()
    }
    private fun head(s: String) = text(s, 21f, bold = true).also { it.layoutParams = lp(top = 22) }
    private fun note(s: String) = text(s, 15f, dim).also { it.layoutParams = lp(top = 4) }
    private fun drawLists() {
        val s = Core.store; val key = Triple(s.all(), s.reminders(), s.logs()); if (key == listKey) return; listKey = key
        lists.removeAllViews()
        for ((l, name) in listOf("groceries" to "Groceries", "todo" to "To-do")) {
            lists.addView(head(name)); val items = s.all().filter { it.list == l }.sortedBy { it.done }
            if (items.isEmpty()) lists.addView(note("Nothing here yet."))
            items.forEach { i -> lists.addView(row().apply {
                addView(CheckBox(this@MainActivity).apply { text = i.text; textSize = 16f; setTextColor(if (i.done) dim else ink); minHeight = dp(46); isChecked = i.done; setOnClickListener { s.setDone(i.id, isChecked) } }, lp(0, weight = 1f))
                addView(button("Delete", 0, dim) { s.remove(i.id) }, lp(WRAP_CONTENT)) }) }
            lists.addView(withSend(field(if (l == "todo") "Add a to-do" else "Add a grocery") { s.add(l, it) }, "Add"), lp(top = 8))
        }
        lists.addView(head("Reminders")); if (s.reminders().isEmpty()) lists.addView(note("None waiting."))
        s.reminders().forEach { r -> lists.addView(row().apply { addView(text("${r.text}\n${DateUtils.formatDateTime(this@MainActivity, r.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY)}", 16f), lp(0, weight = 1f)); addView(button("Cancel", 0, dim) { Core.phone.cancelReminder(r.id) }, lp(WRAP_CONTENT)) }, lp(top = 8)) }
        lists.addView(head("Task status")); if (s.logs().isEmpty()) lists.addView(note("Finished tasks show here."))
        s.logs().take(20).forEach { (at, t) -> lists.addView(text("${DateUtils.formatDateTime(this, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)}  $t", 15f), lp(top = 8)) }
    }

    private fun drawSetup() {
        val s = Core.store; setup.removeAllViews()
        fun item(name: String, why: String, ok: Boolean, action: String = "Allow", f: () -> Unit) = setup.addView(row().apply {
            addView(col(text(name, 16f, bold = true), text(why, 14f, dim)), lp(0, weight = 1f)); addView(if (ok) text("On", 15f, deep, true).apply { setPadding(dp(16), dp(12), dp(16), dp(12)) } else button(action, hot, 0xFF2B0D07.toInt(), f), lp(WRAP_CONTENT, start = 8)) }, lp(top = 12))
        fun perms(vararg p: String) = requestPermissions(p, 9)
        setup.addView(head("Permissions").apply { layoutParams = lp() })
        item("Microphone", "To hear you", granted(Manifest.permission.RECORD_AUDIO)) { perms(Manifest.permission.RECORD_AUDIO) }
        if (Build.VERSION.SDK_INT >= 33) item("Notifications", "For reminders", granted(Manifest.permission.POST_NOTIFICATIONS)) { perms(Manifest.permission.POST_NOTIFICATIONS) }
        item("Contacts and calls", "To call and draft texts by name", granted(Manifest.permission.READ_CONTACTS) && granted(Manifest.permission.CALL_PHONE)) { perms(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE) }
        item("Calendar", "To read and add to your schedule", granted(Manifest.permission.READ_CALENDAR) && granted(Manifest.permission.WRITE_CALENDAR)) { perms(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR) }
        item("Display over other apps", "To open apps while this one is closed", Settings.canDrawOverlays(this)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", packageName, null))) }
        item("Run without battery limits", "So listening isn't cut off", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) { runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", packageName, null))) } }

        setup.addView(head("Your voice"))
        val got = samples
        setup.addView(note(when { got != null -> trainNote; s.voice.isEmpty() -> "Anyone can wake ${s.name} now. Teach your voice in a quiet spot so other people are mostly ignored. It isn't a security lock."; else -> "${s.name} knows your voice." + if (WakeService.lastScore >= 0) " Last match: ${(WakeService.lastScore * 100).toInt()}, needs ${(s.strict * 100).toInt()}." else "" }))
        setup.addView(row().apply {
            if (got != null) addView(button("Cancel") { endTraining(); drawSetup() }) else { addView(button(if (s.voice.isEmpty()) "Teach my voice" else "Teach again", hot, 0xFF2B0D07.toInt()) { train() }); if (s.voice.isNotEmpty()) addView(button("Forget my voice") { s.voice = emptyList(); drawSetup() }, lp(WRAP_CONTENT, start = 8)) } }, lp(top = 10))

        fun pick(t: String, names: List<String>, now: Int, set: (Int) -> Unit) = AlertDialog.Builder(this).setTitle(t).setSingleChoiceItems(names.toTypedArray(), now) { d, i -> d.dismiss(); if (i != now) set(i); draw(); drawSetup() }.show()
        val levels = listOf(0.50f to "Relaxed", 0.58f to "Normal", 0.65f to "Strict")
        if (s.voice.isNotEmpty()) { setup.addView(note("If I ignore you too often, choose Relaxed. If I answer other people, choose Strict.").apply { layoutParams = lp(top = 14) })
            setup.addView(row(button("Voice check: " + levels.minByOrNull { abs(it.first - s.strict) }!!.second) { pick("Voice check", levels.map { it.second }, levels.indexOfFirst { abs(it.first - s.strict) < .01f }) { s.strict = levels[it].first } }), lp(top = 8)) }
        setup.addView(head("Name")); setup.addView(note("Say \"Hey ${s.name}\". Changing it means teaching your voice again."))
        setup.addView(row(button(s.name) { pick("Name", Wake.NAMES, Wake.NAMES.indexOf(s.name)) { endTraining(); val on = WakeService.running; if (on) stopService(Intent(this, WakeService::class.java)); s.name = Wake.NAMES[it]; if (on) Core.main.postDelayed({ if (!isDestroyed) startWake() }, 1200) } }), lp(top = 10))
        val langs = listOf("en-PH" to "English", "fil-PH" to "Tagalog or Taglish", "fil-PH#ceb" to "Bisaya (uses the Filipino listener)")
        setup.addView(head("Language you speak")); setup.addView(row(button(langs.first { it.first == s.lang }.second) { pick("Language", langs.map { it.second }, langs.indexOfFirst { it.first == s.lang }) { s.lang = langs[it].first; Voice.changedLanguage() } }), lp(top = 10))
        setup.addView(note("${s.name} understands commands in all three, and answers in English for now."))
    }

    private fun train() {
        if (!granted(Manifest.permission.RECORD_AUDIO)) return requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 9)
        val got = mutableListOf<FloatArray>(); samples = got; startedForTraining = !WakeService.running
        fun ask() { trainNote = "Say \"Hey ${Core.store.name}\" the way you normally would. ${got.size} of 5 heard." }
        ask()
        WakeService.training = { v -> if (samples === got) { got += v; if (got.size >= 5) { Core.store.voice = got.toList(); endTraining() } else ask(); drawSetup() } }
        if (startedForTraining) startWake() else drawSetup()
    }
    private fun endTraining() { if (samples == null) return; samples = null; WakeService.training = null; if (startedForTraining && Core.store.voice.isEmpty()) { Core.store.on = false; stopService(Intent(this, WakeService::class.java)) } else Voice.refresh() }
}
