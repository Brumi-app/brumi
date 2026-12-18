package app.brumi.core.theme.slots

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/** Standard implementations of every slot, following the classic designs (ontwerpen/Main, KlassiekDonker). */
object DefaultSlots {
    val navigationHud: Slot<NavigationHudParams> = { p, m -> DefaultNavigationHud(p, m) }
    val instructionBanner: Slot<InstructionParams> = { p, m -> DefaultInstructionBanner(p, m) }
    val hazardNotice: Slot<HazardNoticeParams> = { p, m -> DefaultHazardNotice(p, m) }
    val sectionCheck: Slot<SectionCheckParams> = { p, m -> DefaultSectionCheck(p, m) }
    val tripPanel: Slot<TripPanelParams> = { p, m -> DefaultTripPanel(p, m) }
    val mapControls: Slot<MapControlsParams> = { p, m -> DefaultMapControls(p, m) }
    val speedSign: Slot<SpeedSignParams> = { p, m -> DefaultSpeedSign(p, m) }
    val currentSpeed: Slot<CurrentSpeedParams> = { p, m -> DefaultCurrentSpeed(p, m) }
    val laneGuidance: Slot<LaneGuidanceParams> = { p, m -> DefaultLaneGuidance(p, m) }
    val matrixBoard: Slot<MatrixBoardParams> = { p, m -> DefaultMatrixBoard(p, m) }
    val rerouteAdvice: Slot<RerouteAdviceParams> = { p, m -> DefaultRerouteAdvice(p, m) }
    val toast: Slot<ToastParams> = { p, m -> DefaultToast(p, m) }
    val actionButton: Slot<ActionButtonParams> = { p, m -> DefaultActionButton(p, m) }
    val reportTile: Slot<ReportTileParams> = { p, m -> DefaultReportTile(p, m) }
    val vehicle: Slot<VehicleParams> = { p, m -> DefaultVehicle(p, m) }
    val mapMarker: Slot<MapMarkerParams> = { p, m -> DefaultMapMarker(p, m) }
    val reportTooltip: Slot<ReportTooltipParams> = { p, m -> DefaultReportTooltip(p, m) }
    val compactInstruction: Slot<CompactInstructionParams> = { p, m -> DefaultCompactInstruction(p, m) }
    val mapCallout: Slot<MapCalloutParams> = { p, m -> DefaultMapCallout(p, m) }
    val mapPlace: Slot<MapPlaceParams> = { p, m -> DefaultMapPlace(p, m) }
    val mapPin: Slot<MapPinParams> = { p, m -> DefaultMapPin(p, m) }
    val roadName: Slot<RoadNameParams> = { p, m -> DefaultRoadName(p, m) }
}

/** Makes a component clickable only when an action is given. */
fun Modifier.clickableIf(onClick: (() -> Unit)?): Modifier =
    if (onClick != null) clickable(role = Role.Button, onClick = onClick) else this

// ---------------------------------------------------------------------------------------------------------
// Navigation HUD
// ---------------------------------------------------------------------------------------------------------
