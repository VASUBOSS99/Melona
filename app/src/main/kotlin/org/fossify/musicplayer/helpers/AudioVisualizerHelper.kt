package org.fossify.musicplayer.helpers

import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Playback-safe real-time audio spectrum & beat energy source.
 * Uses Android's Visualizer API when permitted and supported, and seamlessly falls back to a
 * gentle harmonic envelope while playing so playback is never interrupted or broken.
 */
class AudioVisualizerHelper(
    private val barCount: Int = DEFAULT_BAR_COUNT,
    private val onFrame: (bars: FloatArray, beatEnergy: Float) -> Unit
) {
    companion object {
        const val DEFAULT_BAR_COUNT = 28
        private const val TICK_MS = 50L
        private const val FFT_NORM = 64f
        private const val MIN_CAPTURE_SIZE = 128
        private const val MIN_FFT_BYTES = 4
        private const val FFT_PAIR_STEP = 2
        private const val BASS_BINS = 4
        private const val MIN_IDLE = 0.08f
        private const val SMOOTHING = 0.35f
        private const val DECAY_FACTOR = 0.86f
        private const val PHASE_STEP = 0.24f
        private const val HARMONIC_A = 0.65f
        private const val HARMONIC_B = 1.45f
        private const val WAVE_FREQ_A = 4.8f
        private const val WAVE_FREQ_B = 3.1f
        private const val HIGH_FREQ_TAPER = 0.35f
        private const val ENVELOPE_GAIN = 0.84f
    }

    private val handler = Handler(Looper.getMainLooper())
    private val bars = FloatArray(barCount)
    private var visualizer: Visualizer? = null
    private var playing = false
    private var phase = 0f
    private var running = false
    private var hasLiveFft = false

    private val fallbackTick = object : Runnable {
        override fun run() {
            if (!running) return
            if (!hasLiveFft) {
                emitEnvelopeFrame()
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    fun start(audioSessionId: Int, isPlaying: Boolean) {
        playing = isPlaying
        if (!running) {
            running = true
            tryAttachVisualizer(audioSessionId)
            handler.post(fallbackTick)
        }
    }

    fun setPlaying(isPlaying: Boolean) {
        playing = isPlaying
    }

    fun stop() {
        running = false
        hasLiveFft = false
        handler.removeCallbacks(fallbackTick)
        releaseVisualizer()
    }

    private fun tryAttachVisualizer(audioSessionId: Int) {
        if (audioSessionId <= 0 || visualizer != null) return
        try {
            val v = Visualizer(audioSessionId)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[0].coerceAtLeast(MIN_CAPTURE_SIZE).coerceAtMost(range[1])
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, rate: Int) {
                        // Spectrum handled by FFT capture callback
                    }

                    override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) {
                        if (fft != null && fft.size >= MIN_FFT_BYTES && running) {
                            hasLiveFft = true
                            processFft(fft)
                        }
                    }
                },
                Visualizer.getMaxCaptureRate() / FFT_PAIR_STEP,
                false,
                true
            )
            v.enabled = true
            visualizer = v
        } catch (ignored: RuntimeException) {
            hasLiveFft = false
            releaseVisualizer()
        }
    }

    private fun processFft(fft: ByteArray) {
        val bins = (fft.size / FFT_PAIR_STEP).coerceAtLeast(1)
        var bassSum = 0f
        for (i in 0 until barCount) {
            val idx = ((i.toFloat() / barCount) * (bins - 1)).toInt().coerceIn(0, bins - FFT_PAIR_STEP)
            val r = fft[idx * FFT_PAIR_STEP].toFloat()
            val im = fft[idx * FFT_PAIR_STEP + 1].toFloat()
            val mag = (hypot(r, im) / FFT_NORM).coerceIn(MIN_IDLE, 1f)
            bars[i] = bars[i] + (mag - bars[i]) * SMOOTHING
            if (i < BASS_BINS) bassSum += bars[i]
        }
        val beat = (bassSum / BASS_BINS).coerceIn(0f, 1f)
        handler.post { if (running) onFrame(bars, beat) }
    }

    private fun emitEnvelopeFrame() {
        if (!playing) {
            for (i in 0 until barCount) {
                bars[i] *= DECAY_FACTOR
            }
            onFrame(bars, 0f)
            return
        }
        phase += PHASE_STEP
        var bass = 0f
        for (i in 0 until barCount) {
            val norm = i.toFloat() / barCount.toFloat()
            val wave = abs(sin(phase + norm * WAVE_FREQ_A)) * HARMONIC_A +
                abs(sin(phase * HARMONIC_B - norm * WAVE_FREQ_B)) * (1f - HARMONIC_A)
            val shaped = (MIN_IDLE + wave * (1f - norm * HIGH_FREQ_TAPER) * ENVELOPE_GAIN).coerceIn(MIN_IDLE, 1f)
            bars[i] = bars[i] + (shaped - bars[i]) * SMOOTHING
            if (i < BASS_BINS) bass += bars[i]
        }
        onFrame(bars, (bass / BASS_BINS).coerceIn(0f, 1f))
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (ignored: RuntimeException) {
            // Safe to ignore when audio session has already been torn down
        }
        visualizer = null
    }
}
