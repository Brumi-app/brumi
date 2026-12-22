package app.brumi.core.model

/**
 * What the driver can take off the map. The route, the own vehicle and the start, stops and destination always
 * stay. Taking something off the map changes nothing about the warnings in view and what the driver hears.
 */
enum class MapItem(val key: String, val label: String) {
    ROAD_NUMBERS("wegnummers", "Wegnummers"),
    ROAD_NAMES("straatnamen", "Straatnamen"),
    PLACE_NAMES("plaatsnamen", "Plaatsnamen"),
    BUILDINGS("gebouwen", "Gebouwen"),
    ROAD_MARKINGS("wegmarkering", "Strepen op de weg"),
    DECORATION("versiering", "Versieringen van het thema"),
    REPORTS("meldingen", "Meldingen op je route"),
    CLOSURES("afsluitingen", "Wegwerk en afsluitingen naast je route"),
    MATRIX_SIGNS("matrixborden", "Matrixborden"),
    SPEED_LIMITS("limieten", "Nieuwe snelheidslimieten"),
    LANES("rijstroken", "Rijstroken op de weg"),
    ;

    /** Whether this is what [mark] shows. */
    fun covers(mark: MapMark): Boolean =
        when (mark) {
            is MapMark.Report -> this == if (mark.ambient) CLOSURES else REPORTS
            is MapMark.Stretch -> this == REPORTS
            is MapMark.Gantry -> this == MATRIX_SIGNS
            is MapMark.LimitChange -> this == SPEED_LIMITS
            is MapMark.Place, is MapMark.Pin -> false
        }

    companion object {
        /** "wegnummers,gebouwen"; what this version does not know is skipped. */
        fun decode(text: String): Set<MapItem> =
            text.split(',').mapNotNullTo(mutableSetOf()) { key -> entries.firstOrNull { it.key == key } }

        fun encode(items: Set<MapItem>): String = items.joinToString(",") { it.key }
    }
}

/** These marks without what the driver took off the map. */
fun List<MapMark>.without(hidden: Set<MapItem>): List<MapMark> =
    if (hidden.isEmpty()) this else filter { mark -> hidden.none { it.covers(mark) } }
