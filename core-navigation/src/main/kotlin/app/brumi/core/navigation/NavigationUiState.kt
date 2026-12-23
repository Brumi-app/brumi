package app.brumi.core.navigation

import app.brumi.core.model.EtaInfo
import app.brumi.core.model.Hazard
import app.brumi.core.model.Instruction
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixBoardInfo
import app.brumi.core.model.ReportType
import app.brumi.core.model.RerouteOffer
import app.brumi.core.model.SectionCheck
import app.brumi.core.model.SpeedInfo

/**
 * Everything the navigation screen shows. The navigation layer decides what is visible
 * (for example [lanes] or [hazardAhead]); themes only decide how it looks.
 * Shared by the phone and Android Auto.
 */
data class NavigationUiState(
    val destinationName: String,
    val instruction: Instruction,
    /** Lanes to show, only when an action is needed. Empty means: no lane guidance. */
    val lanes: List<Lane>,
    val speed: SpeedInfo,
    val eta: EtaInfo,
    /** Share of the trip already driven, 0 to 1. */
    val progress: Float = 0f,
    val matrixBoard: MatrixBoardInfo? = null,
    val sectionCheck: SectionCheck? = null,
    val hazardAhead: Hazard? = null,
    val reroute: RerouteOffer? = null,
    /** True on motorways; the placeholder map uses it to pick its scene. */
    val onMotorway: Boolean = false,
    /** Short description of the demo step, shown only in debug builds. */
    val demoLabel: String? = null,
    /** The road you are on ("N371 · Hoogeveenseweg"), or null when unknown. */
    val currentRoad: String? = null,
)

/**
 * Fixed sample states that walk through the situations from the prototype and the designs.
 * Used to build and test the screens before the navigation engine exists (phase 5).
 */
object DemoNavigation {
    private val eta = EtaInfo(remainingMinutes = 18, remainingMeters = 21_400, arrivalTime = "08:42")

    val steps: List<NavigationUiState> =
        listOf(
            NavigationUiState(
                destinationName = "Werk",
                instruction =
                    Instruction(
                        Maneuver.STRAIGHT,
                        4_800,
                        "A12",
                        towards = "Utrecht",
                        thenManeuver = Maneuver.EXIT_RIGHT,
                        thenRoad = "Afrit 16 · Houten",
                        thenDistanceMeters = 1_200,
                    ),
                lanes = emptyList(),
                speed = SpeedInfo(limitKmh = 100, currentKmh = 98),
                eta = eta,
                progress = 0.1f,
                onMotorway = true,
                demoLabel = "Snelweg, vrij rijden",
                currentRoad = "A12 · Rijksweg",
            ),
            NavigationUiState(
                destinationName = "Werk",
                instruction = Instruction(Maneuver.STRAIGHT, 3_100, "A12", towards = "Utrecht"),
                lanes = emptyList(),
                speed = SpeedInfo(limitKmh = 70, currentKmh = 74),
                eta = eta.copy(remainingMinutes = 17, remainingMeters = 20_600),
                progress = 0.2f,
                matrixBoard =
                    MatrixBoardInfo(
                        aspects =
                            listOf(
                                MatrixAspect.SpeedLimit(70),
                                MatrixAspect.SpeedLimit(70),
                                MatrixAspect.MoveLeft,
                                MatrixAspect.LaneClosed,
                            ),
                        advice = "Rechterrijstrook gesloten",
                    ),
                onMotorway = true,
                demoLabel = "Matrixborden",
                currentRoad = "A12 · Rijksweg",
            ),
            NavigationUiState(
                destinationName = "Werk",
                instruction =
                    Instruction(
                        Maneuver.STRAIGHT,
                        1_900,
                        "A12",
                        towards = "Utrecht",
                        thenManeuver = Maneuver.EXIT_RIGHT,
                        thenRoad = "Afrit 16 · Houten",
                        thenDistanceMeters = 1_200,
                    ),
                lanes = emptyList(),
                speed = SpeedInfo(limitKmh = 100, currentKmh = 96),
                eta = eta.copy(remainingMinutes = 16, remainingMeters = 19_100, delayMinutes = 6),
                progress = 0.3f,
                hazardAhead = Hazard(ReportType.SPEED_CAMERA, "Flitser", 1_100),
                reroute =
                    RerouteOffer(
                        savedMinutes = 4,
                        reason = "File op de A12 na afrit 16 (+6 min)",
                        viaRoad = "N228",
                    ),
                onMotorway = true,
                demoLabel = "Flitser en omleidingsadvies",
                currentRoad = "A12 · Rijksweg",
            ),
            NavigationUiState(
                destinationName = "Werk",
                instruction =
                    Instruction(
                        Maneuver.EXIT_RIGHT,
                        600,
                        "Houten",
                        exitNumber = "16",
                        thenManeuver = Maneuver.LEFT,
                        thenRoad = "N410",
                        thenDistanceMeters = 300,
                    ),
                lanes =
                    listOf(
                        Lane(listOf(LaneDirection.THROUGH), recommended = false),
                        Lane(listOf(LaneDirection.THROUGH), recommended = false),
                        Lane(listOf(LaneDirection.THROUGH, LaneDirection.SLIGHT_RIGHT), recommended = true),
                        Lane(listOf(LaneDirection.SLIGHT_RIGHT), recommended = true),
                    ),
                speed = SpeedInfo(limitKmh = 100, currentKmh = 92),
                eta = eta.copy(remainingMinutes = 14, remainingMeters = 11_800, delayMinutes = 2),
                progress = 0.45f,
                onMotorway = true,
                demoLabel = "Afrit met rijstroken",
                currentRoad = "A12 · Rijksweg",
            ),
            NavigationUiState(
                destinationName = "Werk",
                instruction =
                    Instruction(
                        Maneuver.LEFT,
                        300,
                        "Stationsweg",
                        thenManeuver = Maneuver.RIGHT,
                        thenRoad = "N201",
                        thenDistanceMeters = 150,
                    ),
                lanes = emptyList(),
                speed = SpeedInfo(limitKmh = 50, currentKmh = 48),
                eta = eta.copy(remainingMinutes = 12, remainingMeters = 8_400),
                progress = 0.62f,
                hazardAhead = Hazard(ReportType.SPEED_CAMERA, "Flitser", 400),
                demoLabel = "Afslaan in de stad (ontwerp)",
                currentRoad = "Biltstraat",
            ),
            NavigationUiState(
                destinationName = "Werk",
                instruction =
                    Instruction(
                        Maneuver.STRAIGHT,
                        2_600,
                        "A12",
                        towards = "Utrecht",
                        thenManeuver = Maneuver.EXIT_RIGHT,
                        thenRoad = "Afrit 16 · Houten",
                        thenDistanceMeters = 1_200,
                    ),
                lanes = emptyList(),
                speed = SpeedInfo(limitKmh = 70, currentKmh = 69),
                eta = eta.copy(remainingMinutes = 12, remainingMeters = 12_000),
                progress = 0.5f,
                sectionCheck =
                    SectionCheck(
                        lengthMeters = 4_200,
                        limitKmh = 70,
                        averageKmh = 68,
                        remainingMeters = 2_500,
                    ),
                onMotorway = true,
                demoLabel = "Trajectcontrole",
                currentRoad = "A2 · Rijksweg",
            ),
        )
}
