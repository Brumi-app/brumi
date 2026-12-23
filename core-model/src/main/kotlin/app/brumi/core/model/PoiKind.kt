package app.brumi.core.model

/**
 * Kinds of places the driver can put on the map, from the map data itself. Charging points and fuel stations are
 * not among them: those come from their own sources, with prices and free points (see [PlaceKind]).
 */
enum class PoiKind(val key: String, val label: String, val icon: String) {
    SIGHTS("bezienswaardigheden", "Bezienswaardigheden", "sights"),
    PARKING("parkeren", "Parkeerterreinen en garages", "parking"),
    FOOD("eten", "Eten en drinken", "food"),
    LODGING("overnachten", "Hotels en campings", "hotel"),
    SHOPS("winkels", "Winkels en supermarkten", "shop"),
    LEISURE("vrijetijd", "Sport en vrije tijd", "sport"),
    TRANSIT("ov", "Stations en haltes", "train"),
    HEALTH("zorg", "Ziekenhuizen, artsen en apotheken", "medical"),
    SERVICES("voorzieningen", "Bank, post, politie en gemeente", "services"),
    TOILETS("toiletten", "Toiletten", "toilet"),
    ;

    companion object {
        /** On the map until the driver chooses: a few kinds, so the map stays clear. */
        val DEFAULT = setOf(SIGHTS, PARKING)

        /** "parkeren,eten"; what this version does not know is skipped. */
        fun decode(text: String): Set<PoiKind> =
            text.split(',').mapNotNullTo(mutableSetOf()) { key -> entries.firstOrNull { it.key == key } }

        fun encode(kinds: Set<PoiKind>): String = kinds.joinToString(",") { it.key }
    }
}
