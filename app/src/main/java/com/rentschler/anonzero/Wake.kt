package com.rentschler.anonzero

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import kotlin.math.sqrt

/** Hears "Hey NAME" and compares voices, entirely on the phone. */
class Wake(assets: AssetManager, name: String) {
    private val spotter = KeywordSpotter(assets, KeywordSpotterConfig(
        featConfig = FeatureConfig(RATE, 80),
        modelConfig = OnlineModelConfig(transducer = OnlineTransducerModelConfig("voice/encoder.onnx", "voice/decoder.onnx", "voice/joiner.onnx"), tokens = "voice/tokens.txt", numThreads = 1, modelType = "zipformer2"),
        keywordsFile = "names/${name.lowercase()}.txt"))
    private val speaker = SpeakerEmbeddingExtractor(assets, SpeakerEmbeddingExtractorConfig("voice/speaker.onnx", 2))
    private var stream = spotter.createStream()
    private val ring = FloatArray(RATE * 3 / 2)
    private var filled = 0

    /** Give it a tenth of a second of sound at a time. Returns the last 1.5 seconds when the name was heard. */
    fun feed(s: FloatArray): FloatArray? {
        System.arraycopy(ring, s.size, ring, 0, ring.size - s.size); System.arraycopy(s, 0, ring, ring.size - s.size, s.size); filled = minOf(ring.size, filled + s.size)
        stream.acceptWaveform(s, RATE)
        var hit = false
        while (spotter.isReady(stream)) { spotter.decode(stream); if (spotter.getResult(stream).keyword.isNotEmpty()) { hit = true; spotter.reset(stream) } }
        return if (hit) ring.copyOfRange(ring.size - filled, ring.size) else null
    }
    fun reset() { stream.release(); stream = spotter.createStream(); filled = 0; ring.fill(0f) }
    fun print(s: FloatArray): FloatArray { val st = speaker.createStream(); st.acceptWaveform(s, RATE); st.inputFinished(); val v = speaker.compute(st); st.release(); return unit(v) }
    fun release() { stream.release(); spotter.release(); speaker.release() }

    companion object {
        const val RATE = 16000
        /** Names that tests showed are heard reliably. See tools/tune2.py. */
        val NAMES = listOf("Sofia", "Isabel", "Clara")
        private fun unit(v: FloatArray): FloatArray { val n = sqrt(v.fold(0f) { a, x -> a + x * x }).coerceAtLeast(1e-6f); return FloatArray(v.size) { v[it] / n } }
        fun match(v: FloatArray, owner: List<FloatArray>): Float { val c = unit(FloatArray(v.size) { i -> owner.fold(0f) { a, o -> a + o[i] } }); return v.indices.fold(0f) { a, i -> a + v[i] * c[i] } }
    }
}
