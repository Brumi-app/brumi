package app.brumi.core.theme.slots

/**
 * Slot implementations that theme packages can refer to by name. A theme package says
 * `"slots": { "vehicle": "neon" }` and gets that style's vehicle. New code-based slot styles are
 * registered here; everything else about a theme stays data.
 */
object SlotLibrary {
    /** Per style: the slots it implements. */
    private val styles: Map<String, Map<String, (ThemeSlots) -> ThemeSlots>> =
        mapOf(
            "default" to ThemeSlots.NAMES.associateWith { _ -> { s: ThemeSlots -> s } },
            "night" to
                mapOf(
                    "instructionBanner" to { s -> s.copy(instructionBanner = StyledSlots.nightBanner) },
                    "hazardNotice" to { s -> s.copy(hazardNotice = StyledSlots.nightHazard) },
                    "tripPanel" to { s -> s.copy(tripPanel = StyledSlots.nightTrip) },
                    "mapControls" to { s -> s.copy(mapControls = StyledSlots.panelControls) },
                    "currentSpeed" to { s -> s.copy(currentSpeed = StyledSlots.inlineSpeed) },
                    "vehicle" to { s -> s.copy(vehicle = StyledSlots.filledVehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = StyledSlots.nightMarker) },
                ),
            "steampunk" to
                mapOf(
                    "instructionBanner" to { s -> s.copy(instructionBanner = StyledSlots.steamBanner) },
                    "hazardNotice" to { s -> s.copy(hazardNotice = StyledSlots.tagHazard) },
                    "tripPanel" to { s -> s.copy(tripPanel = StyledSlots.buttonsTrip) },
                    "mapControls" to { s -> s.copy(mapControls = StyledSlots.panelControls) },
                    "currentSpeed" to { s -> s.copy(currentSpeed = StyledSlots.gaugeSpeed) },
                    "vehicle" to { s -> s.copy(vehicle = StyledSlots.medallionVehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = StyledSlots.brassMarker) },
                ),
            "neon" to
                mapOf(
                    "instructionBanner" to { s -> s.copy(instructionBanner = StyledSlots.neonBanner) },
                    "hazardNotice" to { s -> s.copy(hazardNotice = StyledSlots.tagHazard) },
                    "tripPanel" to { s -> s.copy(tripPanel = StyledSlots.buttonsTrip) },
                    "mapControls" to { s -> s.copy(mapControls = StyledSlots.panelControls) },
                    "vehicle" to { s -> s.copy(vehicle = StyledSlots.neonVehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = StyledSlots.neonMarker) },
                ),
            "rpg" to
                mapOf(
                    "navigationHud" to { s -> s.copy(navigationHud = RpgSlots.hud) },
                    "instructionBanner" to { s -> s.copy(instructionBanner = RpgSlots.banner) },
                    "currentSpeed" to { s -> s.copy(currentSpeed = StyledSlots.inlineSpeed) },
                    "vehicle" to { s -> s.copy(vehicle = RpgSlots.vehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = RpgSlots.marker) },
                ),
            "arcade" to
                mapOf(
                    "navigationHud" to { s -> s.copy(navigationHud = ArcadeSlots.hud) },
                    "vehicle" to { s -> s.copy(vehicle = ArcadeSlots.vehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = ArcadeSlots.marker) },
                ),
            "comic" to
                mapOf(
                    "instructionBanner" to { s -> s.copy(instructionBanner = ComicSlots.banner) },
                    "hazardNotice" to { s -> s.copy(hazardNotice = ComicSlots.hazard) },
                    "tripPanel" to { s -> s.copy(tripPanel = ComicSlots.trip) },
                    "vehicle" to { s -> s.copy(vehicle = ComicSlots.vehicle) },
                    "mapMarker" to { s -> s.copy(mapMarker = ComicSlots.marker) },
                ),
            "kerst" to
                mapOf(
                    "vehicle" to { s -> s.copy(vehicle = SeasonSlots.sleigh) },
                    "mapDecoration" to { s -> s.copy(mapDecoration = SeasonSlots.christmasDecor) },
                ),
            "winter" to mapOf("mapOverlay" to { s -> s.copy(mapOverlay = Snowfall.showers) }),
            "oudnieuw" to
                mapOf(
                    "vehicle" to { s -> s.copy(vehicle = SeasonSlots.rocket) },
                    "mapOverlay" to { s -> s.copy(mapOverlay = Fireworks.show) },
                ),
            "halloween" to
                mapOf(
                    "vehicle" to { s -> s.copy(vehicle = SeasonSlots.pumpkin) },
                    "mapDecoration" to { s -> s.copy(mapDecoration = SeasonSlots.halloweenDecor) },
                ),
            "bordspel" to mapOf("vehicle" to { s -> s.copy(vehicle = SeasonSlots.pawn) }),
            "bouwsteentjes" to mapOf("vehicle" to { s -> s.copy(vehicle = SeasonSlots.brick) }),
        )

    /** Style names, for documentation and tests. */
    val styleNames: Set<String> get() = styles.keys

    /** Returns the default slots with the given overrides (slot name to style name) applied. */
    fun build(overrides: Map<String, String>): ThemeSlots =
        overrides.entries.fold(ThemeSlots()) { slots, (slot, style) ->
            require(slot in ThemeSlots.NAMES) { "Unknown slot '$slot'. Known: ${ThemeSlots.NAMES}" }
            val impls =
                styles[style] ?: throw IllegalArgumentException("Unknown slot style '$style'. Known: ${styles.keys}")
            val apply =
                impls[slot] ?: throw IllegalArgumentException("Style '$style' has no implementation for slot '$slot'")
            apply(slots)
        }
}
