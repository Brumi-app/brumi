package app.brumi.trip

import app.brumi.core.model.SoundStyle
import app.brumi.core.navigation.AlertSound
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The warning sounds, made in code. Every warning has its own short motif, so it is told apart without looking:
 * cameras and sections rise, danger falls, roadworks and jams are low and soft, the section warning repeats
 * quickly. The theme's [SoundStyle] decides the instrument: an electric piano by default, chiptune in the game
 * themes, glass baubles with sleigh bells at Christmas, a theremin at Halloween.
 *
 * A sound is built like a produced one: an instrument with several layers (a body, a strike or breath, a low
 * layer), a low thump under urgent warnings, then echo, a reverb that suits the theme's space, gentle saturation,
 * and a smooth fade. Notes always swell in (no click) and the end always dies away.
 */
object AlertTones {
    const val SAMPLE_RATE = 44_100
    private const val SR = SAMPLE_RATE.toDouble()

    /** A note: frequency in Hz and the time until the next note in milliseconds. */
    private data class Note(val hz: Double, val ms: Int)

    private fun n(hz: Double, ms: Int) = Note(hz, ms)

    private val patterns: Map<AlertSound, List<Note>> =
        mapOf(
            AlertSound.CAMERA to listOf(n(G5, 140), n(G5, 140), n(C6, 220)),
            AlertSound.SECTION to listOf(n(C5, 140), n(E5, 140), n(G5, 240)),
            // The section's own rising notes, falling back: done.
            AlertSound.SECTION_END to listOf(n(G5, 140), n(E5, 140), n(C5, 260)),
            AlertSound.SECTION_OVER to List(3) { listOf(n(A5, 100), n(E5, 100)) }.flatten(),
            AlertSound.POLICE to listOf(n(B5, 160), n(G5, 160), n(B5, 160), n(G5, 160)),
            AlertSound.ACCIDENT to listOf(n(E6, 150), n(E6, 150), n(B5, 240)),
            // A falling minor third, twice: "pay attention", calm but not cheerful.
            AlertSound.HAZARD to listOf(n(A5, 160), n(F5, 200), n(A5, 160), n(F5, 280)),
            AlertSound.ROADWORK to listOf(n(E5, 180), n(E5, 180)),
            AlertSound.JAM to listOf(n(G5, 190), n(E5, 260)),
            AlertSound.CLOSED to listOf(n(C5, 160), n(G4, 160), n(E4, 260)),
            AlertSound.NOTICE to listOf(n(A5, 180)),
            // Two quick notes and one that rings: the matrix sign over the road.
            AlertSound.MATRIX to listOf(n(D6, 110), n(D6, 110), n(G6, 200)),
            // A soft rising pair: a nudge, not an alarm.
            AlertSound.OVERSPEED to listOf(n(E5, 130), n(A5, 220)),
        )

    /**
     * How a kind of warning should feel. [bright]: how much bite and high overtones (0..1). [urgent]: a low
     * thump under the first note. [level]: loudness against the loudest warnings.
     */
    private class Character(val bright: Double, val urgent: Boolean = false, val level: Double = 1.0)

    private val characters: Map<AlertSound, Character> =
        mapOf(
            AlertSound.CAMERA to Character(1.0),
            AlertSound.SECTION to Character(0.85),
            AlertSound.SECTION_END to Character(0.6, level = 0.85),
            AlertSound.SECTION_OVER to Character(1.0, urgent = true),
            AlertSound.POLICE to Character(0.85),
            AlertSound.ACCIDENT to Character(1.0, urgent = true),
            AlertSound.HAZARD to Character(0.8, urgent = true),
            AlertSound.ROADWORK to Character(0.5, level = 0.85),
            AlertSound.JAM to Character(0.45, level = 0.85),
            AlertSound.CLOSED to Character(0.7, urgent = true),
            AlertSound.NOTICE to Character(0.55, level = 0.8),
            AlertSound.MATRIX to Character(0.9),
            AlertSound.OVERSPEED to Character(0.6, level = 0.85),
        )

    /** What one note gets to know: its pitch, the one before it (for glides), how long it is held, and more. */
    private class NoteCtx(
        val hz: Double,
        val prevHz: Double?,
        /** Samples until the next note starts (the last note: until the sound ends). */
        val gate: Int,
        val index: Int,
        val last: Boolean,
        val bright: Double,
        val seed: Int,
    )

    private fun interface Instrument {
        fun play(mix: DoubleArray, start: Int, n: NoteCtx)
    }

    /** An instrument with the room it plays in. */
    private class Voice(
        val instrument: Instrument,
        /** Pitch factor on the motif: 0.5 an octave lower, 2 an octave higher. */
        val octave: Double = 1.0,
        val reverb: Double = 0.2,
        /** Room size 0..1: how long the reverb rings. */
        val room: Double = 0.6,
        val echoMs: Int = 0,
        val echoFeedback: Double = 0.0,
        val echoWet: Double = 0.0,
        /** Saturation: 1 is clean, higher is warmer and then dirtier. */
        val drive: Double = 1.0,
        /** Bit depth for a lo-fi sound; 0 is off. */
        val crushBits: Int = 0,
        /** Hold every sample this many times (a lower sample rate); 1 is off. */
        val hold: Int = 1,
        /** How long the end rings after the last note starts its ring. */
        val tailMs: Int = 400,
        /** The longest a sound may take, so the spoken line after it does not wait long. */
        val maxMs: Int = MAX_MS,
        /** Layers of its own under each kind of warning, besides the notes. */
        val scene: ((DoubleArray, AlertSound) -> Unit)? = null,
    )

    private val voices: Map<SoundStyle, Voice> =
        mapOf(
            SoundStyle.STUDIO to Voice(Instrument(::ePiano), reverb = 0.22, room = 0.55, drive = 1.3, tailMs = 420),
            SoundStyle.DIGITAL to Voice(Instrument(::digital), reverb = 0.06, room = 0.2, tailMs = 260),
            SoundStyle.CHIPTUNE to
                Voice(
                    chip(duty = 0.5, arp = doubleArrayOf(1.0, 2.0), bass = true),
                    echoMs = 110,
                    echoFeedback = 0.3,
                    echoWet = 0.25,
                    reverb = 0.0,
                    crushBits = 6,
                    hold = 2,
                    tailMs = 330,
                ),
            SoundStyle.ARCADE to
                Voice(
                    chip(duty = 0.125, arp = doubleArrayOf(1.0, 1.5, 2.0), bass = false),
                    echoMs = 75,
                    echoFeedback = 0.45,
                    echoWet = 0.3,
                    reverb = 0.0,
                    crushBits = 5,
                    hold = 3,
                    tailMs = 360,
                ),
            SoundStyle.ORNAMENT to
                Voice(
                    Instrument(::christmas),
                    reverb = 0.36,
                    room = 0.9,
                    tailMs = 900,
                    maxMs = LAYERED_MAX_MS,
                    scene = ::christmasScene,
                ),
            SoundStyle.WINTER to
                Voice(
                    Instrument(::ice),
                    octave = 2.0,
                    reverb = 0.42,
                    room = 0.95,
                    echoMs = 230,
                    echoFeedback = 0.35,
                    echoWet = 0.25,
                    tailMs = 900,
                    maxMs = LAYERED_MAX_MS,
                    scene = ::winterScene,
                ),
            SoundStyle.THEREMIN to
                Voice(
                    Instrument(::haunted),
                    octave = 0.5,
                    reverb = 0.5,
                    room = 0.96,
                    echoMs = 210,
                    echoFeedback = 0.4,
                    echoWet = 0.28,
                    drive = 1.2,
                    tailMs = 900,
                    maxMs = LAYERED_MAX_MS,
                    scene = ::hauntedScene,
                ),
            SoundStyle.STEAM to
                Voice(Instrument(::steam), octave = 0.5, reverb = 0.28, room = 0.72, drive = 1.6, tailMs = 460),
            SoundStyle.WHISTLE to
                Voice(
                    Instrument(::whistle),
                    octave = 0.5,
                    reverb = 0.2,
                    room = 0.6,
                    echoMs = 280,
                    echoFeedback = 0.25,
                    echoWet = 0.22,
                    tailMs = 480,
                ),
            SoundStyle.SYNTHWAVE to
                Voice(
                    Instrument(::synthwave),
                    reverb = 0.28,
                    room = 0.75,
                    echoMs = 190,
                    echoFeedback = 0.42,
                    echoWet = 0.32,
                    drive = 1.4,
                    tailMs = 500,
                ),
            SoundStyle.FIREWORK to
                Voice(
                    Instrument(::firework),
                    reverb = 0.3,
                    room = 0.85,
                    echoMs = 250,
                    echoFeedback = 0.3,
                    echoWet = 0.25,
                    tailMs = 520,
                ),
            SoundStyle.MARIMBA to Voice(Instrument(::marimba), octave = 0.5, reverb = 0.18, room = 0.5, tailMs = 400),
            SoundStyle.MUSICBOX to Voice(Instrument(::musicBox), octave = 2.0, reverb = 0.32, room = 0.8, tailMs = 500),
            SoundStyle.STEELPAN to Voice(Instrument(::steelpan), reverb = 0.18, room = 0.55, tailMs = 430),
            SoundStyle.FLUTE to Voice(Instrument(::flute), reverb = 0.3, room = 0.75, tailMs = 440),
            SoundStyle.VIBES to
                Voice(Instrument(::vibes), octave = 0.5, reverb = 0.38, room = 0.86, drive = 1.2, tailMs = 520),
            SoundStyle.XYLOPHONE to Voice(Instrument(::xylophone), reverb = 0.12, room = 0.4, tailMs = 400),
            SoundStyle.BUBBLE to Voice(Instrument(::bubble), reverb = 0.16, room = 0.45, tailMs = 380),
            SoundStyle.HARP to
                Voice(
                    pluck(decay = 0.9965, bright = 0.45, drive = 1.0),
                    octave = 0.5,
                    reverb = 0.3,
                    room = 0.82,
                    tailMs = 500,
                ),
            SoundStyle.GUITAR to
                Voice(
                    pluck(decay = 0.994, bright = 0.8, drive = 2.6),
                    octave = 0.5,
                    reverb = 0.14,
                    room = 0.4,
                    echoMs = 110,
                    echoFeedback = 0.2,
                    echoWet = 0.3,
                    tailMs = 440,
                ),
            SoundStyle.SCIFI to
                Voice(
                    Instrument(::scifi),
                    reverb = 0.12,
                    room = 0.5,
                    echoMs = 140,
                    echoFeedback = 0.35,
                    echoWet = 0.25,
                    tailMs = 430,
                ),
            SoundStyle.SHIPBELL to
                Voice(bell(decayScale = 0.75, clack = false), octave = 0.5, reverb = 0.3, room = 0.86, tailMs = 520),
            // Straight from the speaker: no room, no echo, nothing to soften the buzz.
            SoundStyle.PC_SPEAKER to Voice(Instrument(::pcSpeaker), reverb = 0.0, tailMs = 120),
            SoundStyle.PINBALL to
                Voice(
                    bell(decayScale = 0.35, clack = true),
                    reverb = 0.12,
                    room = 0.45,
                    echoMs = 90,
                    echoFeedback = 0.3,
                    echoWet = 0.2,
                    tailMs = 400,
                ),
        )

    private val cache = ConcurrentHashMap<Pair<AlertSound, SoundStyle>, ShortArray>()

    /** 16-bit mono samples of [sound] on the instrument of [style]; made once and then kept. */
    fun samples(sound: AlertSound, style: SoundStyle = SoundStyle.STUDIO): ShortArray =
        cache.getOrPut(sound to style) { render(sound, style) }

    /**
     * Makes every sound of [style] ahead, so the first warning plays without delay. The sounds of other styles (a
     * previous theme, samples heard in the settings) are let go: about a megabyte per style.
     */
    fun prepare(style: SoundStyle) {
        cache.keys.removeAll { it.second != style }
        AlertSound.entries.forEach { samples(it, style) }
    }

    /** Length of [sound] in milliseconds, the ring of its last note included. */
    fun millis(sound: AlertSound, style: SoundStyle = SoundStyle.STUDIO): Long {
        val notes = patterns.getValue(sound).sumOf { it.ms }
        // A long motif gets a shorter tail, so the spoken line after it never waits long.
        val voice = voices.getValue(style)
        return notes.toLong() + min(voice.tailMs, voice.maxMs - notes)
    }

    private fun render(sound: AlertSound, style: SoundStyle): ShortArray {
        val voice = voices.getValue(style)
        val character = characters.getValue(sound)
        val notes = patterns.getValue(sound)
        val total = (millis(sound, style) * SAMPLE_RATE / 1000).toInt()
        val dry = DoubleArray(total)
        var start = 0
        notes.forEachIndexed { i, note ->
            val length = note.ms * SAMPLE_RATE / 1000
            val ctx =
                NoteCtx(
                    hz = note.hz * voice.octave,
                    prevHz = notes.getOrNull(i - 1)?.hz?.times(voice.octave),
                    gate = if (i == notes.lastIndex) total - start - ms(voice.tailMs / 2) else length,
                    index = i,
                    last = i == notes.lastIndex,
                    bright = character.bright,
                    seed = sound.ordinal * 97 + i * 13 + style.ordinal,
                )
            voice.instrument.play(dry, start, ctx)
            start += length
        }
        voice.scene?.invoke(dry, sound)
        if (character.urgent) thump(dry, 0, notes.first().hz * voice.octave)
        normalize(dry)
        var mix = dry
        if (voice.drive > 1.0) {
            val k = tanh(voice.drive)
            for (i in mix.indices) mix[i] = tanh(mix[i] * voice.drive) / k
        }
        if (voice.echoWet > 0) mix = echo(mix, ms(voice.echoMs), voice.echoFeedback, voice.echoWet)
        if (voice.reverb > 0) mix = reverb(mix, voice.room, voice.reverb)
        dcBlock(mix)
        normalize(mix)
        if (voice.crushBits > 0) crush(mix, voice.crushBits, voice.hold)
        // Let the end die away smoothly, so a ringing note or a reverb never stops short.
        val fade = min(total, ms(END_FADE_MS))
        for (i in 0 until fade) mix[total - 1 - i] *= smooth(i.toDouble() / fade)
        // Every instrument equally loud to the ear: matched on the first 400 ms, the part a driver notices,
        // with the peaks rounded off by a soft limiter instead of clipping.
        val heard = min(total, ms(400.0))
        var energy = 0.0
        for (i in 0 until heard) energy += mix[i] * mix[i]
        val rms = sqrt(energy / heard).coerceAtLeast(1e-6)
        val match = (TARGET_RMS / rms).coerceIn(0.4, 2.2)
        val gain = LOUDNESS * character.level
        return ShortArray(total) { i -> (limit(mix[i] * match) * gain * Short.MAX_VALUE).roundToInt().toShort() }
    }

    // -----------------------------------------------------------------------------------------------------
    // Instruments
    // -----------------------------------------------------------------------------------------------------

    /**
     * Electric piano: an FM tone whose bite fades fast (the hammer on the tine), a detuned second voice for
     * width, a short bell-like tine on top and a quiet sub octave. Lower notes ring longer.
     */
    private fun ePiano(mix: DoubleArray, start: Int, n: NoteCtx) {
        val ring = 0.42 * sqrt(C6 / n.hz).coerceIn(0.8, 1.6)
        val w = 2 * PI * n.hz
        val w2 = 2 * PI * (n.hz + 1.6)
        render(mix, start, ring * 6) { i, t ->
            val idx = (0.7 + 0.9 * n.bright) * exp(-t / 0.09)
            val body = sin(w * t + idx * sin(w * t)) + 0.5 * sin(w2 * t + 0.8 * idx * sin(w2 * t))
            val tine = 0.2 * n.bright * sin(4 * w * t) * exp(-t / 0.045)
            val sub = 0.28 * sin(0.5 * w * t) * exp(-t / (ring * 1.3))
            attack(i, 10.0) * (exp(-t / ring) * body / 1.5 + tine + sub)
        }
    }

    /** Clean and exact: a sine with a hint of square, held for its length and cut off softly. */
    private fun digital(mix: DoubleArray, start: Int, n: NoteCtx) {
        val w = 2 * PI * n.hz
        val hold = min(n.gate * 0.8, SR * 0.22)
        render(mix, start, hold / SR + 0.05) { i, t ->
            val tone = sin(w * t) + 0.12 * n.bright * sin(3 * w * t)
            attack(i, 8.0) * release(i, hold, 25.0) * tone
        }
    }

    /**
     * A game console: a band-limited pulse wave whose notes start with a fast arpeggio (the classic sparkle),
     * held, then a little vibrato; optionally a triangle bass an octave lower.
     */
    private fun chip(duty: Double, arp: DoubleArray, bass: Boolean) =
        Instrument { mix, start, n ->
            val hold = n.gate * 0.92
            val frame = ms(16.7)
            var phase = 0.0
            var bassPhase = 0.0
            render(mix, start, hold / SR + 0.04) { i, t ->
                val step = i / frame
                val pitch =
                    when {
                        step < arp.size * 2 -> arp[step % arp.size]
                        t > 0.12 -> 1 + 0.008 * sin(2 * PI * 6 * (t - 0.12))
                        else -> 1.0
                    }
                phase += 2 * PI * n.hz * pitch / SR
                bassPhase += PI * n.hz / SR
                val env = attack(i, 8.0) * release(i, hold, 12.0) * (0.75 + 0.25 * exp(-t / 0.15))
                var v = pulse(phase, n.hz * pitch, duty)
                if (bass) v += 0.45 * triangle(bassPhase, n.hz / 2)
                env * v
            }
        }

    /**
     * The buzzer of an old PC: a hard square wave switched on and off without a fade, short gaps between the
     * notes (the speaker could only beep one tone at a time), a fast trill up a fifth on the brightest warnings
     * to fake a chord, and the thin, nasal sound of the tiny speaker (no bass).
     */
    private fun pcSpeaker(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = min(n.gate * 0.82, SR * 0.3)
        val trill = n.bright >= 0.95
        // The very first beep swells in over a few ms, so the car speakers do not click; the rest start hard.
        val onset = if (n.index == 0) 8.0 else 3.0
        val step = ms(PC_TRILL_MS)
        val thin = 1 - exp(-2 * PI * PC_SPEAKER_LOW_HZ / SR)
        var phase = 0.0
        var low = 0.0
        render(mix, start, hold / SR + 0.005) { i, _ ->
            val pitch = if (trill && (i / step) % 2 == 1) 1.5 else 1.0
            phase += 2 * PI * n.hz * pitch / SR
            val v = pulse(phase, n.hz * pitch, 0.5)
            low += thin * (v - low)
            attack(i, onset) * release(i, hold, 3.0) * (v - low)
        }
    }

    /**
     * Glass baubles and sleigh bells: an inharmonic glass ring with long, high partials, and a handful of small
     * bells shaken over each note.
     */
    private fun ornament(mix: DoubleArray, start: Int, n: NoteCtx) {
        val ratios = doubleArrayOf(1.0, 2.32, 4.25, 6.63)
        val amps = doubleArrayOf(1.0, 0.45, 0.22, 0.1)
        val decays = doubleArrayOf(0.9, 0.42, 0.2, 0.1)
        render(mix, start, 2.5) { i, t ->
            var v = 0.0
            for (k in ratios.indices) {
                val f = n.hz * ratios[k]
                if (f < NYQUIST_SAFE) v += amps[k] * sin(2 * PI * f * t) * exp(-t / decays[k])
            }
            attack(i, 9.0) * v
        }
        val rnd = java.util.Random(n.seed.toLong())
        repeat(4) { shake ->
            val at = start + ms(14.0 + shake * 42 + rnd.nextInt(14))
            val pitches = DoubleArray(3) { 4_600.0 + rnd.nextDouble() * 3_600 }
            render(mix, at, 0.09) { i, t ->
                var v = 0.0
                for (f in pitches) v += sin(2 * PI * f * t)
                0.07 * n.bright.coerceAtLeast(0.6) * attack(i, 2.0) * exp(-t / 0.022) * v
            }
        }
    }

    /** Christmas: a brass handbell with a glass bauble ringing along an octave higher. */
    private fun christmas(mix: DoubleArray, start: Int, n: NoteCtx) {
        ornament(mix, start, NoteCtx(n.hz * 2, null, n.gate, n.index, n.last, n.bright, n.seed))
        val w = 2 * PI * n.hz
        render(mix, start, 1.4) { i, t ->
            val v = sin(w * t) + 0.55 * sin(3 * w * t) * exp(-t / 0.2) + 0.25 * sin(0.5 * w * t)
            0.75 * attack(i, 6.0) * exp(-t / 0.5) * v
        }
    }

    /** Under every Christmas warning the sleigh trots by; the rest depends on the kind of warning. */
    private fun christmasScene(mix: DoubleArray, sound: AlertSound) {
        val seconds = mix.size / SR
        val trot = if (sound == AlertSound.SECTION_OVER) 65 else 150
        for (k in 0 until mix.size / ms(trot)) {
            sleighBells(mix, ms(6 + trot * k), if (k % 2 == 0) 0.75 else 0.45, sound.ordinal * 31 + k)
        }
        when (sound) {
            // Short, short, long on one note: everybody knows how that goes on.
            AlertSound.CAMERA -> celesta(mix, 0, 140, listOf(E6, E6, E6), 0.5)
            AlertSound.SECTION -> {
                celesta(mix, 0, 70, listOf(C5, E5, G5, C6, E6, G6), 0.45)
                chord(mix, seconds, listOf(C5 / 2, E5 / 2, G5 / 2), 0.3)
            }
            AlertSound.SECTION_END -> {
                celesta(mix, 0, 70, listOf(G6, E6, C6, G5, E5, C5), 0.45)
                chord(mix, seconds, listOf(C5 / 2, E5 / 2, G5 / 2), 0.3)
            }
            AlertSound.SECTION_OVER -> chord(mix, seconds, listOf(A5 / 4, C5 / 2, E5 / 2), 0.35)
            AlertSound.POLICE -> {
                tubularBell(mix, 0, B5 / 2, 0.5)
                tubularBell(mix, ms(320), G5 / 2, 0.5)
            }
            AlertSound.ACCIDENT -> {
                churchBell(mix, 0, 0.75)
                chord(mix, seconds, listOf(E4 / 2, G4 / 2, B5 / 4), 0.4)
            }
            AlertSound.HAZARD -> {
                tubularBell(mix, 0, A5 / 2, 0.55)
                tubularBell(mix, ms(360), F5 / 2, 0.55)
                chord(mix, seconds, listOf(A5 / 4, C5 / 2, F5 / 2), 0.35)
            }
            // The elves are at work.
            AlertSound.ROADWORK -> listOf(0, 180, 360).forEach { hammer(mix, ms(it)) }
            // Ho, ho, ho.
            AlertSound.JAM ->
                listOf(0, 270, 540).forEach { voices(mix, ms(it), 0.26, 150.0, 118.0, level = 1.3, open = true) }
            AlertSound.CLOSED -> {
                churchBell(mix, 0, 0.6)
                churchBell(mix, ms(560), 0.6)
            }
            AlertSound.NOTICE -> celesta(mix, 0, 90, listOf(A5, C6, E6), 0.5)
            AlertSound.MATRIX -> celesta(mix, 0, 55, listOf(D6 / 2, G5, B5, D6, G6), 0.5)
            // Reindeer in a hurry.
            AlertSound.OVERSPEED -> listOf(0, 110, 330, 440, 660, 770).forEach { hoof(mix, ms(it), it % 330 == 0) }
        }
    }

    /** One shake of a strap of sleigh bells: a dozen small bells, each a hair later and at its own pitch. */
    private fun sleighBells(mix: DoubleArray, start: Int, level: Double, seed: Int) {
        val rnd = java.util.Random(seed * 131L + 7)
        repeat(12) {
            val hz = 3_300 + rnd.nextDouble() * 4_400
            val loud = level * (0.05 + 0.05 * rnd.nextDouble())
            val ring = 0.03 + 0.05 * rnd.nextDouble()
            render(mix, start + ms(rnd.nextDouble() * 28), 0.3) { i, t ->
                val v = sin(2 * PI * hz * t) + 0.5 * sin(2 * PI * hz * 1.51 * t) * exp(-t / 0.02)
                loud * attack(i, 2.0) * exp(-t / ring) * v
            }
        }
        noise(mix, start, 0.06, seed + 900, level * 0.09, highpass = true) { t -> attack(t, 0.004) * exp(-t / 0.018) }
    }

    /** A celesta playing [notes], one every [every] milliseconds. */
    private fun celesta(mix: DoubleArray, start: Int, every: Int, notes: List<Double>, level: Double) =
        notes.forEachIndexed { k, hz ->
            val w = 2 * PI * hz
            render(mix, start + ms(every * k), 0.9) { i, t ->
                val v = sin(w * t) + 0.3 * sin(4 * w * t) * exp(-t / 0.06) + 0.2 * sin(2 * w * t) * exp(-t / 0.15)
                level * attack(i, 6.0) * exp(-t / 0.28) * v
            }
        }

    /** A choir humming a chord. */
    private fun chord(mix: DoubleArray, seconds: Double, notes: List<Double>, level: Double) =
        notes.forEach { voices(mix, 0, seconds, it, it, level) }

    private fun tubularBell(mix: DoubleArray, start: Int, hz: Double, level: Double) {
        doubleArrayOf(1.0, 2.0, 2.99, 4.17, 5.43).forEachIndexed { k, part ->
            val w = 2 * PI * hz * part
            render(mix, start, 1.4) { i, t ->
                level * attack(i, 6.0) * exp(-t / (0.8 / (1 + 0.6 * k))) * sin(w * t) / (1 + 0.5 * k)
            }
        }
    }

    /** The big bell in the church tower: a major one, unlike the cracked bell of the haunted house. */
    private fun churchBell(mix: DoubleArray, start: Int, level: Double) {
        doubleArrayOf(0.5, 1.0, 1.25, 1.5, 2.0, 3.0, 4.1).forEachIndexed { k, part ->
            val w = 2 * PI * 196 * part
            render(mix, start, 1.5) { i, t ->
                val beat = 1 + 0.15 * sin(2 * PI * 3.2 * t + k)
                level * attack(i, 6.0) * exp(-t / (1.1 / (1 + 0.4 * k))) * beat * sin(w * t) / (1 + 0.35 * k)
            }
        }
    }

    /** A tap on wood with the ting of a small anvil. */
    private fun hammer(mix: DoubleArray, start: Int) {
        knock(mix, start, level = 0.7)
        for (hz in doubleArrayOf(2_093.0, 3_520.0)) {
            render(mix, start, 0.4) { i, t -> 0.25 * attack(i, 6.0) * exp(-t / 0.09) * sin(2 * PI * hz * t) }
        }
    }

    private fun hoof(mix: DoubleArray, start: Int, low: Boolean) {
        val hz = if (low) 520.0 else 690.0
        render(mix, start, 0.12) { i, t -> 1.1 * attack(i, 5.0) * exp(-t / 0.022) * sin(2 * PI * hz * t) }
    }

    /** Winter: a music box of ice, and a wet finger on the rim of a glass that swells after every note. */
    private fun ice(mix: DoubleArray, start: Int, n: NoteCtx) {
        musicBox(mix, start, n)
        val w = PI * n.hz
        render(mix, start, 1.4) { i, t ->
            val v = sin(w * t) + 0.5 * sin(w * 1.003 * t) + 0.18 * sin(2 * w * t)
            0.4 * attack(i, 80.0) * exp(-t / 0.55) * (1 + 0.15 * sin(2 * PI * 5 * t)) * v
        }
        val rnd = java.util.Random(n.seed * 17L)
        repeat(3) { flake(mix, start + ms(40 + rnd.nextInt(180)), 3_000 + 3_500 * rnd.nextDouble(), 0.12) }
    }

    /** Under every winter warning an icy wind and bells far off in the snow; the rest depends on the warning. */
    private fun winterScene(mix: DoubleArray, sound: AlertSound) {
        val seconds = mix.size / SR
        icyWind(mix, seconds, sound.ordinal)
        for (k in 0 until mix.size / ms(210)) sleighBells(mix, ms(60 + 210 * k), 0.28, sound.ordinal * 37 + k)
        when (sound) {
            AlertSound.CAMERA -> icicles(mix, 0, 45, rising = true, count = 8)
            AlertSound.SECTION -> icicles(mix, 0, 70, rising = true, count = 7)
            AlertSound.SECTION_END -> icicles(mix, 0, 70, rising = false, count = 7)
            AlertSound.SECTION_OVER -> repeat(4) { skate(mix, ms(150 * it), 0.13, it) }
            AlertSound.POLICE -> {
                tubularBell(mix, 0, B5, 0.35)
                tubularBell(mix, ms(320), G5, 0.35)
            }
            AlertSound.ACCIDENT -> {
                iceCrack(mix, 0, 1.2)
                iceCrack(mix, ms(330), 0.8)
            }
            AlertSound.HAZARD -> {
                iceCrack(mix, 0, 0.8)
                voices(mix, 0, seconds, 220.0, 174.6, level = 0.35)
            }
            // Boots in fresh snow.
            AlertSound.ROADWORK -> listOf(0, 260, 520).forEachIndexed { k, at -> crunch(mix, ms(at), k) }
            AlertSound.JAM -> {
                voices(mix, 0, seconds, 131.0, 110.0, level = 0.5)
                listOf(0, 420, 840).forEachIndexed { k, at -> crunch(mix, ms(at), k + 5) }
            }
            AlertSound.CLOSED -> {
                icicles(mix, 0, 50, rising = false, count = 6)
                iceCrack(mix, ms(300), 1.0)
            }
            AlertSound.NOTICE -> icicles(mix, 0, 90, rising = true, count = 3)
            AlertSound.MATRIX -> icicles(mix, 0, 30, rising = true, count = 6)
            AlertSound.OVERSPEED -> {
                skate(mix, 0, 0.3, 1)
                skate(mix, ms(380), 0.4, 2)
            }
        }
    }

    /** Wind that whistles: noise through a narrow, wandering filter. */
    private fun icyWind(mix: DoubleArray, seconds: Double, seed: Int) {
        val rnd = java.util.Random(seed * 53L + 11)
        var low = 0.0
        var band = 0.0
        render(mix, 0, seconds) { i, t ->
            val hz = 850 + 380 * sin(2 * PI * 0.9 * t + seed) + 120 * sin(2 * PI * 2.3 * t)
            val f = 2 * sin(PI * hz / SR)
            low += f * band
            band += f * (rnd.nextDouble() * 2 - 1 - low - 0.09 * band)
            0.16 * attack(i, 160.0) * band
        }
    }

    private fun flake(mix: DoubleArray, start: Int, hz: Double, level: Double) =
        render(mix, start, 0.35) { i, t -> level * attack(i, 7.0) * exp(-t / 0.07) * sin(2 * PI * hz * t) }

    /** Fingers along a row of icicles, up or down a pentatonic scale. */
    private fun icicles(mix: DoubleArray, start: Int, every: Int, rising: Boolean, count: Int) {
        val scale = doubleArrayOf(1.0, 1.125, 1.25, 1.5, 1.667)
        repeat(count) { k ->
            val step = if (rising) k else count - 1 - k
            val hz = C6 * scale[step % 5] * (1 + step / 5)
            for ((part, loud) in listOf(1.0 to 0.42, 2.76 to 0.2, 5.4 to 0.08)) {
                if (hz * part < NYQUIST_SAFE) flake(mix, start + ms(every * k), hz * part, loud)
            }
        }
    }

    /**
     * Ice on a lake that cracks: a snap, and the strange falling "pyoo" of high tones that travel through ice
     * faster than low ones.
     */
    private fun iceCrack(mix: DoubleArray, start: Int, level: Double) {
        noise(mix, start, 0.12, start + 71, level * 0.6, highpass = true) { t -> attack(t, 0.006) * exp(-t / 0.018) }
        var phase = 0.0
        render(mix, start, 0.6) { i, t ->
            phase += 2 * PI * (150 + 2_600 * exp(-t / 0.045)) / SR
            level * 0.7 * attack(i, 6.0) * exp(-t / 0.16) * sin(phase)
        }
    }

    /** A step in fresh snow: many tiny grains giving way. */
    private fun crunch(mix: DoubleArray, start: Int, seed: Int) {
        val rnd = java.util.Random(seed * 419L + 3)
        repeat(26) {
            val at = rnd.nextDouble()
            val grain = 0.5 * (0.3 + 0.7 * sin(PI * at)) * rnd.nextDouble()
            noise(mix, start + ms(170 * at), 0.02, seed * 100 + it, grain, highpass = true) { t ->
                attack(t, 0.004) * exp(-t / 0.005)
            }
        }
        noise(mix, start, 0.2, seed + 77, 0.35, highpass = false) { t -> attack(t, 0.03) * exp(-t / 0.05) }
    }

    /** A skate cutting over the ice. */
    private fun skate(mix: DoubleArray, start: Int, seconds: Double, seed: Int) =
        noise(mix, start, seconds + 0.05, seed + 313, 0.55, highpass = true) { t ->
            val x = (t / seconds).coerceIn(0.0, 1.0)
            sin(PI * x) * (0.7 + 0.3 * sin(2 * PI * 70 * t))
        }

    /**
     * A theremin in an empty hall: a voice that glides from the note before, with a slow, widening vibrato and a
     * hollow overtone, over a low drone that comes in with the first note.
     */
    private fun theremin(mix: DoubleArray, start: Int, n: NoteCtx) {
        val from = n.prevHz ?: (n.hz * 0.94)
        val hold = n.gate + ms(25.0)
        var phase = 0.0
        render(mix, start, hold / SR + 0.15) { i, t ->
            val glide = from + (n.hz - from) * (1 - exp(-t / 0.035))
            val depth = 0.016 * min(1.0, t / 0.15)
            val f = glide * (1 + depth * sin(2 * PI * 5.2 * t) + 0.003 * sin(2 * PI * 0.9 * t))
            phase += 2 * PI * f / SR
            val tone = sin(phase) + 0.22 * sin(2 * phase) + 0.08 * sin(3 * phase)
            attack(i, 45.0) * release(i, hold.toDouble(), 120.0) * tone
        }
        if (n.index == 0) {
            val low = n.hz / 2
            render(mix, start, mix.size.toDouble() / SR) { i, t ->
                val drone = sin(2 * PI * low * t) + 0.5 * sin(2 * PI * low * 1.414 * t)
                0.16 * attack(i, 90.0) * drone * exp(-t / 1.2)
            }
        }
    }

    /** The haunted house: the theremin, a music box that is out of tune, and a church organ far away. */
    private fun haunted(mix: DoubleArray, start: Int, n: NoteCtx) {
        theremin(mix, start, n)
        // The music box: every note a little flat or sharp, with a tritone ringing along.
        val off = if (n.index % 2 == 0) 1.012 else 0.989
        val w = 2 * PI * n.hz * 4 * off
        render(mix, start, 0.6) { i, t ->
            val ping = sin(w * t) + 0.5 * sin(2.76 * w * t) * exp(-t / 0.05) + 0.35 * sin(1.414 * w * t)
            0.22 * attack(i, 3.0) * exp(-t / 0.16) * ping
        }
        if (n.index == 0) organ(mix, start, mix.size / SR, n.hz / 2, level = 0.13)
    }

    /** What happens in the house, per kind of warning; under all of them the wind. */
    private fun hauntedScene(mix: DoubleArray, sound: AlertSound) {
        val seconds = mix.size / SR
        wind(mix, seconds, sound.ordinal)
        when (sound) {
            AlertSound.CAMERA -> {
                shriek(mix, 0, 0.12)
                shriek(mix, ms(140), 0.12)
                shriek(mix, ms(280), 0.4)
            }
            AlertSound.SECTION -> voices(mix, 0, seconds, 196.0, 294.0, level = 0.5)
            AlertSound.SECTION_END -> {
                voices(mix, 0, seconds, 262.0, 165.0, level = 0.4)
                toll(mix, ms(280), 131.0, level = 0.45)
            }
            AlertSound.SECTION_OVER -> repeat(6) { shriek(mix, ms(100 * it), 0.085) }
            AlertSound.POLICE -> howl(mix, 0, seconds)
            AlertSound.ACCIDENT -> {
                thunder(mix, 0, seconds, level = 1.3)
                organ(mix, 0, seconds, 147.0, level = 0.42)
                shriek(mix, ms(300), 0.35)
            }
            AlertSound.HAZARD -> {
                organ(mix, 0, seconds, 110.0, level = 0.35)
                voices(mix, 0, seconds, 330.0, 233.0, level = 0.4)
            }
            AlertSound.ROADWORK -> listOf(0, 180, 360).forEach { knock(mix, ms(it)) }
            AlertSound.JAM -> voices(mix, 0, seconds, 98.0, 73.0, level = 0.75, open = true)
            AlertSound.CLOSED -> {
                creak(mix, 0, 0.55)
                knock(mix, ms(560), level = 1.3)
                thunder(mix, ms(560), seconds, level = 0.7)
            }
            AlertSound.NOTICE -> {
                // An owl.
                hoot(mix, 0, 0.16)
                hoot(mix, ms(230), 0.4)
            }
            AlertSound.MATRIX -> {
                toll(mix, 0, 233.0, level = 0.35)
                toll(mix, ms(220), 330.0, level = 0.45)
            }
            AlertSound.OVERSPEED -> listOf(0, 170, 600, 770).forEach { heartbeat(mix, ms(it)) }
        }
    }

    /** Violins stabbing a semitone apart, high up. */
    private fun shriek(mix: DoubleArray, start: Int, seconds: Double) {
        val phases = DoubleArray(3)
        val hz = doubleArrayOf(1245.0, 1319.0, 1865.0)
        render(mix, start, seconds + 0.08) { i, t ->
            var v = 0.0
            for (k in hz.indices) {
                val f = hz[k] * (1 + 0.012 * sin(2 * PI * (6.5 + k) * t) + 0.03 * exp(-t / 0.03))
                phases[k] += 2 * PI * f / SR
                v += saw(phases[k], f, 5200.0)
            }
            0.2 * attack(i, 7.0) * release(i, seconds * SR, 80.0) * v
        }
    }

    /**
     * Ghostly voices gliding from one pitch to another: harmonics shaped by the mouth, three singers a little
     * apart. [open] says "aah" (a moan), otherwise "ooh".
     */
    private fun voices(
        mix: DoubleArray,
        start: Int,
        seconds: Double,
        fromHz: Double,
        toHz: Double,
        level: Double,
        open: Boolean = false,
    ) {
        val first = if (open) 640.0 else 340.0
        val second = if (open) 1080.0 else 780.0
        for (singer in 0..2) {
            var phase = singer * 1.7
            val detune = 1 + (singer - 1) * 0.011
            render(mix, start, seconds) { i, t ->
                val x = smooth(t / (seconds * 0.8))
                val vibrato = 1 + 0.014 * sin(2 * PI * (4.6 + 0.5 * singer) * t + singer)
                val f = fromHz * (toHz / fromHz).pow(x) * detune * vibrato
                phase += 2 * PI * f / SR
                var v = 0.0
                for (k in 1..12) {
                    val h = k * f
                    val mouth = bump(h, first, 130.0) + 0.45 * bump(h, second, 170.0) + 0.06 * bump(h, 2500.0, 400.0)
                    v += mouth * sin(k * phase)
                }
                level * 0.5 * attack(i, 90.0) * release(i, seconds * SR * 0.75, seconds * 250) * v
            }
        }
    }

    private fun bump(hz: Double, center: Double, width: Double): Double {
        val x = (hz - center) / width
        return exp(-x * x / 2)
    }

    /** A wolf: up, held, and slowly down again. */
    private fun howl(mix: DoubleArray, start: Int, seconds: Double) {
        var phase = 0.0
        render(mix, start, seconds) { i, t ->
            val x = t / seconds
            val f = 260 + 330 * smooth(x / 0.3) - 190 * smooth((x - 0.55) / 0.45) + 7 * sin(2 * PI * 5.5 * t)
            phase += 2 * PI * f / SR
            val v = sin(phase) + 0.45 * sin(2 * phase) + 0.18 * sin(3 * phase)
            0.55 * attack(i, 70.0) * release(i, seconds * SR * 0.7, seconds * 300) * v
        }
    }

    /** A church organ on a diminished chord. */
    private fun organ(mix: DoubleArray, start: Int, seconds: Double, hz: Double, level: Double) {
        for (step in doubleArrayOf(1.0, 1.1892, 1.4142, 2.0)) {
            val w = 2 * PI * hz * step
            render(mix, start, seconds) { i, t ->
                val tremble = 1 + 0.18 * sin(2 * PI * 6.1 * t)
                val pipe = sin(w * t) + 0.6 * sin(2 * w * t) + 0.35 * sin(3 * w * t) + 0.3 * sin(4 * w * t)
                level * 0.4 * attack(i, 35.0) * exp(-t / 0.9) * tremble * pipe
            }
        }
    }

    private fun wind(mix: DoubleArray, seconds: Double, seed: Int) =
        noise(mix, 0, seconds, 400 + seed, level = 0.2, highpass = false) { t ->
            attack(t, 0.2) * (0.6 + 0.4 * sin(2 * PI * 1.3 * t + seed))
        }

    /** A crack, then a rolling rumble. */
    private fun thunder(mix: DoubleArray, start: Int, seconds: Double, level: Double) {
        noise(mix, start, 0.18, 501, level * 0.35, highpass = true) { t -> attack(t, 0.006) * exp(-t / 0.04) }
        noise(mix, start, seconds, 502, level, highpass = false) { t ->
            attack(t, 0.02) * exp(-t / 0.55) * (0.65 + 0.35 * sin(2 * PI * 7 * t) * sin(2 * PI * 2.7 * t))
        }
    }

    /** Knuckles on an old wooden door. */
    private fun knock(mix: DoubleArray, start: Int, level: Double = 1.0) {
        render(mix, start, 0.25) { i, t ->
            val wood = sin(2 * PI * 172 * t) * exp(-t / 0.05) + 0.5 * sin(2 * PI * 431 * t) * exp(-t / 0.02)
            level * attack(i, 7.0) * wood
        }
    }

    /** A door on rusty hinges: ticks that speed up and slow down, each ringing in the wood. */
    private fun creak(mix: DoubleArray, start: Int, seconds: Double) {
        var t = 0.0
        var k = 0
        while (t < seconds) {
            val x = t / seconds
            val ring = 620 + 520 * sin(PI * x)
            val loud = 0.4 * (0.4 + 0.6 * sin(PI * x)) * (0.8 + 0.2 * (k % 3))
            render(mix, start + (t * SR).toInt(), 0.03) { i, s ->
                loud * attack(i, 0.7) * exp(-s / 0.007) * (sin(2 * PI * ring * s) + 0.6 * sin(2 * PI * 2.3 * ring * s))
            }
            t += 1 / (45 + 70 * sin(PI * x))
            k++
        }
    }

    /** A cracked bell in the tower. */
    private fun toll(mix: DoubleArray, start: Int, hz: Double, level: Double) {
        val parts = doubleArrayOf(0.5, 1.0, 1.19, 1.52, 2.0, 2.74, 3.76)
        parts.forEachIndexed { k, part ->
            val w = 2 * PI * hz * part
            render(mix, start, 1.4) { i, t ->
                level * attack(i, 4.0) * exp(-t / (0.9 / (1 + 0.5 * k))) * sin(w * t) / (1 + 0.4 * k)
            }
        }
    }

    private fun hoot(mix: DoubleArray, start: Int, seconds: Double) {
        var phase = 0.0
        render(mix, start, seconds + 0.1) { i, t ->
            val f = 370 * (1 + 0.06 * sin(PI * min(1.0, t / seconds)) + 0.008 * sin(2 * PI * 9 * t))
            phase += 2 * PI * f / SR
            0.8 * attack(i, 30.0) * release(i, seconds * SR, 90.0) * (sin(phase) + 0.15 * sin(2 * phase))
        }
    }

    private fun heartbeat(mix: DoubleArray, start: Int) {
        var phase = 0.0
        render(mix, start, 0.25) { i, t ->
            phase += 2 * PI * (62 + 70 * exp(-t / 0.02)) / SR
            1.1 * attack(i, 6.0) * exp(-t / 0.07) * (sin(phase) + 0.4 * sin(2 * phase))
        }
    }

    /**
     * Brass with steam: a sawtooth whose filter opens as it is blown, a slow vibrato, a hiss of steam at the
     * start of every note and a long one after the last.
     */
    private fun steam(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = n.gate * 0.95
        var phase = 0.0
        render(mix, start, hold / SR + 0.1) { i, t ->
            val vib = if (t > 0.12) 1 + 0.004 * sin(2 * PI * 5 * (t - 0.12)) else 1.0
            phase += 2 * PI * n.hz * vib / SR
            val cutoff = n.hz * (1.3 + (2.5 + 2.5 * n.bright) * (1 - exp(-t / 0.05)))
            attack(i, 25.0) * release(i, hold, 90.0) * saw(phase, n.hz, cutoff) * 0.8
        }
        noise(mix, start + ms(8.0), 0.14, n.seed, level = 0.09, highpass = true) { t ->
            attack(t, 0.006) *
                exp(-t / 0.05)
        }
        if (n.last) {
            noise(mix, start + n.gate, 0.4, n.seed + 1, level = 0.12, highpass = true) { t ->
                attack(t, 0.03) *
                    exp(-t / 0.12)
            }
        }
    }

    /** A steam train's chord whistle: three tones that sag into pitch, with breath, held for the note. */
    private fun whistle(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = n.gate * 0.94
        val chord = doubleArrayOf(1.0, 1.26, 1.5)
        render(mix, start, hold / SR + 0.12) { i, t ->
            val sag = 1 - 0.03 * exp(-t / 0.05)
            var v = 0.0
            for (r in chord) {
                val f = n.hz * r * sag
                v += sin(2 * PI * f * t) + 0.15 * sin(4 * PI * f * t)
            }
            attack(i, 30.0) * release(i, hold, 90.0) * v / 3
        }
        noise(mix, start + ms(5.0), hold / SR + 0.1, n.seed, level = 0.05, highpass = false) { t ->
            attack(t, 0.03) * (if (t * SR < hold) 1.0 else exp(-(t - hold / SR) / 0.05))
        }
    }

    /** Synthwave lead: three detuned saws through a filter that closes after the strike, over a sub octave. */
    private fun synthwave(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = n.gate * 0.9
        val detune = doubleArrayOf(0.994, 1.0, 1.006)
        render(mix, start, hold / SR + 0.08) { i, t ->
            val cutoff = n.hz * (1.6 + (3 + 3 * n.bright) * exp(-t / 0.12))
            var v = 0.0
            for (d in detune) v += saw(2 * PI * n.hz * d * t, n.hz * d, cutoff)
            v = v / 3 + 0.4 * sin(PI * n.hz * t)
            attack(i, 9.0) * release(i, hold, 70.0) * v
        }
    }

    /** Fireworks: each note whistles up and bursts as a bright bell; after the last one, crackling. */
    private fun firework(mix: DoubleArray, start: Int, n: NoteCtx) {
        var phase = 0.0
        render(mix, start, 0.08) { i, t ->
            val f = n.hz * (0.45 + 0.55 * min(1.0, t / 0.065))
            phase += 2 * PI * f / SR
            0.22 * attack(i, 10.0) * release(i, ms(70.0).toDouble(), 10.0) * sin(phase)
        }
        val pop = start + ms(60.0)
        val w = 2 * PI * n.hz
        render(mix, pop, 2.5) { i, t ->
            val idx = 2.4 * n.bright * exp(-t / 0.06)
            attack(i, 4.0) * exp(-t / 0.5) * sin(w * t + idx * sin(2 * w * t))
        }
        if (n.last) {
            val rnd = java.util.Random(n.seed.toLong())
            repeat(26) {
                val at = pop + ms(90.0 + rnd.nextDouble() * 380)
                noise(
                    mix,
                    at,
                    0.006,
                    n.seed + it,
                    level = 0.18 * (0.4 + rnd.nextDouble() * 0.6),
                    highpass = true,
                ) { t ->
                    attack(t, 0.0008) * exp(-t / 0.0015)
                }
            }
        }
    }

    /** Wooden marimba: a soft mallet, the bar's fourth-harmonic overtone and a resonating body. */
    private fun marimba(mix: DoubleArray, start: Int, n: NoteCtx) {
        val ring = 0.35 * sqrt(C6 / n.hz).coerceIn(0.8, 1.6)
        val w = 2 * PI * n.hz
        render(mix, start, ring * 6) { i, t ->
            val strike = sin(w * t + 1.2 * n.bright * exp(-t / 0.02) * sin(w * t))
            val over = 0.35 * sin(4 * w * t) * exp(-t / 0.05)
            val reso = 0.15 * sin(2 * w * t) * exp(-t / 0.12)
            attack(i, 8.0) * (exp(-t / ring) * strike + over + reso)
        }
        noise(mix, start + ms(3.0), 0.02, n.seed, level = 0.04, highpass = false) { t -> exp(-t / 0.004) }
    }

    /** A music box: comb tines with a slightly detuned twin, a fast-fading upper mode and the mechanism's tick. */
    private fun musicBox(mix: DoubleArray, start: Int, n: NoteCtx) {
        val w = 2 * PI * n.hz
        render(mix, start, 3.0) { i, t ->
            val tine = sin(w * t) + 0.4 * sin((w + 2 * PI * 0.8) * t)
            val upper = 0.3 * sin(3 * w * t) * exp(-t / 0.12) + 0.12 * sin(5.4 * w * t) * exp(-t / 0.04)
            attack(i, 8.0) * (exp(-t / 0.7) * tine / 1.4 + upper)
        }
        noise(mix, start + ms(3.0), 0.01, n.seed, level = 0.035, highpass = true) { t -> exp(-t / 0.002) }
    }

    /** Steel drum: bright harmonic partials whose pitch settles just after the strike. */
    private fun steelpan(mix: DoubleArray, start: Int, n: NoteCtx) {
        val ratios = doubleArrayOf(1.0, 2.0, 3.0, 4.2)
        val amps = doubleArrayOf(1.0, 0.6, 0.25 * n.bright + 0.1, 0.12)
        val decays = doubleArrayOf(0.45, 0.3, 0.15, 0.08)
        val phases = DoubleArray(ratios.size)
        render(mix, start, 2.4) { i, t ->
            val bend = 1 + 0.012 * exp(-t / 0.03)
            var v = 0.0
            for (k in ratios.indices) {
                phases[k] += 2 * PI * n.hz * ratios[k] * bend / SR
                v += amps[k] * sin(phases[k]) * exp(-t / decays[k])
            }
            attack(i, 8.0) * v / 1.6
        }
    }

    /** A wooden flute that chirps up into each note like a bird, with breath and a late vibrato. */
    private fun flute(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = n.gate * 0.92
        var phase = 0.0
        render(mix, start, hold / SR + 0.12) { i, t ->
            val chirp = 0.88 + 0.12 * min(1.0, t / 0.03)
            val vib = if (t > 0.12) 1 + 0.008 * sin(2 * PI * 5 * (t - 0.12)) else 1.0
            phase += 2 * PI * n.hz * chirp * vib / SR
            val tone = sin(phase) + 0.18 * sin(2 * phase) + 0.06 * sin(3 * phase)
            attack(i, 30.0) * release(i, hold, 100.0) * tone
        }
        noise(mix, start + ms(4.0), hold / SR, n.seed, level = 0.045, highpass = false) { t ->
            attack(t, 0.02) *
                (0.4 + 0.6 * exp(-t / 0.04))
        }
    }

    /** Vibraphone with its motor running: soft mallets, a fourth-harmonic overtone and a slow tremolo. */
    private fun vibes(mix: DoubleArray, start: Int, n: NoteCtx) {
        val w = 2 * PI * n.hz
        render(mix, start, 3.0) { i, t ->
            val tremolo = 1 - 0.35 * (0.5 + 0.5 * sin(2 * PI * 5.5 * t))
            val bar =
                sin(w * t) * exp(-t / 0.9) + 0.25 * n.bright * sin(4 * w * t) * exp(-t / 0.2) +
                    0.05 * sin(10 * w * t) * exp(-t / 0.05)
            attack(i, 12.0) * tremolo * bar
        }
    }

    /** A toy xylophone: a hard mallet and short bright bars; the last bar ends on a small spring. */
    private fun xylophone(mix: DoubleArray, start: Int, n: NoteCtx) {
        val w = 2 * PI * n.hz
        render(mix, start, 1.5) { i, t ->
            val bar =
                sin(w * t) * exp(-t / 0.18) + 0.4 * sin(3 * w * t) * exp(-t / 0.06) +
                    0.15 * n.bright * sin(6 * w * t) * exp(-t / 0.025)
            attack(i, 8.0) * bar
        }
        noise(mix, start + ms(2.5), 0.015, n.seed, level = 0.06, highpass = true) { t -> exp(-t / 0.003) }
        if (n.last) {
            var phase = 0.0
            render(mix, start + ms(40.0), 0.5) { i, t ->
                phase += 2 * PI * (n.hz / 2) * (1 + 0.04 * sin(2 * PI * 18 * t) * exp(-t / 0.15)) / SR
                0.18 * attack(i, 10.0) * exp(-t / 0.18) * sin(phase)
            }
        }
    }

    /** Candy bubbles: a rising bloop on every note over a soft, round body. */
    private fun bubble(mix: DoubleArray, start: Int, n: NoteCtx) {
        var phase = 0.0
        val w = 2 * PI * n.hz
        render(mix, start, 1.4) { i, t ->
            phase += 2 * PI * n.hz * (1 + 0.6 * (1 - exp(-t / 0.04))) / SR
            val bloop = sin(phase) * exp(-t / 0.07)
            val body = 0.5 * sin(w * t) * exp(-t / 0.2)
            attack(i, 8.0) * (bloop + body)
        }
    }

    /**
     * A plucked string (Karplus-Strong): a burst of noise in a tuned delay line that rings down. [bright] sets how
     * much of the burst's top end it keeps; [drive] above 1 makes it an overdriven electric guitar.
     */
    private fun pluck(decay: Double, bright: Double, drive: Double) =
        Instrument { mix, start, n ->
            val period = SR / n.hz
            val length = period.toInt().coerceAtLeast(2)
            val frac = period - length
            val line = DoubleArray(length + 1)
            val rnd = java.util.Random(n.seed.toLong())
            var lp = 0.0
            for (k in line.indices) {
                lp += (0.3 + 0.7 * bright) * (rnd.nextDouble() * 2 - 1 - lp)
                line[k] = lp
            }
            var pos = 0
            var prev = 0.0
            val k = if (drive > 1) tanh(drive) else 1.0
            val count = min(mix.size - start, (SR * 2.5).toInt())
            for (i in 0 until count) {
                val a = line[pos]
                val b = line[(pos + 1) % line.size]
                // Averaging two neighbours damps the string; the fraction keeps it in tune.
                val next = decay * ((1 - frac) * a + frac * b + prev) / 2
                prev = a
                line[pos] = next
                pos = (pos + 1) % line.size
                val v = if (drive > 1) tanh(a * drive) / k else a
                mix[start + i] += attack(i, 12.0) * v * 1.4
            }
        }

    /** A space station: a ring-modulated tone that drops into pitch, through a small radio with static. */
    private fun scifi(mix: DoubleArray, start: Int, n: NoteCtx) {
        val hold = n.gate * 0.88
        var phase = 0.0
        render(mix, start, hold / SR + 0.07) { i, t ->
            val f = n.hz * (1 + exp(-t / 0.012))
            phase += 2 * PI * f / SR
            val ring = sin(phase) * sin(phase * 1.5)
            attack(i, 8.0) * release(i, hold, 60.0) * (0.65 * sin(phase) + 0.45 * ring)
        }
        noise(mix, start + ms(4.0), hold / SR, n.seed, level = 0.02, highpass = true) { t -> attack(t, 0.01) }
    }

    /**
     * A bell with the partials of a cast bell (hum, prime, minor third, fifth, nominal and above). [decayScale]
     * sets how long it rings; [clack] adds the knock of a pinball machine's chime.
     */
    private fun bell(decayScale: Double, clack: Boolean) =
        Instrument { mix, start, n ->
            val ratios = doubleArrayOf(0.5, 1.0, 1.2, 1.5, 2.0, 2.5, 3.0)
            val amps = doubleArrayOf(0.5, 1.0, 0.6, 0.35, 0.5, 0.2 * n.bright, 0.15 * n.bright)
            val decays = doubleArrayOf(1.8, 1.2, 0.9, 0.7, 0.6, 0.35, 0.25)
            render(mix, start, 3.0 * decayScale) { i, t ->
                var v = 0.0
                for (k in ratios.indices) {
                    val f = n.hz * ratios[k]
                    if (f < NYQUIST_SAFE) v += amps[k] * sin(2 * PI * f * t) * exp(-t / (decays[k] * decayScale))
                }
                attack(i, 8.0) * v / 2
            }
            if (clack) {
                noise(
                    mix,
                    start + ms(3.0),
                    0.02,
                    n.seed,
                    level = 0.15,
                    highpass = false,
                ) { t -> exp(-t / 0.004) }
            }
        }

    /** A low thump under the first note of an urgent warning: a short drop in pitch, felt more than heard. */
    private fun thump(mix: DoubleArray, start: Int, firstHz: Double) {
        var f = firstHz
        while (f > 110) f /= 2
        var phase = 0.0
        render(mix, start, 0.4) { i, t ->
            phase += 2 * PI * f * (1 + exp(-t / 0.03)) / SR
            0.45 * attack(i, 9.0) * exp(-t / 0.12) * sin(phase)
        }
    }

    // -----------------------------------------------------------------------------------------------------
    // Building blocks
    // -----------------------------------------------------------------------------------------------------

    /** Adds [voice] (sample index and time in seconds) to [mix] from [start], for at most [seconds]. */
    private inline fun render(mix: DoubleArray, start: Int, seconds: Double, voice: (Int, Double) -> Double) {
        if (start >= mix.size) return
        val count = min(mix.size - start, (seconds * SR).toInt())
        for (i in 0 until count) mix[start + i] += voice(i, i / SR)
    }

    /** Filtered noise from [start] for [seconds], shaped by [envelope] (time in seconds). */
    private inline fun noise(
        mix: DoubleArray,
        start: Int,
        seconds: Double,
        seed: Int,
        level: Double,
        highpass: Boolean,
        envelope: (Double) -> Double,
    ) {
        val rnd = java.util.Random(seed * 7919L + 17)
        var low = 0.0
        render(mix, start, seconds) { _, t ->
            val white = rnd.nextDouble() * 2 - 1
            low += 0.18 * (white - low)
            level * envelope(t) * (if (highpass) white - low else low * 2.2)
        }
    }

    /** A band-limited sawtooth at [phase], its harmonics above [cutoff] rolled off like a filter. */
    private fun saw(phase: Double, hz: Double, cutoff: Double): Double {
        var v = 0.0
        val top = min(NYQUIST_SAFE / hz, cutoff * 4 / hz).toInt().coerceAtLeast(1)
        for (k in 1..top) {
            val r = k * hz / cutoff
            v += sin(k * phase) / k / sqrt(1 + r * r * r * r)
        }
        return v * 0.6
    }

    /** A band-limited pulse wave of [duty]: the difference of two sawtooths. */
    private fun pulse(phase: Double, hz: Double, duty: Double): Double {
        var v = 0.0
        val top = (NYQUIST_SAFE / hz).toInt().coerceIn(1, 40)
        for (k in 1..top) v += (sin(k * phase) - sin(k * (phase - 2 * PI * duty))) / k
        return v * 0.5
    }

    /** A band-limited triangle wave. */
    private fun triangle(phase: Double, hz: Double): Double {
        var v = 0.0
        var k = 1
        var sign = 1.0
        while (k * hz < NYQUIST_SAFE && k < 30) {
            v += sign * sin(k * phase) / (k * k)
            sign = -sign
            k += 2
        }
        return v * 0.8
    }

    /** A soft start over [ms] milliseconds (sample index [i]), along an S-curve. */
    private fun attack(i: Int, ms: Double): Double = smooth(i / (ms * SR / 1000))

    /** The same with the time in seconds. */
    private fun attack(t: Double, seconds: Double): Double = smooth(t / seconds)

    /** 1 until sample [hold], then a smooth fall to 0 over [ms] milliseconds. */
    private fun release(i: Int, hold: Double, ms: Double): Double =
        if (i < hold) 1.0 else 1 - smooth((i - hold) / (ms * SR / 1000))

    /** An S-curve from 0 to 1: no corner at either end, so nothing clicks. */
    private fun smooth(x: Double): Double = 0.5 - 0.5 * cos(PI * x.coerceIn(0.0, 1.0))

    private fun ms(ms: Double): Int = (ms * SR / 1000).toInt()

    private fun ms(ms: Int): Int = ms * SAMPLE_RATE / 1000

    // -----------------------------------------------------------------------------------------------------
    // Effects
    // -----------------------------------------------------------------------------------------------------

    /** A feedback echo: repeats after [delay] samples, each [feedback] as loud as the one before. */
    private fun echo(x: DoubleArray, delay: Int, feedback: Double, wet: Double): DoubleArray {
        val line = DoubleArray(x.size)
        for (i in delay until x.size) {
            // Each repeat a little darker, like tape.
            val back = line[i - delay]
            line[i] = x[i - delay] + feedback * (0.7 * back + 0.3 * (if (i - delay > 0) line[i - delay - 1] else 0.0))
        }
        return DoubleArray(x.size) { x[it] + wet * line[it] }
    }

    /**
     * A small Schroeder reverb: four damped comb filters side by side, then two all-pass filters, after a short
     * pre-delay. [room] sets how long it rings.
     */
    private fun reverb(x: DoubleArray, room: Double, wet: Double): DoubleArray {
        val pre = ms(14.0)
        val feedback = 0.7 + 0.27 * room
        val damping = 0.3
        val out = DoubleArray(x.size)
        for (delay in intArrayOf(1116, 1188, 1277, 1356)) {
            val buf = DoubleArray(delay)
            var pos = 0
            var store = 0.0
            for (i in x.indices) {
                val input = if (i >= pre) x[i - pre] else 0.0
                val y = buf[pos]
                store = y * (1 - damping) + store * damping
                buf[pos] = input + store * feedback
                pos = (pos + 1) % delay
                out[i] += y * 0.25
            }
        }
        for (delay in intArrayOf(556, 441)) {
            val buf = DoubleArray(delay)
            var pos = 0
            for (i in out.indices) {
                val b = buf[pos]
                val y = -out[i] + b
                buf[pos] = out[i] + b * 0.5
                pos = (pos + 1) % delay
                out[i] = y
            }
        }
        return DoubleArray(x.size) { x[it] + wet * out[it] }
    }

    /** Removes any offset from zero, so the speaker does not get pushed out. */
    private fun dcBlock(x: DoubleArray) {
        var prevIn = 0.0
        var prevOut = 0.0
        for (i in x.indices) {
            val y = x[i] - prevIn + 0.995 * prevOut
            prevIn = x[i]
            prevOut = y
            x[i] = y
        }
    }

    /** Fewer bits and a lower sample rate, for the console sound. */
    private fun crush(x: DoubleArray, bits: Int, hold: Int) {
        val levels = (1 shl (bits - 1)).toDouble()
        var held = 0.0
        for (i in x.indices) {
            if (i % hold == 0) held = (x[i] * levels).roundToInt() / levels
            x[i] = held
        }
    }

    /** Passes quiet samples unchanged and bends everything above the knee softly under 1. */
    private fun limit(v: Double): Double {
        val a = abs(v)
        if (a <= KNEE) return v
        return kotlin.math.sign(v) * (KNEE + (1 - KNEE) * tanh((a - KNEE) / (1 - KNEE)))
    }

    private fun normalize(x: DoubleArray) {
        val peak = x.maxOf { abs(it) }.takeIf { it > 0 } ?: return
        for (i in x.indices) x[i] /= peak
    }

    private const val END_FADE_MS = 140.0

    /** How fast the PC speaker flips between the two tones of its trill. */
    private const val PC_TRILL_MS = 28.0

    /** Below this the PC's tiny speaker gives hardly anything. */
    private const val PC_SPEAKER_LOW_HZ = 500.0
    private const val MAX_MS = 1_150

    /** The styles with a scene of several layers need room to ring out. */
    private const val LAYERED_MAX_MS = 1_500
    private const val LOUDNESS = 0.75
    private const val TARGET_RMS = 0.26
    private const val KNEE = 0.7

    /** Partials stay below this, so nothing folds back as a harsh alias. */
    private const val NYQUIST_SAFE = 16_000.0

    private const val E4 = 329.63
    private const val G4 = 392.0
    private const val C5 = 523.25
    private const val E5 = 659.25
    private const val F5 = 698.46
    private const val G5 = 783.99
    private const val A5 = 880.0
    private const val B5 = 987.77
    private const val C6 = 1046.5
    private const val D6 = 1174.66
    private const val E6 = 1318.51
    private const val G6 = 1567.98
}
