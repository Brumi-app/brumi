package app.brumi.core.model

/**
 * The instrument a theme's warning sounds are played on. Every warning keeps its own short motif (cameras
 * rise, danger falls, jams are low and soft), so it is recognised in every theme; the style only gives it the
 * theme's colour: chiptune for the game themes, glass baubles and sleigh bells at Christmas, a haunted house
 * at Halloween. Behaviour (when a sound plays) never depends on it.
 */
enum class SoundStyle(val key: String, val label: String) {
    STUDIO("studio", "Elektrische piano"),
    DIGITAL("digital", "Strak digitaal"),
    CHIPTUNE("chiptune", "8-bit spelcomputer"),
    ARCADE("arcade", "Arcadekast"),
    ORNAMENT("ornament", "Kerstballen en arrenbellen"),
    WINTER("winter", "IJs en sneeuw"),
    THEREMIN("theremin", "Spookhuis"),
    STEAM("steam", "Koper en stoom"),
    WHISTLE("whistle", "Stoomfluit"),
    SYNTHWAVE("synthwave", "Synthwave"),
    FIREWORK("firework", "Vuurwerk"),
    MARIMBA("marimba", "Houten marimba"),
    MUSICBOX("musicbox", "Speeldoos"),
    STEELPAN("steelpan", "Steeldrum"),
    FLUTE("flute", "Fluit en vogels"),
    VIBES("vibes", "Jazzvibrafoon"),
    XYLOPHONE("xylophone", "Speelgoedxylofoon"),
    BUBBLE("bubble", "Bubbels"),
    HARP("harp", "Harp"),
    GUITAR("guitar", "Elektrische gitaar"),
    SCIFI("scifi", "Ruimtestation"),
    SHIPBELL("shipbell", "Scheepsbel"),
    PINBALL("pinball", "Flipperkast"),
    PC_SPEAKER("pcspeaker", "Pc-speaker"),
    ;

    companion object {
        fun fromKey(key: String): SoundStyle? = entries.firstOrNull { it.key == key }
    }
}
