package app.brumi.core.model

/**
 * What the sound button on the map steps through: off (no sound at all, also no warnings), then each [VoiceDetail] from little to much. One tap
 * moves to the next and after the most detailed it starts again at off.
 */
enum class SoundMode(val label: String, val iconKey: String, val detail: VoiceDetail?) {
    OFF("Geluid uit", "volume_off", null),
    ALERTS("Alleen meldingen", "volume_alert", VoiceDetail.ALERTS),
    SHORT("Instructies kort", "volume", VoiceDetail.SHORT),
    NORMAL("Instructies normaal", "volume", VoiceDetail.NORMAL),
    FULL("Instructies uitgebreid", "volume", VoiceDetail.FULL),
    ;

    fun next(): SoundMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(spoken: Boolean, detail: VoiceDetail): SoundMode =
            if (spoken) entries.first { it.detail == detail } else OFF
    }
}
