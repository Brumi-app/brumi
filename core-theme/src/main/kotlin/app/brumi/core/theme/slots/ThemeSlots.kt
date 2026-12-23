package app.brumi.core.theme.slots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.brumi.core.model.EtaInfo
import app.brumi.core.model.Hazard
import app.brumi.core.model.Instruction
import app.brumi.core.model.Lane
import app.brumi.core.model.MapPlace
import app.brumi.core.model.MatrixBoardInfo
import app.brumi.core.model.PinKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.RerouteOffer
import app.brumi.core.model.SectionCheck
import app.brumi.core.model.SoundMode
import app.brumi.core.model.SpeedInfo
import app.brumi.core.model.ToastMessage

/** A replaceable drawing function for one component. Screens call slots; themes may replace them. */
typealias Slot<P> = @Composable (params: P, modifier: Modifier) -> Unit

data class InstructionParams(
    val instruction: Instruction,
    val onClick: (() -> Unit)? = null,
    /**
     * Where there is room (landscape, Android Auto): the action after it as a clear second step with its own
     * arrow and distance, instead of a small line.
     */
    val prominentThen: Boolean = false,
    /** False where there is no room for what comes after it (no next step, no "Richting …" line). */
    val showNext: Boolean = true,
)

/** The instruction folded small next to the speed while no action is needed soon; a tap unfolds it. */
data class CompactInstructionParams(val instruction: Instruction, val onExpand: () -> Unit)

/** Warning about something ahead, shown under the instruction ("Flitser over 400 m"). */
data class HazardNoticeParams(val hazard: Hazard, val speed: SpeedInfo)

/** The bar while driving through an average speed check. */
data class SectionCheckParams(val check: SectionCheck)

/**
 * Trip summary: remaining time, distance, arrival and the stop action.
 * [docked] means: attached to the bottom edge of the screen (portrait). Otherwise it sits inside a side card.
 */
data class TripPanelParams(
    val eta: EtaInfo,
    val progress: Float,
    val docked: Boolean,
    val onStop: () -> Unit,
    val onReport: () -> Unit,
    val onMenu: () -> Unit,
    val onEta: (() -> Unit)? = null,
)

/** The buttons on the map: report, sound, re-centre, menu. A theme may draw none and use [TripPanelParams]. */
data class MapControlsParams(
    val sound: SoundMode,
    val onReport: () -> Unit,
    val onToggleSound: () -> Unit,
    val onLocate: () -> Unit,
    val onMenu: () -> Unit,
    /** Add a stop on the way; null hides the button. */
    val onAddStop: (() -> Unit)? = null,
    /** Near the destination: parking or chargers around it; null hides the button. */
    val onFindParking: (() -> Unit)? = null,
    val onFindCharging: (() -> Unit)? = null,
    /** Just tapped: the new sound mode, shown briefly as a label beside the sound button. */
    val soundHint: String? = null,
)

data class SpeedSignParams(val limitKmh: Int, val size: Dp = 58.dp)

data class CurrentSpeedParams(val speed: SpeedInfo)

data class LaneGuidanceParams(val lanes: List<Lane>)

data class MatrixBoardParams(val board: MatrixBoardInfo)

data class RerouteAdviceParams(val offer: RerouteOffer, val onAccept: () -> Unit, val onDismiss: () -> Unit)

data class ToastParams(
    val message: ToastMessage,
    val onUndo: (() -> Unit)? = null,
    val onSecondary: (() -> Unit)? = null,
)

enum class ButtonEmphasis { Primary, Secondary, Danger }

/**
 * A button. With [label] null it is a square icon button (map buttons on the right).
 * [iconKey] refers to the theme's icon set; [iconTint] overrides the default ink.
 */
data class ActionButtonParams(
    val label: String?,
    val iconKey: String?,
    val onClick: () -> Unit,
    val emphasis: ButtonEmphasis = ButtonEmphasis.Secondary,
    val contentDescription: String? = label,
    val selected: Boolean = false,
    val iconTint: Color? = null,
    /** Larger, chip-shaped button for the main action of a panel (Stop). */
    val prominent: Boolean = false,
    /** A tile with the icon above the label, for a grid of choices (vehicle type, plug). */
    val stacked: Boolean = false,
)

data class ReportTileParams(val type: ReportType, val onClick: () -> Unit)

/** The own vehicle on the map. [bearing] in degrees, 0 is north/up. */
data class VehicleParams(val bearing: Float = 0f, val size: Dp = 52.dp)

/**
 * One ornament the theme scatters over the map (a Christmas tree, a pumpkin). [index] is stable per place, so
 * the theme can alternate its ornaments; the map decides where they stand.
 */
data class MapDecorationParams(val index: Int, val size: Dp = 34.dp)

/** Drawn over the whole map. Not [animated] where nothing may move: in the car and in previews. */
data class MapOverlayParams(val animated: Boolean)

/**
 * A charging location or fuel station on the map: a small marker with the kind's icon, and when [expanded]
 * (zoomed in far) the operator or brand and the [app.brumi.core.model.MapPlace.summary] beside it.
 */
data class MapPlaceParams(
    val place: MapPlace,
    val expanded: Boolean = false,
    /** In between: a charger shows its free points ("3/8") beside the marker. */
    val count: Boolean = false,
)

/** A hazard drawn on the road on the map. */
data class MapMarkerParams(val hazard: Hazard)

/** Which side of the road a [MapCalloutParams] callout stands. */
enum class CalloutSide { LEFT, RIGHT }

/**
 * A warning beside the road on the map, as in the designs: a card with an icon (and a label) next to the road,
 * a short line, and a dot on the exact place. Either a report or incident ([hazard]) or a new speed limit
 * ([limitKmh], a sign without a label). The dot is [CALLOUT_DOT] wide at the outer edge on the road's side
 * (left edge for [CalloutSide.RIGHT]) and vertically centred: the map puts its centre on the place.
 */
data class MapCalloutParams(
    val hazard: Hazard? = null,
    val limitKmh: Int? = null,
    val side: CalloutSide = CalloutSide.RIGHT,
)

/** A pin on the map for the trip's start, a stop ([number] in driving order) or destination; its tip is the place. */
data class MapPinParams(val kind: PinKind, val name: String, val number: Int? = null)

/** Width and height of the dot that ends a map callout on the road. */
val CALLOUT_DOT: Dp = 14.dp

/** The label above the nearest hazard on the map; its bottom edge is the point on the road. */
data class ReportTooltipParams(val hazard: Hazard)

/** Callbacks of the navigation screen. The screen decides what they do; the HUD only places the controls. */
data class NavigationHudActions(
    val onReport: () -> Unit = {},
    val onToggleSound: () -> Unit = {},
    val onLocate: () -> Unit = {},
    val onMenu: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onEta: () -> Unit = {},
    val onAddStop: (() -> Unit)? = null,
    /** Near the destination: parking or chargers around it; null hides the button. */
    val onFindParking: (() -> Unit)? = null,
    val onFindCharging: (() -> Unit)? = null,
    /** Fold or unfold the instruction (see [NavigationHudParams.instructionCollapsed]). */
    val onToggleInstruction: () -> Unit = {},
    val onAcceptReroute: () -> Unit = {},
    val onDismissReroute: () -> Unit = {},
    val onUndoToast: () -> Unit = {},
    val onToastSecondary: () -> Unit = {},
)

/**
 * Everything on top of the map while navigating. The screen fills in what is visible (a null or empty value
 * means: not shown); the HUD slot only arranges and draws it.
 */
data class NavigationHudParams(
    val instruction: Instruction,
    val hazard: Hazard?,
    val speed: SpeedInfo,
    val eta: EtaInfo,
    val progress: Float,
    val lanes: List<Lane>,
    val matrixBoard: MatrixBoardInfo?,
    val reroute: RerouteOffer?,
    val toast: ToastMessage?,
    val sound: SoundMode,
    val landscape: Boolean,
    val actions: NavigationHudActions,
    /** Extra content for debug builds (demo step control), placed under the instruction. */
    val debugContent: (@Composable () -> Unit)? = null,
    val sectionCheck: SectionCheck? = null,
    /** No action needed soon: the screen decided the instruction may be shown small. */
    val instructionCollapsed: Boolean = false,
    /** See [MapControlsParams.soundHint]. */
    val soundHint: String? = null,
    /** The road you are on, for the bottom of the screen ("N371 · Hoogeveenseweg"). */
    val currentRoad: String? = null,
)

/** The name and number of the road you are on, at the bottom of the screen. */
data class RoadNameParams(val road: String)

/** All replaceable components, each with a default implementation. */
@Immutable
data class ThemeSlots(
    val navigationHud: Slot<NavigationHudParams> = DefaultSlots.navigationHud,
    val instructionBanner: Slot<InstructionParams> = DefaultSlots.instructionBanner,
    val hazardNotice: Slot<HazardNoticeParams> = DefaultSlots.hazardNotice,
    val tripPanel: Slot<TripPanelParams> = DefaultSlots.tripPanel,
    val mapControls: Slot<MapControlsParams> = DefaultSlots.mapControls,
    val speedSign: Slot<SpeedSignParams> = DefaultSlots.speedSign,
    val currentSpeed: Slot<CurrentSpeedParams> = DefaultSlots.currentSpeed,
    val laneGuidance: Slot<LaneGuidanceParams> = DefaultSlots.laneGuidance,
    val matrixBoard: Slot<MatrixBoardParams> = DefaultSlots.matrixBoard,
    val sectionCheck: Slot<SectionCheckParams> = DefaultSlots.sectionCheck,
    val rerouteAdvice: Slot<RerouteAdviceParams> = DefaultSlots.rerouteAdvice,
    val toast: Slot<ToastParams> = DefaultSlots.toast,
    val actionButton: Slot<ActionButtonParams> = DefaultSlots.actionButton,
    val reportTile: Slot<ReportTileParams> = DefaultSlots.reportTile,
    val vehicle: Slot<VehicleParams> = DefaultSlots.vehicle,
    val mapMarker: Slot<MapMarkerParams> = DefaultSlots.mapMarker,
    val reportTooltip: Slot<ReportTooltipParams> = DefaultSlots.reportTooltip,
    val mapCallout: Slot<MapCalloutParams> = DefaultSlots.mapCallout,
    val mapPlace: Slot<MapPlaceParams> = DefaultSlots.mapPlace,
    val mapPin: Slot<MapPinParams> = DefaultSlots.mapPin,
    val roadName: Slot<RoadNameParams> = DefaultSlots.roadName,
    val compactInstruction: Slot<CompactInstructionParams> = DefaultSlots.compactInstruction,
    /** Map ornaments; null for themes without them. */
    val mapDecoration: Slot<MapDecorationParams>? = null,
    /** Something that happens over the whole map, under the markers and the vehicle; null for most themes. */
    val mapOverlay: Slot<MapOverlayParams>? = null,
) {
    companion object {
        /** Slot names as used in theme packages (`"slots": { "vehicle": "pixel" }`). */
        val NAMES =
            listOf(
                "navigationHud",
                "instructionBanner",
                "hazardNotice",
                "tripPanel",
                "mapControls",
                "speedSign",
                "currentSpeed",
                "laneGuidance",
                "matrixBoard",
                "sectionCheck",
                "rerouteAdvice",
                "toast",
                "actionButton",
                "reportTile",
                "vehicle",
                "mapMarker",
                "reportTooltip",
                "mapCallout",
                "mapPlace",
                "mapPin",
                "roadName",
                "compactInstruction",
                "mapDecoration",
                "mapOverlay",
            )
    }
}
