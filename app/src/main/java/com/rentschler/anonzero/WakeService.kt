package com.rentschler.anonzero

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

object Notes {
    fun channels(c: Context) = c.getSystemService(NotificationManager::class.java).run {
        createNotificationChannel(NotificationChannel("wake", "Listening", NotificationManager.IMPORTANCE_LOW))
        createNotificationChannel(NotificationChannel("remind", "Reminders", NotificationManager.IMPORTANCE_HIGH))
    }
    fun open(c: Context): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    fun remind(c: Context, r: Store.Rem, late: Boolean) {
        channels(c)
        c.getSystemService(NotificationManager::class.java).notify(1000 + r.id, Notification.Builder(c, "remind").setSmallIcon(R.drawable.ic_bars).setContentTitle(r.text).setContentText(if (late) "This was due while your phone was off" else "Reminder from ${Core.store.name}").setContentIntent(open(c)).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER).build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val r = Core.store.takeReminder(i.getIntExtra("id", -1)) ?: return
        Notes.remind(c, r, false); Core.store.log("Reminded you: ${r.text}")
        if (WakeService.running) Voice.announce("Reminder: ${r.text}")
    }
}
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val now = System.currentTimeMillis()
        Core.store.reminders().forEach { if (it.at <= now) { Core.store.takeReminder(it.id); Notes.remind(c, it, true) } else Core.phone.schedule(it) }
        // Android does not allow the microphone to start by itself after a restart.
        Core.store.on = false
    }
}

/** Keeps listening for the name while the screen is off. Sound is checked on the phone and never saved. */
class WakeService : Service() {
    @Volatile private var alive = true
    private var thread: Thread? = null
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "stop") { Core.store.on = false; stopSelf(); return START_NOT_STICKY }
        Notes.channels(this)
        val off = PendingIntent.getService(this, 1, Intent(this, WakeService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "wake").setSmallIcon(R.drawable.ic_bars).setContentTitle("Say \"Hey ${Core.store.name}\"").setContentText("Listening on this phone only").setOngoing(true).setContentIntent(Notes.open(this))
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_bars), "Stop listening", off).build()).build()
        try { if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n) }
        catch (e: Exception) { Core.store.on = false; stopSelf(); return START_NOT_STICKY }
        running = true
        if (thread == null) thread = Thread(::loop, "wake").also { it.start() }
        return START_NOT_STICKY
    }
    override fun onDestroy() { alive = false; running = false; training = null; if (Core.state == Core.State.WAITING) Core.set(Core.State.IDLE); super.onDestroy() }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "anonzero:wake").also { it.acquire() }
        var wake: Wake? = null; var rec: AudioRecord? = null
        fun close() { rec?.run { runCatching { stop() }; release() }; rec = null; micFree = true }
        try {
            wake = Wake(assets, Core.store.name)
            val buf = ShortArray(Wake.RATE / 10); var owner = Core.store.voice; var fails = 0
            while (alive) {
                if (Voice.busy) { close(); Thread.sleep(60); continue }
                if (rec == null) {
                    micFree = false; owner = Core.store.voice; wake.reset()
                    val size = maxOf(AudioRecord.getMinBufferSize(Wake.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), Wake.RATE * 2)
                    val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Wake.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                    rec = r
                    if (r.state != AudioRecord.STATE_INITIALIZED) { close(); if (++fails > 20) throw IllegalStateException("microphone unavailable"); Thread.sleep(1500); continue }
                    r.startRecording(); fails = 0
                    if (!Voice.busy) Core.main.post { if (!Voice.busy && running) Core.set(Core.State.WAITING) }
                }
                val got = rec!!.read(buf, 0, buf.size)
                if (got <= 0) { close(); Thread.sleep(500); continue }
                val hit = wake.feed(FloatArray(got) { buf[it] / 32768f }) ?: continue
                val v = wake.print(hit); val t = training
                if (t != null) { Core.main.post { t(v) }; continue }
                val score = if (owner.isEmpty()) 1f else Wake.match(v, owner)
                lastScore = score
                if (score < Core.store.strict) { Core.changed(); continue }
                close(); Voice.busy = true; Core.main.post { Voice.turn() }
            }
        } catch (e: Throwable) {
            android.util.Log.e("AnonZero", "Wake listening stopped", e)
            Core.main.post { Core.store.on = false; Core.say(false, "I had to stop listening for my name: ${e.message}. Turn it on again to retry."); stopSelf() }
        } finally { close(); wake?.release(); lock.release() }
    }
    companion object {
        @Volatile var running = false
        @Volatile var micFree = true
        @Volatile var lastScore = -1f
        /** While set, each time the name is heard its voice print goes here instead of waking the assistant. */
        @Volatile var training: ((FloatArray) -> Unit)? = null
    }
}
