package com.rentschler.anonzero

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

sealed class Cmd {
    data class Add(val list: String, val items: List<String>) : Cmd()
    data class Check(val list: String?, val item: String) : Cmd()
    data class Remove(val list: String?, val item: String) : Cmd()
    data class ReadList(val list: String) : Cmd()
    data class Clear(val list: String) : Cmd()
    data class Alarm(val at: LocalDateTime?) : Cmd()
    data class Timer(val seconds: Int?) : Cmd()
    data class Remind(val text: String?, val at: When) : Cmd()
    data class Event(val title: String?, val at: When) : Cmd()
    data class Agenda(val date: LocalDate) : Cmd()
    data class Call(val who: String) : Cmd()
    data class Message(val who: String, val body: String?) : Cmd()
    data class Open(val app: String) : Cmd()
    data class Light(val on: Boolean) : Cmd()
    object Time : Cmd()
    object Today : Cmd()
    object Chat : Cmd()
    object Status : Cmd()
    object Help : Cmd()
    object Hello : Cmd()
    object Thanks : Cmd()
    object Yes : Cmd()
    object No : Cmd()
    data class Unknown(val text: String) : Cmd()
}

/** What was understood about time. [at] is set only when both a day and an hour are known. */
data class When(val date: LocalDate? = null, val time: LocalTime? = null, val at: LocalDateTime? = null)

enum class Kind { ALARM, REMINDER, EVENT }

/** Understands short English, Tagalog/Taglish and Bisaya commands. Pure Kotlin, so it can be unit tested. */
class Parser(private val clock: () -> LocalDateTime = { LocalDateTime.now() }) {
    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    private val numbers = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "a" to 1, "an" to 1, "isang" to 1, "usa" to 1,
        "una" to 1, "dos" to 2, "tres" to 3, "kwatro" to 4, "kuwatro" to 4, "cuatro" to 4, "singko" to 5, "cinco" to 5, "sais" to 6, "seis" to 6, "sis" to 6,
        "siete" to 7, "syete" to 7, "otso" to 8, "ocho" to 8, "nwebe" to 9, "nuwebe" to 9, "nueve" to 9, "diyes" to 10, "dies" to 10, "diez" to 10, "onse" to 11, "once" to 11, "dose" to 12, "doce" to 12,
        "kinse" to 15, "quince" to 15, "bente" to 20, "veinte" to 20, "trenta" to 30, "treinta" to 30,
        "lima" to 5, "limang" to 5, "sampung" to 10, "napulo" to 10, "tatlong" to 3, "tulo" to 3, "dalawang" to 2, "duha" to 2,
    )
    private val num = "(\\d+|" + numbers.keys.sortedByDescending { it.length }.joinToString("|") + ")"
    private fun n(s: String) = s.toIntOrNull() ?: numbers[s.lowercase()] ?: 0

    private val days = mapOf(
        "monday" to 1, "lunes" to 1, "tuesday" to 2, "martes" to 2, "wednesday" to 3, "miyerkules" to 3, "miyerkoles" to 3, "merkules" to 3, "thursday" to 4, "huwebes" to 4, "webes" to 4,
        "friday" to 5, "biyernes" to 5, "byernes" to 5, "saturday" to 6, "sabado" to 6, "sunday" to 7, "domingo" to 7, "linggo" to 7,
    )
    private val months = mapOf(
        "january" to 1, "jan" to 1, "enero" to 1, "february" to 2, "feb" to 2, "pebrero" to 2, "march" to 3, "marso" to 3, "april" to 4, "apr" to 4, "abril" to 4, "may" to 5, "mayo" to 5,
        "june" to 6, "hunyo" to 6, "july" to 7, "hulyo" to 7, "august" to 8, "aug" to 8, "agosto" to 8, "september" to 9, "sept" to 9, "setyembre" to 9, "october" to 10, "oct" to 10, "oktubre" to 10,
        "november" to 11, "nov" to 11, "nobyembre" to 11, "december" to 12, "dec" to 12, "disyembre" to 12,
    )
    private val month = "(" + months.keys.sortedByDescending { it.length }.joinToString("|") + ")"
    private val unit = "(minutes?|mins?|minutos?|minuto|hours?|hrs?|oras|seconds?|secs?|segundo)"
    private fun secs(count: Int, u: String) = count * when {
        u.startsWith("h", true) || u.equals("oras", true) -> 3600
        u.startsWith("s", true) -> 1
        else -> 60
    }

    /** Removes the time words from [text] and returns the rest with what they meant. */
    fun time(text: String, kind: Kind, day: LocalDate? = null): Pair<String, When> {
        val now = clock()
        var t = " $text "
        fun take(p: String): MatchResult? = rx(p).find(t)?.also { t = t.removeRange(it.range).let { r -> r.substring(0, it.range.first) + " " + r.substring(it.range.first) } }

        take("\\b(?:in|after|within|sa loob ng|pagkatapos ng|makalipas ang|human sa|sulod sa)\\s+(?:half an hour|kalahating oras)\\b")?.let { return t to now.plusMinutes(30).full() }
        (take("\\b(?:in|after|within|sa loob ng|pagkatapos ng|makalipas ang|human sa|sulod sa)\\s+$num\\s*(?:ka |na |ng )?\\s*$unit\\b")
            ?: take("\\b$num\\s*(?:ka |na |ng )?\\s*$unit\\s+(?:from now|mula ngayon|gikan karon)\\b"))
            ?.let { return t to now.plusSeconds(secs(n(it.groupValues[1]), it.groupValues[2]).toLong()).full() }

        var date: LocalDate? = null
        var part = 0 // 1 morning, 2 afternoon, 3 evening, 4 noon, 5 midnight
        val today = now.toLocalDate()
        when {
            take("\\b(?:the )?day after tomorrow\\b|\\bsa makalawa\\b|\\bsunod ugma\\b") != null -> date = today.plusDays(2)
            take("\\b(?:tomorrow|bukas|ugma)\\b") != null -> date = today.plusDays(1)
            take("\\b(?:tonight|mamayang gabi|ngayong gabi|karong gabii|unyang gabii)\\b") != null -> { date = today; part = 3 }
            take("\\b(?:mamayang|ngayong|karong|unyang) (?:hapon)\\b") != null -> { date = today; part = 2 }
            take("\\b(?:for |later )?(?:today|ngayong araw|karong adlawa|ngayon|karon)\\b") != null -> date = today
        }
        if (date == null) take("\\b(?:(?:on|this|next|sa|sa susunod na|ngayong|karong|sunod) )?(${days.keys.joinToString("|")})\\b")?.let {
            date = today.with(TemporalAdjusters.next(DayOfWeek.of(days[it.groupValues[1].lowercase()]!!)))
        }
        if (date == null) {
            fun md(m: String, d: Int, y: String): LocalDate? = runCatching {
                val r = LocalDate.of(y.toIntOrNull() ?: today.year, months[m.lowercase()]!!, d)
                if (y.isEmpty() && r.isBefore(today)) r.plusYears(1) else r
            }.getOrNull()
            take("\\b(?:on |sa )?$month\\.? (\\d{1,2})(?:st|nd|rd|th)?(?:,? (20\\d\\d))?\\b(?!:)")?.let { date = md(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3]) }
                ?: take("\\b(?:on |sa )?(?:the |ika-?)?(\\d{1,2})(?:st|nd|rd|th)? (?:of |ng |sa )?$month(?:,? (20\\d\\d))?\\b")?.let { date = md(it.groupValues[2], it.groupValues[1].toInt(), it.groupValues[3]) }
        }

        if (date == null) date = day

        when {
            take("\\b(?:at |by )?midnight\\b|\\b(?:sa |ng )?hatinggabi\\b|\\b(?:sa )?tungang gabii\\b") != null -> part = 5
            take("\\b(?:at |by )?(?:12 )?noon\\b|\\b(?:sa |ng )?tanghali\\b|\\b(?:sa )?udto\\b") != null -> part = 4
            take("\\b(?:in the |this |sa |ng |nang |tong )?(?:morning|umaga|buntag)\\b") != null -> part = 1
            take("\\b(?:in the |this |sa |ng |nang |tong )?(?:afternoon|hapon)\\b") != null -> part = 2
            take("\\b(?:in the |this |at |sa |ng |nang |tong )?(?:evening|night|gabii|gabi)\\b") != null -> part = 3
        }

        var h = -1; var m = 0; var mark = ""
        val lead = "(?:at|by|for|around|ng|nang|sa|mga)"
        (take("\\b(?:$lead )?(?:alas|ala|alas-|ala-)[ -]?$num(?::(\\d\\d))?(?: (?:y |i )?(medya|kinse))?\\s*(am|pm)?\\b")?.let {
            h = n(it.groupValues[1]); m = it.groupValues[2].toIntOrNull() ?: when (it.groupValues[3].lowercase()) { "medya" -> 30; "kinse" -> 15; else -> 0 }; mark = it.groupValues[4]
        } ?: take("\\b(?:$lead )?(\\d{1,2})[:.](\\d\\d)\\s*(am|pm)?\\b")?.let { h = n(it.groupValues[1]); m = n(it.groupValues[2]); mark = it.groupValues[3] }
        ?: take("\\b(?:$lead )?half past $num\\b")?.let { h = n(it.groupValues[1]); m = 30 }
        ?: take("\\b(?:$lead )?$num\\s*(am|pm|o'?clock)\\b")?.let { h = n(it.groupValues[1]); mark = it.groupValues[2] }
        ?: take("\\b(?:at|by|for|around|ng|nang|mga) (\\d{1,2})\\b(?! (?:people|persons|pcs|pieces|kilos?))")?.let { h = n(it.groupValues[1]) }
        ?: (if (part in 1..4 || kind == Kind.ALARM) take("\\b(\\d{1,2})\\b")?.let { h = n(it.groupValues[1]) } else null))
        val clockTime: LocalTime?
        val vague: Boolean
        if (h < 0) {
            clockTime = when (part) { 4 -> LocalTime.NOON; 5 -> LocalTime.MIDNIGHT; else -> null }; vague = false
        } else {
            if (h > 23 || m > 59) return t to When(date)
            val pm = mark.equals("pm", true); val am = mark.equals("am", true)
            vague = !pm && !am && part == 0 && h in 1..12
            val hour = when {
                am -> h % 12
                pm -> if (h > 12) h else h % 12 + 12
                h > 12 || h == 0 -> h
                part == 1 -> h % 12
                part == 2 -> h % 12 + 12
                part == 3 -> if (h == 12) 0 else if (h < 5) h else h + 12
                part == 4 -> if (h == 12 || h < 4) h % 12 + 12 else h
                part == 5 -> h % 12
                kind == Kind.ALARM -> if (h in 4..11) h else h % 12 + 12
                else -> if (h in 7..11) h else h % 12 + 12
            }
            clockTime = LocalTime.of(hour, m)
        }
        if (clockTime == null) return t to When(date)
        var at = LocalDateTime.of(date ?: today, clockTime)
        if (part == 5 || (part == 3 && h == 12)) { if (date == null || date == today) { if (!at.isAfter(now)) at = at.plusDays(1) } }
        else if (vague && (date == null || date == today) && kind != Kind.EVENT) {
            val base = LocalDateTime.of(today, LocalTime.of(h % 12, m))
            at = listOf(base, base.plusHours(12), base.plusHours(24)).first { it.isAfter(now) }
        } else if (vague && !at.isAfter(now) && at.hour < 12 && at.plusHours(12).isAfter(now)) at = at.plusHours(12)
        if (date == null && !at.isAfter(now)) at = at.plusDays(1)
        return t to When(at.toLocalDate(), at.toLocalTime(), at)
    }
    private fun LocalDateTime.full() = When(toLocalDate(), toLocalTime(), this)

    private val listWord = "(?:(?:my |the |our |aking |akong |ating |atong )?(grocery list|groceries list|groceries|grocery|shopping list|to[- ]?do list|to[- ]?dos?|to do's|task list|tasks))"
    private fun listFor(w: String) = if (rx("grocer|shopping").containsMatchIn(w)) "groceries" else "todo"
    private val yes = "yes|yeah|yep|yup|sure|ok|okay|go ahead|do it|confirm|correct|please|oo|opo|sige|huo|tama|gawin mo|buhata|call|na|po".split("|")
    private val no = "no|nope|nah|cancel|stop|never mind|nevermind|don't|dont|hindi|huwag|wag|ayaw|dili|quiet|na|po|tama na".split("|")
    private fun only(t: String, words: List<String>, weak: Set<String>): Boolean {
        var r = " " + t.lowercase().replace(Regex("[^a-z' ]"), " ").replace(Regex(" +"), " ").trim() + " "
        var strong = false
        for (w in words.sortedByDescending { it.length }) while (r.contains(" $w ")) { r = r.replaceFirst(" $w ", " "); if (w !in weak) strong = true }
        return r.isBlank() && strong
    }

    fun clean(raw: String, name: String): String {
        var t = raw.trim().replace('’', '\'').replace(rx("\\b([ap])\\.\\s?m\\b\\.?"), "$1m").replace(rx("[?!.]+$"), "").replace(rx("[?!]"), " ")
        var before: String
        do {
            before = t
            t = t.trim().trimStart(',', ' ')
                .replace(rx("^(?:(?:hey|hi|hello|ok|okay|uy|oy) )?${Regex.escape(name)}\\b[,]?\\s*(?=\\S)"), "")
                .replace(rx("^(?:can|could|would|will) you (?:please )?(?:help me (?:to )?)?(?=\\S)"), "")
                .replace(rx("^(?:please|pls|palihug|pakiusap|help me(?: to)?|i want you to|i need you to|i want to|i need to|pwede (?:mo )?(?:ba )?(?:bang |ba nga )?|puwede (?:mo )?(?:ba )?(?:bang )?)\\s*(?=\\S)"), "")
                .replace(rx("^paki[- ]?(?=\\S)"), "")
        } while (t != before)
        return t.replace(rx("[, ]+(?:please|pls|po|palihug|thanks|thank you)$"), "").trim()
    }

    private fun tidy(s: String): String? {
        var t = s.replace(Regex("\\s+"), " ").trim(' ', ',', '-', ':')
        var before: String
        do {
            before = t
            t = t.replace(rx("^(?:to|for|about|that|na|nga|ng|og|ug|ang|ako|ko|sa|an?|the|my|new|this|it|and|called|titled|please|mo|kong|akong)(?: |$)"), "")
                .replace(rx("(?:^| )(?:to|for|on|at|by|in|sa|ng|na|nga|my|the|and|ko|please|po|with)$"), "").trim(' ', ',', '-', ':')
        } while (t != before)
        return t.ifBlank { null }
    }

    private fun items(s: String, list: String): List<String> {
        val parts = if (list == "todo") listOf(s) else s.split(rx("\\s*,\\s*|\\s+(?:and|plus|at|ug|og|saka|tsaka|pati)\\s+|\\s*&\\s*"))
        return parts.mapNotNull { p -> p.trim().replace(rx("^(?:and|some|an?|the|ang|yung|kang|ng|og|ug|to|na|pud|po)\\s+"), "").trim().ifBlank { null } }
            .filterNot { rx("^(?:this|these|it|ito|ni|kini)$").matches(it) }.map { it.replaceFirstChar(Char::uppercase) }
    }

    fun parse(raw: String, name: String = "Sofia"): Cmd {
        val t = clean(raw, name)
        fun has(p: String) = rx(p).containsMatchIn(t)
        fun m(p: String) = rx(p).find(t)
        if (only(t, no, setOf("na", "po"))) return Cmd.No
        if (only(t, yes, setOf("na", "po", "please", "call"))) return Cmd.Yes
        if (t.isBlank() || has("^(?:hello|hi|hey|kumusta|kamusta|musta|how are you|good (?:morning|afternoon|evening)|magandang \\w+|maayong \\w+)(?: (?:there|ka|po|doing|today|${Regex.escape(name)}))*$")) return Cmd.Hello
        if (has("^(?:thanks|thank you|salamat|daghang salamat|maraming salamat)\\b")) return Cmd.Thanks
        if (has("^(?:help|what can you do|what do you do|ano(?:ng)? (?:kaya|magagawa) mo|unsa(?:'?y)? (?:imong )?mahimo(?: nimo)?)\\b")) return Cmd.Help
        if (has("^(?:status|any updates?|what did you do|what have you done|what's done|update me|ano na(?:ng)? nagawa mo|unsa na'?y nahuman)\\b")) return Cmd.Status
        if (has("\\bwhat(?:'s| is)? ?(?:the )?time\\b|\\banong oras\\b|\\bunsa(?:ng)? (?:nang )?(?:oras|orasa)\\b")) return Cmd.Time
        if (has("^what(?:'s| is)? ?(?:the )?(?:day|date)\\b|^what(?:'s| is) today|\\banong (?:araw|petsa)\\b|\\bunsang? (?:adlaw|petsa)")) return Cmd.Today
        if (has("\\bi'?m (?:so |really )?bored\\b|^(?:let's |let us )?(?:talk|chat)(?: to me| with me)?$|\\bask claude\\b|\\btalk to claude\\b|nabobored|na-?bored|nababagot|gilaay|kausapin mo ako|storya ta|kwentuhan")) return Cmd.Chat
        if (has("\\b(?:flashlight|flash light|torch|plaslayt)\\b")) return Cmd.Light(!has("\\b(?:off|patay|patayin|palonga|i-?off)\\b"))

        val ask = has("^(?:what|what's|whats|which|how many|ano|anong|unsa|unsay|unsa'y|show|read|tell me|check my|do i|am i|may |meron|naa|naay|basahin|basaha|ipakita)")
        val lw = m("(?:\\b(?:to|on|in|from|sa|into|for|off) )?$listWord\\b")
        val alter = has("\\b(?:check off|cross off|mark|tick off|remove|delete|take off|tanggalin|alisin|tangtanga|kuhaa|burahin|clear|empty|limpyohi)\\b")
        if (lw != null && !has("^remind|\\balarm\\b")) {
            val list = listFor(lw.groupValues[1])
            if (has("\\b(?:clear|empty|delete all|remove all|erase|limpyohi)\\b") && !has("\\bfrom\\b")) return Cmd.Clear(list)
            if (ask && !has("\\b(?:add|dagdag)\\b")) return Cmd.ReadList(list)
            val rest = t.removeRange(lw.range)
            if (alter) {
                val item = tidy(rest.replace(rx("\\b(?:check off|cross off|tick off|take off|mark|remove|delete|tanggalin|alisin|tangtanga|kuhaa|burahin|as done|done|mo|ang|yung|ang mga)\\b"), " "))
                if (item != null) return if (has("check off|cross off|tick off|mark")) Cmd.Check(list, item) else Cmd.Remove(list, item)
            }
            val verb = rx("\\b(?:i-?)?(?:add|put|include|write|note|list|idagdag|dagdagan|dagdag|idugang|dugangi|dugang|ilista|lista|ilagay|lagay|ibutang|butangi|butang|isulat|apil|iapil)(?: mo| nimo)?\\b")
            if (verb.containsMatchIn(rest)) return Cmd.Add(list, items(rest.replaceFirst(verb, " ").replace(rx("^\\s*(?:ang|yung|ng|og)\\s"), " ").trim(), list))
            if (rest.isBlank()) return Cmd.ReadList(list)
        }
        m("^(?:check off|cross off|tick off|i (?:already )?(?:got|bought)|nabili ko na(?: ang| yung)?|napalit na(?: nako)?(?: ang)?|tapos na(?: ang| yung)?|human na(?: ang)?|i(?:'m| am) done with|i finished) (.+)")
            ?.let { return Cmd.Check(null, tidy(it.groupValues[1]) ?: return Cmd.Unknown(t)) }

        if (has("\\btimer\\b")) {
            val d = m("$num\\s*(?:ka |na |ng )?\\s*$unit\\b")
            return Cmd.Timer(if (has("half an hour")) 1800 else d?.let { secs(n(it.groupValues[1]), it.groupValues[2]) })
        }
        m("\\b(?:remind me|reminder|i-?remind(?: mo)?(?: ako| ko)?|ipaalala(?: mo)?(?: sa akin)?|paalalahanan(?: mo)?(?: ako)?|paalala|pahinumdumi(?: ko)?|pahinumdom(?: ko| nako)?)\\b")?.let { r ->
            val (rest, w) = time(t.removeRange(r.range), Kind.REMINDER)
            return Cmd.Remind(tidy(rest.replace(rx("^\\s*(?:set|create|add|make)\\b"), " ").replace(rx("^\\s*(?:up|a|an)\\b"), " "))?.replaceFirstChar(Char::uppercase), w)
        }
        if (has("\\balarm\\b|\\bmag-?alarm\\b|\\bwake me\\b|\\bgisingin mo\\b|\\bpukawa\\b|\\bpukawon\\b")) return Cmd.Alarm(time(t.replace(rx("\\balarm(?:a)?\\b"), " "), Kind.ALARM).second.at)

        m("^(?:text|message|i-?text(?: mo)?|i-?message(?: mo)?|send (?:an? )?(?:text|message|sms) to|send (?:an? )?(?:text|message|sms)|magtext(?: ka)?(?: kay| sa)?|mag-?text(?: ka)?|padalhan(?: mo)?(?: ng text)?|padad-?i(?: og text)?) (?:(?:si|kay|ni|to|sa|kang) )?(.+)")?.let {
            val rest = it.groupValues[1]
            val s = rx("^(.+?)(?:,? (?:saying|say|that says|and say|and tell (?:him|her|them)|to say|that|na|nga|sabihin mong?|ingna nga|ingna)|:|,) (.+)$").find(rest)
            return if (s != null) Cmd.Message(s.groupValues[1].trim(), s.groupValues[2].trim()) else Cmd.Message(rest.trim(), null)
        }
        m("^(?:call|phone|ring|dial|tawagan(?: mo)?|tawagi|tawag(?: ka)?(?: sa)?|i-?call(?: mo)?) (?:(?:si|kay|ang|ni|kang|sa|to|up) )?(.+)")?.let { return Cmd.Call(it.groupValues[1].replace(rx("^my "), "").trim()) }
        m("^(?:open|launch|start|run|go to|buksan(?: mo)?|bukas(?: mo)? ang|buksi|abrihi|ablihi|i-?open(?: mo)?|sudla) (?:(?:up|the|my|ang|yung|si) )*(.+?)(?: app| application)?$")?.let { return Cmd.Open(it.groupValues[1].trim()) }

        val cal = "\\b(?:schedule|calendar|kalendaryo|iskedyul|agenda|appointments?|meetings?|events?|plans|lakad)\\b"
        if (has(cal) || has("^book\\b")) {
            if (ask) return Cmd.Agenda(time(t, Kind.EVENT).second.date ?: clock().toLocalDate())
            val (rest, w) = time(t, Kind.EVENT)
            val title = tidy(rest.replace(rx("\\b(?:to|on|in|sa|into)? ?(?:my |the |aking |akong )?(?:schedule|calendar|kalendaryo|iskedyul|agenda)\\b(?: mo| ko)?"), " ")
                .replace(rx("^\\s*(?:i-?)?(?:add|put|set|create|make|book|schedule|idagdag|dagdag|ilagay|ibutang|butang|idugang|dugang|maglagay|magset|set up)(?: up| mo)?\\b"), " ")
                .replace(rx("\\bfor the day\\b|\\bthis\\b|\\bnew event\\b|\\ban event\\b"), " "))
            return Cmd.Event(title?.replaceFirstChar(Char::uppercase), w)
        }
        return Cmd.Unknown(t)
    }
}
