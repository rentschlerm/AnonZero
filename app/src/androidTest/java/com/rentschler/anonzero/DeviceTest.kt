package com.rentschler.anonzero

import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val app = ins.targetContext
    private fun sound(n: String): FloatArray { val b = ByteBuffer.wrap(ins.context.assets.open("$n.pcm").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); return FloatArray(b.remaining()) { b.get(it) / 32768f } }
    private fun Wake.hear(n: String): FloatArray? { reset(); val s = sound(n); var i = 0; while (i + 1600 <= s.size) { feed(s.copyOfRange(i, i + 1600))?.let { return it }; i += 1600 }; return null }

    @Test fun hearsNameAndKnowsOwner() {
        val w = Wake(app.assets, "Sofia")
        val owner = (0..4).mapNotNull { w.hear("teach$it") }.map(w::print); assertTrue("taught ${owner.size}", owner.size >= 3)
        val mine = (0..7).map { w.hear("owner$it")?.let { s -> Wake.match(w.print(s), owner) } }
        val others = (0..7).map { w.hear("other$it")?.let { s -> Wake.match(w.print(s), owner) } }
        Log.i("RESULT", "owner $mine others $others")
        val got = mine.filterNotNull(); assertTrue("owner $mine", got.size >= 5 && got.count { it >= .58f } >= got.size * .75); assertTrue("others $others", others.count { it != null && it >= .58f } <= 1); assertTrue("heard others ${others}", others.count { it != null } >= 6)
        (0..2).forEach { assertEquals(null, w.hear("talk$it")) }
        val t = System.nanoTime(); w.hear("talk0"); Log.i("RESULT", "speed ${(System.nanoTime() - t) / 1e9 / (sound("talk0").size / 16000.0)} of real time"); w.release()
        Wake.NAMES.forEach { Wake(app.assets, it).release() }
    }
    @Test fun addsAndReadsCalendar() {
        val u = Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true").appendQueryParameter(Calendars.ACCOUNT_NAME, "t").appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
        app.contentResolver.insert(u, ContentValues().apply { put(Calendars.ACCOUNT_NAME, "t"); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL); put(Calendars.NAME, "t"); put(Calendars.CALENDAR_DISPLAY_NAME, "Test"); put(Calendars.CALENDAR_ACCESS_LEVEL, 700); put(Calendars.OWNER_ACCOUNT, "t"); put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1) })
        val day = LocalDate.now().plusDays(1)
        assertTrue(Core.assistant.handle("add dentist to my calendar tomorrow at 3 pm").say.startsWith("Add Dentist")); assertEquals(0, Core.phone.events(day).size)
        val r = Core.assistant.handle("yes").say; assertTrue(r, r.startsWith("Done"))
        assertEquals(listOf(CalEvent("Dentist", day.atTime(15, 0), false)), Core.phone.events(day))
        assertTrue(Core.assistant.handle("what's on my schedule tomorrow").say.contains("Dentist at 3 PM"))
    }
    @Test fun reminderFires() {
        Core.phone.remind("Drink water", LocalDateTime.now().plusSeconds(4)); assertEquals(1, Core.store.reminders().size)
        for (i in 0..40) { if (Core.store.reminders().isEmpty()) break; Thread.sleep(500) }
        assertEquals(0, Core.store.reminders().size); assertTrue(Core.store.recent().any { it.contains("Drink water") })
    }
}
