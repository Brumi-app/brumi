package app.brumi.trip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.brumi.core.model.SoundStyle
import app.brumi.core.navigation.Alert
import app.brumi.core.navigation.AlertSound
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Speaks navigation prompts in Dutch with the platform text-to-speech. While speaking it asks for
 * transient audio focus with ducking, so music gets quieter instead of stopping.
 */
@Singleton
class VoiceSpeaker
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val audio = context.getSystemService(AudioManager::class.java)
        private val attributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        private val toneAttributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        private val focus =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .build()
        private var tts: TextToSpeech? = null
        private var ready = false
        private var pending: String? = null
        private var counter = 0

        fun speak(text: String) = say(text, TextToSpeech.QUEUE_FLUSH)

        private fun say(
            text: String,
            queue: Int,
        ) {
            val engine = tts ?: create()
            if (!ready) {
                pending = text
                return
            }
            audio.requestAudioFocus(focus)
            engine.speak(text, queue, Bundle(), "brumi-${counter++}")
        }

        private val main = Handler(Looper.getMainLooper())

        /**
         * The theme's instrument for the warning sounds. Setting another one makes its sounds in the background,
         * so the first warning after a theme change plays at once.
         */
        @Volatile
        var soundStyle: SoundStyle = SoundStyle.STUDIO
            set(value) {
                if (field == value) return
                field = value
                Thread({ AlertTones.prepare(value) }, "brumi-tones").apply { priority = Thread.MIN_PRIORITY }.start()
            }

        /** The warning sound playing now, and the spoken line still waiting for it to end. */
        private var playing: AudioTrack? = null
        private var pendingLine: Runnable? = null

        /**
         * Stops whatever is sounding: the warning sound, its line still to come and speech. For the samples in the
         * settings, so a new one never plays over the one before.
         */
        fun hush() {
            pendingLine?.let { main.removeCallbacks(it) }
            pendingLine = null
            playing?.let { track ->
                runCatching { track.stop() }
                track.release()
            }
            playing = null
            stop()
        }

        /**
         * A warning on the way: its own sound, then [alert]'s spoken line after the sound. The line is queued
         * behind an instruction that is being spoken, so neither cuts the other off.
         */
        fun alert(alert: Alert) {
            val style = soundStyle
            val samples = AlertTones.samples(alert.sound, style)
            val ms = AlertTones.millis(alert.sound, style)
            var built: AudioTrack? = null
            try {
                val track =
                    AudioTrack
                        .Builder()
                        .setAudioAttributes(toneAttributes)
                        .setAudioFormat(
                            AudioFormat
                                .Builder()
                                .setSampleRate(AlertTones.SAMPLE_RATE)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build(),
                        ).setBufferSizeInBytes(samples.size * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                built = track
                track.write(samples, 0, samples.size)
                audio.requestAudioFocus(focus)
                track.play()
                playing = track
                main.postDelayed({
                    if (playing === track) playing = null
                    track.release()
                    if (alert.speech == null && tts?.isSpeaking != true) audio.abandonAudioFocusRequest(focus)
                }, ms + 150)
            } catch (_: RuntimeException) {
                // No audio output available: the spoken line still follows. A half-made track is let go.
                if (built != null && playing !== built) built.release()
            }
            alert.speech?.let { line ->
                val speak =
                    Runnable {
                        pendingLine = null
                        say(line, TextToSpeech.QUEUE_ADD)
                    }
                pendingLine = speak
                main.postDelayed(speak, ms + 100)
            }
        }

        /** The soft tone for driving over the speed limit, in the same round sound as the warnings. */
        fun beep() = alert(Alert(AlertSound.OVERSPEED))

        fun stop() {
            tts?.stop()
            audio.abandonAudioFocusRequest(focus)
        }

        private fun create(): TextToSpeech =
            TextToSpeech(context) { status ->
                val engine = tts ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    // No speech engine (yet): let it go, so the next prompt tries again instead of waiting forever.
                    tts = null
                    engine.shutdown()
                    return@TextToSpeech
                }
                engine.setLanguage(DUTCH)
                engine.setAudioAttributes(attributes)
                engine.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (!engine.isSpeaking) audio.abandonAudioFocusRequest(focus)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            audio.abandonAudioFocusRequest(focus)
                        }
                    },
                )
                ready = true
                pending?.let {
                    pending = null
                    speak(it)
                }
            }.also { tts = it }

        private companion object {
            val DUTCH: Locale = Locale.forLanguageTag("nl-NL")
        }
    }
