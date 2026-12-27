package com.rentschler.anonzero

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** One spoken exchange: listen, act, answer, and listen again if a reply is expected. Runs on the main thread. */
object Voice {
    private lateinit var c: Context
    private var tts: TextToSpeech? = null; private var ready = false
    private var rec: SpeechRecognizer? = null
    private var gen = 0
    private var fallback = false
    /** True while the assistant uses the microphone or speaker, so the wake listener lets go of it. */
    @Volatile var busy = false
    private val focus by lazy { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build() }

    fun init(x: Context) {
        c = x.applicationContext
        tts = TextToSpeech(c) { s ->
            ready = s == TextToSpeech.SUCCESS
            if (ready) tts?.run { if (setLanguage(Locale("en", "PH")) < 0) setLanguage(Locale.US); setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()) }
        }
    }
    fun turn() { stopNow(); busy = true; val g = ++gen; c.getSystemService(AudioManager::class.java).requestAudioFocus(focus); Core.set(Core.State.LISTENING); waitMic(g, 0) }
    private fun waitMic(g: Int, n: Int) { if (g != gen) return; if (WakeService.running && !WakeService.micFree && n < 25) Core.main.postDelayed({ waitMic(g, n + 1) }, 40) else listen(g, 0) }

    fun stop() { stopNow(); finish() }
    private fun stopNow() { gen++; rec?.run { runCatching { cancel(); destroy() } }; rec = null; tts?.stop() }
    private fun finish() { busy = false; runCatching { c.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus) }; Core.set(if (WakeService.running) Core.State.WAITING else Core.State.IDLE) }

    private fun listen(g: Int, tries: Int) {
        if (g != gen) return
        if (!SpeechRecognizer.isRecognitionAvailable(c)) { Core.say(false, "This phone has no speech recognition. Install or enable the Google app, or type to me."); return finish() }
        Core.set(Core.State.LISTENING)
        val r = SpeechRecognizer.createSpeechRecognizer(c); rec = r
        val lang = if (fallback) "en-US" else Core.store.lang.substringBefore('#')
        r.setRecognitionListener(object : RecognitionListener {
            var over = false
            private fun close(): Boolean { if (over || g != gen) return false; over = true; Core.main.post { runCatching { r.destroy() } }; if (rec === r) rec = null; return true }
            override fun onResults(b: Bundle?) { if (!close()) return; val l = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }; if (l.isEmpty()) finish() else act(Core.assistant.choose(l), g) }
            override fun onPartialResults(b: Bundle?) { if (g == gen && !over) b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotBlank()) Core.set(Core.State.LISTENING, it) } }
            override fun onError(e: Int) {
                if (!close()) return
                when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish()
                    12, 13 -> if (!fallback) { fallback = true; Core.say(false, "Your phone's speech service doesn't have that language, so I'm listening in English."); listen(g, tries) } else finish()
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_AUDIO -> if (tries < 2) Core.main.postDelayed({ listen(g, tries + 1) }, 350) else { Core.say(false, "The microphone is busy. Try again in a moment."); finish() }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { Core.say(false, "I need the microphone. If you've allowed it for me, allow it for the Google app too."); finish() }
                    else -> speak("I can't reach speech recognition. Check your internet connection.", g, false)
                }
            }
            override fun onReadyForSpeech(p: Bundle?) { if (tries == 0) runCatching { val t = ToneGenerator(AudioManager.STREAM_MUSIC, 45); t.startTone(ToneGenerator.TONE_PROP_BEEP, 90); Core.main.postDelayed({ t.release() }, 250) } }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName))
    }

    /** Typed or heard words. */
    fun submit(text: String) { stopNow(); busy = true; act(text, ++gen, typed = true) }
    private fun act(text: String, g: Int, typed: Boolean = false) {
        Core.say(true, text); Core.set(Core.State.THINKING)
        Thread { val r = runCatching { Core.assistant.handle(text) }.getOrElse { android.util.Log.e("AnonZero", "Command failed", it); Reply("Something went wrong, so I can't confirm that was done.") }
            Core.main.post { Core.say(false, r.say); if (g == gen) speak(r.say, g, r.listen && !typed) } }.start()
    }
    fun announce(t: String) { if (busy) return; busy = true; speak(t, ++gen, false) }
    /** Makes the wake listener reload the saved voice. */
    fun refresh() { if (!busy) { busy = true; Core.main.postDelayed({ finish() }, 200) } }
    fun changedLanguage() { fallback = false }

    private fun speak(t: String, g: Int, again: Boolean) {
        Core.set(Core.State.SPEAKING)
        var over = false
        val next = { Core.main.post { if (!over && g == gen) { over = true; if (again) { Core.set(Core.State.LISTENING); listen(g, 0) } else finish() } }; Unit }
        val e = tts
        if (!ready || e == null) { next(); return }
        e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { if (id == "$g") next() }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { if (id == "$g") next() }
        })
        if (e.speak(t, TextToSpeech.QUEUE_FLUSH, null, "$g") != TextToSpeech.SUCCESS) next()
        else Core.main.postDelayed({ next() }, 5000L + t.length * 120) // in case the speech engine never reports back
    }
}
