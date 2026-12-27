package com.rentschler.anonzero

import android.Manifest
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class AndroidPhone(private val c: Context, private val store: Store) : Phone {
    private fun need(perm: String, what: String) { if (c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) throw CantDo("I need permission for $what first. Open my Setup page and allow it.") }
    private fun start(i: Intent, unlocked: Boolean = true) {
        if (!Core.visible && !Settings.canDrawOverlays(c)) throw CantDo("Android won't let me open things from the background yet. Open my Setup page and allow display over other apps.")
        if (unlocked && c.getSystemService(KeyguardManager::class.java).isKeyguardLocked) throw CantDo("Unlock your phone first, then ask me again.")
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { throw CantDo("Your phone has no app that can do that.") }
    }

    override fun contacts(): List<Contact> {
        need(Manifest.permission.READ_CONTACTS, "contacts")
        val p = ContactsContract.CommonDataKinds.Phone.CONTENT_URI; val out = mutableListOf<Contact>()
        c.contentResolver.query(p, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { while (it.moveToNext()) out += Contact(it.getString(0) ?: continue, it.getString(1) ?: continue) }
        return out
    }
    override fun apps() = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { AppInfo(it.loadLabel(c.packageManager).toString(), it.activityInfo.packageName) }.filter { it.pkg != c.packageName }.distinct()
    override fun open(app: AppInfo) = start(c.packageManager.getLaunchIntentForPackage(app.pkg) ?: throw CantDo("I couldn't open ${app.label}."))
    override fun call(c: Contact) {
        need(Manifest.permission.CALL_PHONE, "phone calls")
        try { this.c.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", c.number, null), null) } catch (e: Exception) { throw CantDo("The call didn't start.") }
    }
    override fun draft(c: Contact, body: String) = start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", c.number, null)).putExtra("sms_body", body))
    override fun alarm(at: LocalDateTime) = start(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, at.hour).putExtra(AlarmClock.EXTRA_MINUTES, at.minute).putExtra(AlarmClock.EXTRA_MESSAGE, store.name).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
    override fun timer(seconds: Int) = start(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_MESSAGE, store.name).putExtra(AlarmClock.EXTRA_SKIP_UI, true))

    override fun remind(text: String, at: LocalDateTime) {
        if (Build.VERSION.SDK_INT >= 33) need(Manifest.permission.POST_NOTIFICATIONS, "notifications")
        schedule(store.addReminder(text, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
    }
    private fun pending(id: Int) = PendingIntent.getBroadcast(c, id, Intent(c, ReminderReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(r: Store.Rem) {
        val m = c.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(r.id)) else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pending(r.id))
    }
    fun cancelReminder(id: Int) { c.getSystemService(AlarmManager::class.java).cancel(pending(id)); store.takeReminder(id) }

    override fun addEvent(title: String, start: LocalDateTime): String {
        need(Manifest.permission.WRITE_CALENDAR, "your calendar"); need(Manifest.permission.READ_CALENDAR, "your calendar")
        data class Cal(val id: Long, val type: String, val primary: Boolean)
        val cals = mutableListOf<Cal>()
        c.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.IS_PRIMARY),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=500 AND ${CalendarContract.Calendars.VISIBLE}=1", null, null)?.use { while (it.moveToNext()) cals += Cal(it.getLong(0), it.getString(1) ?: "", it.getInt(2) == 1) }
        val cal = cals.sortedByDescending { (if (it.type == "com.google") 2 else 0) + (if (it.primary) 1 else 0) }.firstOrNull() ?: throw CantDo("I couldn't find a calendar on this phone. Open Google Calendar once and sign in.")
        val z = ZoneId.systemDefault(); val from = start.atZone(z).toInstant().toEpochMilli()
        val uri = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, cal.id); put(CalendarContract.Events.TITLE, title); put(CalendarContract.Events.DTSTART, from); put(CalendarContract.Events.DTEND, from + 3_600_000); put(CalendarContract.Events.EVENT_TIMEZONE, z.id); put(CalendarContract.Events.HAS_ALARM, 1)
        }) ?: throw CantDo("The calendar didn't save it.")
        c.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply { put(CalendarContract.Reminders.EVENT_ID, ContentUris.parseId(uri)); put(CalendarContract.Reminders.MINUTES, 30); put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT) })
        return if (cal.type == "com.google") "Google" else "phone"
    }
    override fun events(day: LocalDate): List<CalEvent> {
        need(Manifest.permission.READ_CALENDAR, "your calendar")
        val z = ZoneId.systemDefault(); val a = day.atStartOfDay(z).toInstant().toEpochMilli(); val b = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val out = mutableListOf<CalEvent>()
        val u = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, a); ContentUris.appendId(it, b - 1) }.build()
        c.contentResolver.query(u, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.END), "${CalendarContract.Instances.VISIBLE}=1", null, "${CalendarContract.Instances.BEGIN} ASC")?.use {
            while (it.moveToNext()) { val all = it.getInt(2) == 1; val t = Instant.ofEpochMilli(it.getLong(1)).atZone(if (all) ZoneOffset.UTC else z).toLocalDateTime()
                // All-day events are stored in UTC, so a neighbouring day's can overlap this window.
                if (all && (day < t.toLocalDate() || day >= Instant.ofEpochMilli(it.getLong(3)).atZone(ZoneOffset.UTC).toLocalDate())) continue
                out += CalEvent(it.getString(0) ?: "Untitled", t, all) } }
        return out
    }
    override fun light(on: Boolean) {
        val m = c.getSystemService(CameraManager::class.java)
        try { m.setTorchMode(m.cameraIdList.first { m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }, on) } catch (e: Exception) { throw CantDo("I couldn't use the flashlight. The camera may be busy.") }
    }
    override fun openChat() {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(CHAT))
        val chrome = c.packageManager.getLaunchIntentForPackage("com.android.chrome") != null
        start(if (chrome) i.setPackage("com.android.chrome") else i)
    }
    companion object { const val CHAT = "https://claude.ai/artifact/GxjfAgU3x7daVDHGm255QX" }
}
