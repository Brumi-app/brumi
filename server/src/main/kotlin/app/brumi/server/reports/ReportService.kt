package app.brumi.server.reports

import app.brumi.server.BBox
import app.brumi.server.Germany
import app.brumi.server.LatLon
import app.brumi.server.RouteLine
import app.brumi.server.headingDifference
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Why a request was refused; [status] is the HTTP status, [message] is shown to the driver. */
class ReportRefused(val status: Int, message: String) : Exception(message)

/**
 * The rules around reports: who may report how often, how long a report lives, how confirmations and
 * denials work, and that enforcement is never accepted or shown in Germany.
 */
class ReportService(
    private val store: ReportStore,
    deviceSecret: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mac =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(deviceSecret.toByteArray(), "HmacSHA256")) }

    /** The app's random install id is never stored, only a keyed hash of it. */
    fun deviceKey(deviceId: String?): String {
        val id = deviceId?.trim()?.takeIf { it.length in 8..100 } ?: throw ReportRefused(400, "Onbekend toestel")
        val digest = synchronized(mac) { mac.doFinal(id.toByteArray()) }
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    /** The key of a device that may vote on incidents; refused once its reports are no longer trusted. */
    fun voter(deviceId: String?): String =
        deviceKey(deviceId).also {
            if (store.trust(it) <= MIN_TRUST) throw ReportRefused(403, "Je meldingen worden tijdelijk niet geaccepteerd")
        }

    fun create(deviceId: String?, new: NewReport): ReportDto {
        val device = deviceKey(deviceId)
        val kind = ReportKind.fromKey(new.type) ?: throw ReportRefused(400, "Onbekend meldtype")
        val at = LatLon(new.lat, new.lon)
        if (new.lat !in -90.0..90.0 || new.lon !in -180.0..180.0) throw ReportRefused(400, "Ongeldige positie")
        if (at !in REGION) throw ReportRefused(422, "Melden kan alleen in Nederland, België, Luxemburg en Duitsland")
        if (kind.enforcement && Germany.enforcementRestricted(at)) {
            throw ReportRefused(422, "In Duitsland kunnen flitsers en politiecontroles niet gemeld worden")
        }
        if (store.trust(device) <= MIN_TRUST) throw ReportRefused(403, "Je meldingen worden tijdelijk niet geaccepteerd")
        val now = clock()
        if (store.countByDeviceSince(device, now - 1.hours.inWholeMilliseconds) >= MAX_PER_HOUR) {
            throw ReportRefused(429, "Even geduld: je hebt al veel gemeld")
        }
        // The same situation reported again close by counts as a confirmation instead of a second marker.
        val existing =
            store
                .active(BBox(at.lon, at.lat, at.lon, at.lat).grow(SAME_SITUATION_METERS), now)
                .filter { it.kind == kind && it.position.distanceTo(at) <= SAME_SITUATION_METERS }
                .filter { new.heading == null || it.heading == null || headingDifference(it.heading, new.heading) < 60 }
                .minByOrNull { it.position.distanceTo(at) }
        if (existing != null) {
            if (existing.deviceKey != device) return vote(existing, device, confirm = true)
            return existing.toDto()
        }
        val report =
            StoredReport(
                id = UUID.randomUUID().toString(),
                kind = kind,
                subtype = new.subtype?.take(40),
                position = at,
                heading = new.heading?.let { ((it % 360) + 360) % 360 },
                createdAt = now,
                expiresAt = now + kind.lifetime.inWholeMilliseconds,
                deviceKey = device,
            )
        store.insert(report)
        return report.toDto()
    }

    /** "Staat er nog" ([confirm]) or "niet meer gezien". */
    fun vote(id: String, deviceId: String?, confirm: Boolean): ReportDto {
        val device = deviceKey(deviceId)
        val report = store.get(id)?.takeIf { it.expiresAt > clock() } ?: throw ReportRefused(404, "Melding niet meer actief")
        return vote(report, device, confirm)
    }

    private fun vote(report: StoredReport, device: String, confirm: Boolean): ReportDto {
        if (report.deviceKey == device) throw ReportRefused(409, "Je eigen melding kun je niet bevestigen")
        if (!store.vote(report.id, device)) return report.toDto()
        val now = clock()
        val updated =
            if (confirm) {
                val extended = now + report.kind.lifetime.inWholeMilliseconds / 2
                report.copy(confirmations = report.confirmations + 1, expiresAt = maxOf(report.expiresAt, extended))
            } else {
                val denials = report.denials + 1
                // Two more "niet meer gezien" than confirmations: gone.
                report.copy(denials = denials, expiresAt = if (denials >= report.confirmations + 2) now else report.expiresAt)
            }
        store.update(updated)
        store.adjustTrust(report.deviceKey, if (confirm) 1 else -1)
        return updated.toDto()
    }

    /** The reporter can take a report back shortly after placing it ("ongedaan maken"). */
    fun withdraw(id: String, deviceId: String?) {
        val device = deviceKey(deviceId)
        val report = store.get(id) ?: throw ReportRefused(404, "Melding niet gevonden")
        if (report.deviceKey != device) throw ReportRefused(403, "Niet jouw melding")
        if (clock() - report.createdAt > WITHDRAW_WINDOW) throw ReportRefused(409, "Intrekken kan alleen kort na het melden")
        store.delete(id)
    }

    /** The reporter picks a subtype right after reporting ("Mobiel", "Stilstand"). */
    fun setSubtype(id: String, deviceId: String?, subtype: String?): ReportDto {
        val device = deviceKey(deviceId)
        val report = store.get(id) ?: throw ReportRefused(404, "Melding niet gevonden")
        if (report.deviceKey != device) throw ReportRefused(403, "Niet jouw melding")
        if (clock() - report.createdAt > WITHDRAW_WINDOW) throw ReportRefused(409, "Aanpassen kan alleen kort na het melden")
        val updated = report.copy(subtype = subtype?.trim()?.take(40)?.ifEmpty { null })
        store.update(updated)
        return updated.toDto()
    }

    /** Active reports and cameras in a box (for the map). Enforcement in Germany is never sent. */
    fun area(box: BBox): List<ReportDto> {
        val now = clock()
        return (store.active(box, now).map { it.toDto() } + store.cameras(box).map(::cameraDto)).filterNot(::restricted)
    }

    /**
     * Reports and cameras within [corridor] metres of the route, in driving direction, sorted by distance from
     * the start of the route.
     */
    fun along(route: RouteLine, corridor: Double = CORRIDOR_METERS): List<AlongItem> {
        val box = route.bbox.grow(corridor)
        return area(box)
            .mapNotNull { r ->
                val p = route.project(LatLon(r.lat, r.lon))
                val sameWay = r.heading == null || headingDifference(r.heading, p.bearing) < SAME_DIRECTION_DEGREES
                val reach = if (r.subtype in RED_LIGHT) minOf(corridor, RED_LIGHT_METERS) else corridor
                if (p.offset > reach || !sameWay) return@mapNotNull null
                if (r.endLat == null || r.endLon == null) return@mapNotNull AlongItem(r, p.along)
                // A section counts only when the route drives it from start to end.
                val end = route.project(LatLon(r.endLat, r.endLon))
                if (end.offset <= corridor && end.along > p.along) AlongItem(r, p.along, end.along) else null
            }.sortedBy { it.alongMeters }
    }

    /** Removes long-expired reports (and with them the device keys and votes). */
    fun purge(): Int = store.purge(clock(), PURGE_AFTER)

    fun all(limit: Int = 500) = store.all(limit)

    fun expireNow(id: String) {
        store.get(id)?.let { store.update(it.copy(expiresAt = clock())) }
    }

    fun delete(id: String) = store.delete(id)

    private fun restricted(r: ReportDto): Boolean =
        ReportKind.fromKey(r.type)?.enforcement == true && Germany.enforcementRestricted(LatLon(r.lat, r.lon))

    private fun cameraDto(c: SpeedCamera) =
        ReportDto(
            id = "cam-${c.id}",
            type = if (c.kind == "traject") ReportKind.AVERAGE_SPEED_CHECK.key else ReportKind.SPEED_CAMERA.key,
            subtype =
                when (c.kind) {
                    "traject" -> "Traject"
                    OsmCameras.KIND_RED_LIGHT -> RED_LIGHT_ONLY
                    OsmCameras.KIND_RED_LIGHT_AND_SPEED -> RED_LIGHT_AND_SPEED
                    else -> "Vast"
                },
            lat = c.position.lat,
            lon = c.position.lon,
            heading = c.heading,
            createdAt = 0,
            expiresAt = Long.MAX_VALUE,
            source = c.source,
            limitKmh = c.limitKmh,
            endLat = c.end?.lat,
            endLon = c.end?.lon,
        )

    companion object {
        val REGION = BBox(2.5, 49.4, 15.1, 55.1)
        const val MAX_PER_HOUR = 10
        const val MIN_TRUST = -5
        const val SAME_SITUATION_METERS = 150.0
        const val CORRIDOR_METERS = 40.0

        /**
         * A red light camera stands right at its own road (99 of 100 within 15 m); further away it belongs to a ramp or
         * road beside the route.
         */
        const val RED_LIGHT_METERS = 20.0
        private const val RED_LIGHT_ONLY = "Rood licht"
        private const val RED_LIGHT_AND_SPEED = "Rood licht en snelheid"
        private val RED_LIGHT = setOf(RED_LIGHT_ONLY, RED_LIGHT_AND_SPEED)
        const val SAME_DIRECTION_DEGREES = 60.0
        val WITHDRAW_WINDOW = 5.minutes.inWholeMilliseconds
        val PURGE_AFTER = 1.days.inWholeMilliseconds

        /** Stable id for a camera from its source and position. */
        fun cameraId(source: String, p: LatLon): String =
            MessageDigest
                .getInstance("SHA-1")
                .digest("$source:${"%.6f".format(java.util.Locale.ROOT, p.lat)}:${"%.6f".format(java.util.Locale.ROOT, p.lon)}".toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(16)
    }
}
