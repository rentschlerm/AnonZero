package com.rentschler.anonzero

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Contact(val name: String, val number: String)
data class AppInfo(val label: String, val pkg: String)
data class Item(val id: String, val list: String, val text: String, val done: Boolean)
data class CalEvent(val title: String, val at: LocalDateTime, val allDay: Boolean)

/** Everything the assistant can do on the phone. Functions throw [CantDo] with words to say when they fail. */
interface Phone {
    fun contacts(): List<Contact>
    fun apps(): List<AppInfo>
    fun open(app: AppInfo)
    fun call(c: Contact)
    fun draft(c: Contact, body: String)
    fun alarm(at: LocalDateTime)
    fun timer(seconds: Int)
    fun remind(text: String, at: LocalDateTime)
    fun addEvent(title: String, start: LocalDateTime): String
    fun events(day: LocalDate): List<CalEvent>
    fun light(on: Boolean)
    fun openChat()
}
class CantDo(message: String) : Exception(message)

interface Lists {
    fun all(): List<Item>
    fun add(list: String, text: String)
    fun setDone(id: String, done: Boolean)
    fun remove(id: String)
    fun log(text: String)
    fun recent(): List<String>
}

/** [listen] means a reply is expected, so the microphone opens again without the name. */
data class Reply(val say: String, val listen: Boolean = false)

/** Turns words into actions and holds one open question at a time. */
class Assistant(private val phone: Phone, private val lists: Lists, private val clock: () -> LocalDateTime = { LocalDateTime.now() }) {
    var name = "Sofia"
    val parser = Parser(clock)

    private sealed class Open {
        class Confirm(val run: () -> String) : Open()
        class Pick(val options: List<Contact>, val then: (Contact) -> Reply) : Open()
        class Slot(val then: (String) -> Reply) : Open()
    }
    private var open: Open? = null
    private var openedAt: LocalDateTime? = null
    val waiting get() = open is Open.Confirm

    private fun ask(text: String, o: Open): Reply { open = o; openedAt = clock(); return Reply(text, true) }
    private fun confirm(text: String, run: () -> String) = ask(text, Open.Confirm(run))

    /** Picks the first guess from the recognizer that means something. */
    fun choose(guesses: List<String>): String = if (open is Open.Slot || open is Open.Pick) guesses.first() else guesses.firstOrNull { parser.parse(it, name) !is Cmd.Unknown } ?: guesses.first()

    @Synchronized fun handle(text: String): Reply = try { step(text) } catch (e: CantDo) { open = null; Reply(e.message ?: "I couldn't do that.") }

    private fun step(text: String): Reply {
        val o = open.takeIf { openedAt?.plusMinutes(2)?.isAfter(clock()) == true }
        open = null
        val c = parser.parse(text, name)
        if (o != null) {
            if (c is Cmd.No) return Reply("Okay, I won't.")
            when (o) {
                is Open.Confirm -> if (c is Cmd.Yes) return Reply(o.run()) else if (c is Cmd.Unknown) { return ask("Sorry, was that a yes or a no?", o) }
                is Open.Pick -> { o.options.filter { like(text, it.name) >= 0.6 }.let { m -> if (m.size == 1) return o.then(m[0]) }
                    when { Regex("\\b(first|una|1)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> return o.then(o.options[0])
                        Regex("\\b(second|ikaduha|pangalawa|2)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) && o.options.size > 1 -> return o.then(o.options[1]) } }
                is Open.Slot -> return o.then(text)
            }
        }
        return run(c)
    }

    private fun done(log: String, say: String): Reply { lists.log(log); return Reply(say) }

    private fun run(c: Cmd): Reply = when (c) {
        is Cmd.Add -> if (c.items.isEmpty()) ask("What should I add to ${label(c.list)}?", Open.Slot { t -> add(c.list, if (c.list == "todo") listOf(t) else t.split(Regex("\\s*,\\s*|\\s+(?:and|at|ug|og)\\s+", RegexOption.IGNORE_CASE))) }) else add(c.list, c.items)
        is Cmd.ReadList -> lists.all().filter { it.list == c.list && !it.done }.let { l ->
            Reply(if (l.isEmpty()) "Your ${label(c.list)} list is empty." else "You have ${l.size} on ${label(c.list)}: ${join(l.map { it.text })}.") }
        is Cmd.Check -> find(c.list, c.item).let { lists.setDone(it.id, true); done("Checked off ${it.text}", "Checked off ${it.text}.") }
        is Cmd.Remove -> find(c.list, c.item).let { lists.remove(it.id); done("Removed ${it.text}", "Removed ${it.text} from ${label(it.list)}.") }
        is Cmd.Clear -> { val n = lists.all().filter { it.list == c.list }
            if (n.isEmpty()) Reply("It's already empty.") else confirm("That deletes all ${n.size} items on ${label(c.list)}. Should I?") { n.forEach { lists.remove(it.id) }; lists.log("Cleared ${label(c.list)}"); "Done. ${label(c.list).replaceFirstChar(Char::uppercase)} is empty." } }
        is Cmd.Alarm -> if (c.at == null) ask("What time should I set the alarm for?", Open.Slot { t -> val w = parser.time(parser.clean(t, name), Kind.ALARM).second.at
            if (w == null) Reply("I didn't catch a time, so no alarm was set.") else alarm(w) }) else alarm(c.at)
        is Cmd.Timer -> if (c.seconds == null || c.seconds !in 1..86400) Reply("Tell me how long, like: set a timer for ten minutes.") else { phone.timer(c.seconds); done("Timer for ${span(c.seconds)}", "Timer started for ${span(c.seconds)}.") }
        is Cmd.Remind -> remind(c.text, c.at)
        is Cmd.Event -> event(c.title, c.at)
        is Cmd.Agenda -> phone.events(c.date).let { l -> val d = day(c.date)
            Reply(if (l.isEmpty()) "Nothing on your calendar $d." else "You have ${l.size} $d: ${join(l.take(6).map { it.title + if (it.allDay) ", all day" else " at " + hour(it.at) })}${if (l.size > 6) ", and ${l.size - 6} more" else ""}.") }
        is Cmd.Call -> contact(c.who) { p -> confirm("Call ${p.name}${if (p.name == p.number) "" else ", number ending ${p.number.filter(Char::isDigit).takeLast(4).toList().joinToString(" ")}"}?") { phone.call(p); lists.log("Called ${p.name}"); "Calling ${p.name}." } }
        is Cmd.Message -> message(c)
        is Cmd.Open -> { val a = phone.apps().map { it to like(c.app, it.label) }.filter { it.second >= 0.7 }.maxByOrNull { it.second }?.first
            if (a == null) Reply("I couldn't find an app called ${c.app}.") else { phone.open(a); done("Opened ${a.label}", "Opening ${a.label}.") } }
        is Cmd.Light -> { phone.light(c.on); Reply(if (c.on) "Flashlight on." else "Flashlight off.") }
        Cmd.Time -> Reply("It's ${hour(clock())}.")
        Cmd.Today -> Reply("It's ${clock().format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH))}.")
        Cmd.Chat -> { phone.openChat(); Reply("Opening our chat. Tap the circle there and talk to me.") }
        Cmd.Status -> lists.recent().let { Reply(if (it.isEmpty()) "I haven't done anything yet today." else "Here's what I did last: ${join(it.take(4))}.") }
        Cmd.Help -> Reply("I can add groceries and to-dos, set alarms, timers and reminders, read or add to your calendar, call, draft texts, open apps and turn on the flashlight. If you want to talk, say you're bored.")
        Cmd.Hello -> Reply("Hi! What can I do for you?", true)
        Cmd.Thanks -> Reply("Anytime.")
        Cmd.Yes, Cmd.No -> Reply("Okay.")
        is Cmd.Unknown -> Reply("I heard: ${c.text}. I can't do that one yet. Say help to hear what I can do, or say let's chat to ask Claude.")
    }

    private fun label(l: String) = if (l == "todo") "to-do" else "groceries"
    private fun add(list: String, raw: List<String>): Reply {
        val new = raw.map { it.trim().replaceFirstChar(Char::uppercase) }.filter { it.isNotEmpty() }
        if (new.isEmpty()) return Reply("I didn't catch what to add.")
        val have = lists.all().filter { it.list == list && !it.done }.map { it.text.lowercase() }
        val fresh = new.filter { it.lowercase() !in have }
        if (fresh.isEmpty()) return Reply("${join(new)} ${if (new.size > 1) "are" else "is"} already on ${label(list)}.")
        fresh.forEach { lists.add(list, it) }
        return done("Added ${join(fresh)} to ${label(list)}", "Added ${join(fresh)} to ${label(list)}.")
    }
    private fun find(list: String?, q: String): Item = lists.all().filter { (list == null || it.list == list) && !it.done }.map { it to like(q, it.text) }.filter { it.second >= 0.6 }.maxByOrNull { it.second }?.first
        ?: throw CantDo("I couldn't find $q on your lists.")
    private fun alarm(at: LocalDateTime): Reply {
        if (!at.isAfter(clock())) return Reply("That time has already passed, so I didn't set it.")
        if (Duration.between(clock(), at).toHours() >= 24) return Reply("The clock app only takes alarms within a day. Ask me for a reminder instead.")
        phone.alarm(at); return done("Alarm for ${full(at)}", "Alarm set for ${full(at)}.")
    }
    private fun remind(text: String?, w: When): Reply {
        if (text == null) return ask("What should I remind you about?", Open.Slot { t -> val (r, w2) = parser.time(t, Kind.REMINDER); remind(r.trim().ifBlank { "Your reminder" }, if (w2.at != null) w2 else w) })
        if (w.at == null) return ask("When should I remind you?", Open.Slot { t -> slot(t, w, Kind.REMINDER)?.let { remind(text, it) } ?: Reply("I didn't catch a time, so I didn't set the reminder.") })
        if (!w.at.isAfter(clock())) return Reply("That time has already passed, so I didn't set it.")
        phone.remind(text, w.at); return done("Reminder for ${full(w.at)}: $text", "I'll remind you ${full(w.at)}: $text.")
    }
    private fun event(title: String?, w: When): Reply {
        if (title == null) return ask("What should I put on your calendar${if (w.at == null) ", and when" else ""}?", Open.Slot { t ->
            val (r, w2) = parser.time(parser.clean(t, name), Kind.EVENT); event(r.replace(Regex("\\s+"), " ").trim(' ', ',').replace(Regex(" (?:at|on|sa|ng)$"), "").ifBlank { "Event" }.replaceFirstChar(Char::uppercase), if (w2.at != null || w2.date != null) w2 else w) })
        if (w.at == null) return ask("What ${if (w.date == null) "day and " else ""}time is $title?", Open.Slot { t -> slot(t, w, Kind.EVENT)?.let { event(title, it) } ?: Reply("I didn't catch a time, so nothing was added.") })
        if (!w.at.isAfter(clock())) return Reply("That time has already passed, so I didn't add it.")
        return confirm("Add $title ${full(w.at)}, for one hour?") { val where = phone.addEvent(title, w.at); lists.log("Added to calendar: $title, ${full(w.at)}"); "Done. $title is on your $where calendar ${full(w.at)}." }
    }
    /** Reads an answer such as "3 pm" or "alas tres", keeping a day that was already given. */
    private fun slot(t: String, had: When, k: Kind): When? {
        val said = parser.clean(t, name); val prefix = if (Regex("^\\d{1,2}$").matches(said)) "at " else ""
        return parser.time(prefix + said, k, had.date).second.takeIf { it.at != null }
    }

    private fun contact(q: String, then: (Contact) -> Reply): Reply {
        val digits = q.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && q.none { it.isLetter() }) return then(Contact(digits, digits))
        val best = rank(q)
        return when { best.isEmpty() -> Reply("I couldn't find $q in your contacts.")
            best.size == 1 -> then(best[0])
            else -> ask("I found ${join(best.take(4).map { it.name + if (best.count { b -> b.name == it.name } > 1) " ending " + it.number.takeLast(2) else "" }, "or")}. Which one?", Open.Pick(best.take(4), then)) }
    }
    private fun rank(q: String): List<Contact> {
        val s = phone.contacts().distinctBy { it.name to it.number.filter(Char::isDigit).takeLast(9) }.map { it to like(q, it.name) }.filter { it.second >= 0.75 }
        val top = s.maxOfOrNull { it.second } ?: return emptyList()
        return s.filter { it.second >= top - 0.01 }.map { it.first }
    }
    private fun message(c: Cmd.Message): Reply {
        var who = c.who; var body = c.body
        if (body == null) { val w = who.split(" ")
            for (n in minOf(3, w.size - 1) downTo 1) if (rank(w.take(n).joinToString(" ")).isNotEmpty()) { who = w.take(n).joinToString(" "); body = w.drop(n).joinToString(" "); break } }
        return contact(who) { p -> if (body == null) ask("What should I say to ${p.name}?", Open.Slot { t -> draft(p, t) }) else draft(p, body) }
    }
    private fun draft(p: Contact, body: String): Reply { phone.draft(p, body.replaceFirstChar(Char::uppercase)); return done("Drafted a text to ${p.name}", "Your text to ${p.name} is ready. Check it and tap send.") }

    companion object {
        private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), "").trim()
        private fun lev(a: String, b: String): Int { var r = IntArray(b.length + 1) { it }
            for (i in 1..a.length) { val n = IntArray(b.length + 1); n[0] = i; for (j in 1..b.length) n[j] = minOf(r[j] + 1, n[j - 1] + 1, r[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); r = n }; return r[b.length] }
        private fun sim(a: String, b: String) = if (a.isEmpty() || b.isEmpty()) 0.0 else 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)
        /** 0 to 1: how well what was said matches a name. A full match beats a match on one word of it. */
        fun like(said: String, name: String): Double {
            val a = norm(said); val b = norm(name); if (a.isEmpty() || b.isEmpty()) return 0.0
            if (a == b) return 1.0
            val joined = sim(a.replace(" ", ""), b.replace(" ", ""))
            val bw = b.split(Regex(" +")); val each = a.split(Regex(" +")).map { x -> bw.maxOf { sim(x, it) } }
            val words = if (each.all { it >= 0.75 }) each.average() * 0.95 else 0.0
            return maxOf(joined, words)
        }
        fun join(l: List<String>, w: String = "and") = when (l.size) { 0 -> ""; 1 -> l[0]; 2 -> "${l[0]} $w ${l[1]}"; else -> l.dropLast(1).joinToString(", ") + ", $w " + l.last() }
        fun hour(t: LocalDateTime): String = t.format(DateTimeFormatter.ofPattern(if (t.minute == 0) "h a" else "h:mm a", Locale.ENGLISH))
        fun span(s: Int) = listOf(s / 3600 to "hour", s % 3600 / 60 to "minute", s % 60 to "second").filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}${if (it.first > 1) "s" else ""}" }
    }
    private fun day(d: LocalDate) = when (d) { clock().toLocalDate() -> "today"; clock().toLocalDate().plusDays(1) -> "tomorrow"; else -> "on " + d.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH)) }
    private fun full(t: LocalDateTime) = "${day(t.toLocalDate())} at ${hour(t)}"
}
