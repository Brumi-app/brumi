package app.brumi

import android.media.AudioManager
import app.brumi.core.model.SoundMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningTest {
    private fun audible(
        sound: SoundMode = SoundMode.NORMAL,
        ringer: Int = AudioManager.RINGER_MODE_NORMAL,
        mode: Int = AudioManager.MODE_NORMAL,
    ) = Opening.audible(sound, ringer, mode)

    @Test
    fun `the jingle plays unless the sound is off, the phone is silent or there is a call`() {
        assertTrue(audible())
        assertTrue(audible(sound = SoundMode.ALERTS))
        assertFalse(audible(sound = SoundMode.OFF))
        assertFalse(audible(ringer = AudioManager.RINGER_MODE_SILENT))
        assertFalse(audible(ringer = AudioManager.RINGER_MODE_VIBRATE))
        assertFalse(audible(mode = AudioManager.MODE_IN_CALL))
        assertFalse(audible(mode = AudioManager.MODE_IN_COMMUNICATION))
    }
}
