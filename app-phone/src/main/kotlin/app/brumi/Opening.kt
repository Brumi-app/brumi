package app.brumi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.model.SoundMode
import app.brumi.core.theme.ThemeRegistry
import app.brumi.core.theme.ThemeSpec
import app.brumi.trip.IncomingLinks
import app.brumi.trip.NavigationSession
import app.brumi.trip.keepGoing
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The start screen and its jingle. Lives outside the activity, so turning the phone does not cut the jingle off.
 * Main thread only.
 */
@Singleton
class Opening
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val session: NavigationSession,
        private val links: IncomingLinks,
        private val themes: ThemeRegistry,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + keepGoing("het opstartscherm"))
        private val audio = context.getSystemService(AudioManager::class.java)
        private val attributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        private val focus =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .build()
        private var player: MediaPlayer? = null
        private var running: Job? = null

        private val shown = MutableStateFlow(false)
        val visible: StateFlow<Boolean> = shown

        private val chosen = MutableStateFlow<ThemeSpec?>(null)

        /** The theme to draw the start screen in; null for the moment it takes to read the settings. */
        val theme: StateFlow<ThemeSpec?> = chosen

        /** The chosen theme's id, now and after every change. */
        val themeIds: Flow<String> = settings.settings.map { themes[it.themeId].id }.distinctUntilChanged()

        /** Whether to leave Android's own start window up a little longer, because ours has no theme yet. */
        val waiting: Boolean get() = shown.value && chosen.value == null

        /** The app is opened afresh. Someone on the way, or with an address from another app, goes straight on. */
        fun begin() {
            if (session.run.value != null || links.link.value != null) return
            finish()
            shown.value = true
            running =
                scope.launch {
                    // The screen goes away whatever happens to the sound: without one, or when its end is never reported.
                    val sounds =
                        try {
                            val now = settings.settings.first()
                            chosen.value = themes[now.themeId]
                            audible(now.soundMode, audio.ringerMode, audio.mode) && play()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("Brumi", "Geen jingle", e)
                            if (chosen.value == null) chosen.value = themes.default
                            false
                        }
                    delay(if (sounds) LONGEST_MS else SILENT_MS)
                    finish()
                }
        }

        /** Ends the start screen and the jingle, also halfway. */
        fun finish() {
            shown.value = false
            player?.let {
                it.release()
                audio.abandonAudioFocusRequest(focus)
            }
            player = null
            running?.cancel()
            running = null
        }

        private fun play(): Boolean {
            val jingle =
                MediaPlayer.create(context, R.raw.brumi_jingle, attributes, audio.generateAudioSessionId())
                    ?: return false
            player = jingle
            jingle.setOnCompletionListener { finish() }
            audio.requestAudioFocus(focus)
            jingle.start()
            return true
        }

        internal companion object {
            /** The jingle takes 2.45 s. */
            const val LONGEST_MS = 3_000L
            const val SILENT_MS = 1_200L

            /** No jingle with the sound off in Brumi, with the phone on silent or vibrate, or during a call. */
            fun audible(sound: SoundMode, ringer: Int, mode: Int): Boolean =
                sound != SoundMode.OFF && ringer == AudioManager.RINGER_MODE_NORMAL && mode == AudioManager.MODE_NORMAL
        }
    }
