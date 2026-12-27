package com.rentschler.anonzero

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AssistantTest {
    private var now = LocalDateTime.of(2026, 12, 27, 11, 0) // a Sunday
    private val did = mutableListOf<String>()
    private val store = object : Lists {
        val l = mutableListOf<Item>(); var n = 0; val logs = mutableListOf<String>()
        override fun all() = l.toList()
        override fun add(list: String, text: String) { l += Item("${n++}", list, text, false) }
        override fun setDone(id: String, done: Boolean) { l.replaceAll { if (it.id == id) it.copy(done = done) else it } }
        override fun remove(id: String) { l.removeAll { it.id == id } }
        override fun log(text: String) { logs += text }
        override fun recent() = logs.reversed()
    }
    private val phone = object : Phone {
        override fun contacts() = listOf(Contact("Ana Cruz", "09170000001"), Contact("Ana Reyes", "09170000002"), Contact("Mama", "09170000003"), Contact("Kirby", "09170000004"))
        override fun apps() = listOf(AppInfo("Facebook", "fb"), AppInfo("Messenger", "ms"), AppInfo("Bolsa PH", "bolsa"), AppInfo("Rice & Shine", "rice"), AppInfo("YouTube", "yt"))
        override fun open(app: AppInfo) { did += "open ${app.pkg}" }
        override fun call(c: Contact) { did += "call ${c.number}" }
        override fun draft(c: Contact, body: String) { did += "draft ${c.name}: $body" }
        override fun alarm(at: LocalDateTime) { did += "alarm $at" }
        override fun timer(seconds: Int) { did += "timer $seconds" }
        override fun remind(text: String, at: LocalDateTime) { did += "remind $text $at" }
        override fun addEvent(title: String, start: LocalDateTime): String { did += "event $title $start"; return "Google" }
        override fun events(day: LocalDate) = listOf(CalEvent("Team call", day.atTime(14, 0), false)).also { did += "agenda $day" }
        override fun light(on: Boolean) { did += "light $on" }
        override fun openChat() { did += "chat" }
    }
    private val a = Assistant(phone, store) { now }
    private fun say(vararg t: String): String { did.clear(); var r = ""; t.forEach { r = a.handle(it).say }; return r }
    private fun does(want: String, vararg t: String) { val r = say(*t); assertEquals("${t.toList()} -> $r", want, did.joinToString("|")) }
    private fun items(l: String) = store.l.filter { it.list == l && !it.done }.map { it.text }
    private fun adds(l: String, want: List<String>, t: String) { store.l.clear(); val r = say(t); assertEquals("$t -> $r", want, items(l)) }

    @Test fun groceries() {
        adds("groceries", listOf("Eggs", "Rice"), "Hey Elena, can you help me add eggs and rice to groceries")
        adds("groceries", listOf("Milk", "Bread", "Coffee"), "add milk, bread and coffee to my grocery list please")
        adds("groceries", listOf("Itlog", "Bigas"), "pakidagdag ang itlog at bigas sa grocery")
        adds("groceries", listOf("Gatas"), "i-add mo ang gatas sa groceries")
        adds("groceries", listOf("Itlog", "Bugas"), "palihug idugang ang itlog ug bugas sa grocery list")
        adds("todo", listOf("Wash the car and feed the dog"), "add wash the car and feed the dog to my to-do list")
        store.l.clear(); say("add this to groceries", "soap and shampoo"); assertEquals(listOf("Soap", "Shampoo"), items("groceries"))
        assertTrue(say("what's on my grocery list").contains("Soap and Shampoo"))
        say("remove soap from groceries"); assertEquals(listOf("Shampoo"), items("groceries"))
        say("I bought shampoo"); assertEquals(emptyList<String>(), items("groceries"))
        say("add eggs to groceries"); say("clear my groceries"); assertEquals(1, items("groceries").size); say("yes"); assertEquals(0, items("groceries").size)
    }
    @Test fun alarms() {
        does("alarm 2026-12-28T06:00", "set an alarm for 6 a.m.")
        does("alarm 2026-12-28T06:30", "wake me up tomorrow at 6:30")
        does("alarm 2026-12-28T05:00", "gisingin mo ako bukas ng alas singko ng umaga")
        does("alarm 2026-12-28T05:30", "pukawa ko ugma alas singko y medya sa buntag")
        does("alarm 2026-12-27T15:00", "set an alarm at 3")
        does("alarm 2026-12-28T07:00", "set an alarm", "7 am")
        does("timer 600", "set a timer for 10 minutes"); does("timer 300", "timer limang minuto"); does("timer 1800", "set a timer for half an hour")
    }
    @Test fun reminders() {
        does("remind Call mom 2026-12-27T17:00", "remind me to call mom at 5 pm")
        does("remind Drink water 2026-12-27T11:20", "remind me to drink water in 20 minutes")
        does("remind Feed the dog 2026-12-27T19:00", "remind me at 7 tonight to feed the dog")
        does("remind Uminom ng gamot 2026-12-27T20:00", "ipaalala mo sa akin na uminom ng gamot mamayang gabi ng 8")
        does("remind Mopalit og bugas 2026-12-28T15:00", "pahinumdumi ko nga mopalit og bugas ugma alas tres sa hapon")
        does("remind Pay rent 2026-12-28T09:00", "remind me to pay rent tomorrow", "9 am")
        does("remind Pay rent 2026-12-28T09:00", "remind me to pay rent tomorrow", "9")
    }
    @Test fun calendar() {
        does("", "add dentist to my calendar tomorrow at 3")
        does("event Dentist 2026-12-28T15:00", "add dentist to my calendar tomorrow at 3", "yes")
        does("event Meeting with Kirby 2027-01-01T10:00", "schedule a meeting with Kirby on Friday at 10 am", "sige")
        does("event Gym 2026-12-27T18:00", "can you help me add this to my schedule for the day", "gym at 6 pm", "oo")
        does("event Dentist 2026-12-30T14:30", "put dentist on my calendar on December 30 at 2:30 p.m.", "go ahead")
        does("", "add dentist to my calendar tomorrow at 3", "hindi"); does("", "add dentist to my calendar tomorrow at 3", "yes but make it 4")
        does("agenda 2026-12-28", "what's on my schedule tomorrow"); does("agenda 2026-12-27", "ano ang schedule ko ngayon"); does("agenda 2026-12-28", "unsa akong schedule ugma"); does("agenda 2026-12-27", "do I have any meetings today")
    }
    @Test fun callsAndTexts() {
        does("", "call mama"); does("call 09170000003", "tawagan mo si Mama", "oo"); does("call 09170000003", "tawagi si mama", "huo")
        does("call 09170000002", "call Ana", "Ana Reyes", "yes"); does("", "call Ana", "Ana Reyes", "no")
        does("draft Kirby: I'm on my way", "text Kirby saying I'm on my way"); does("draft Kirby: Running late", "text Kirby running late")
        does("draft Mama: Uuwi na ako", "i-text mo si mama na uuwi na ako"); does("draft Mama: See you", "send a message to mama", "see you")
        assertTrue(say("call Bartolome").contains("couldn't find"))
    }
    @Test fun appsAndMore() {
        does("open fb", "open Facebook"); does("open bolsa", "buksan mo ang Bolsa PH app"); does("open rice", "open rice and shine"); does("open yt", "ablihi ang youtube"); does("open ms", "launch messenger")
        does("light true", "turn on the flashlight"); does("light false", "turn off the flashlight")
        does("chat", "I'm bored"); does("chat", "let's chat")
        assertEquals("It's 11 AM.", say("anong oras na")); assertTrue(say("what's the date").contains("Sunday"))
        assertTrue(say("purple monkey dishwasher").contains("I heard")); does("", "yes")
    }
    @Test fun oldQuestionsExpire() { did.clear(); a.handle("call mama"); now = now.plusMinutes(5); a.handle("yes"); assertEquals(emptyList<String>(), did) }
    @Test fun pastTimesAreRefused() { does("", "remind me to eat today at 8 am") }
}
