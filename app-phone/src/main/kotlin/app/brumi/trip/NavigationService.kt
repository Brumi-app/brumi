package app.brumi.trip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.IBinder
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.brumi.R
import app.brumi.core.theme.ThemeRegistry
import app.brumi.core.theme.components.drawGlyph
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** What the navigation notification shows. */
data class TripNotice(
    val title: String,
    val text: String,
    /** The theme icon of the next maneuver, shown large in the notification. */
    val iconKey: String? = null,
)

/**
 * Keeps navigation running while the app is in the background or the screen is off: a foreground service of
 * type location. Navigation itself stays in the view model; this only holds the process in the foreground and
 * shows the next instruction in the notification.
 */
@Singleton
class TripForeground
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val location: LocationSource,
    ) {
        private val _notice = MutableStateFlow<TripNotice?>(null)
        val notice: StateFlow<TripNotice?> = _notice
        private var running = false

        /** Set by the service once it is in the foreground. */
        @Volatile internal var serviceStarted = false

        /** Stopped before the service got going: it stops itself right after going to the foreground. */
        @Volatile internal var stopWhenStarted = false

        /** Shows [notice]; the first call starts the service. */
        fun show(notice: TripNotice) {
            _notice.value = notice
            stopWhenStarted = false
            // A location service may only start with location permission; a simulated trip without it stays in the app.
            if (running || !location.hasPermission()) return
            running = true
            ContextCompat.startForegroundService(context, Intent(context, NavigationService::class.java))
        }

        fun stop() {
            _notice.value = null
            if (!running) return
            running = false
            // A service asked to start must reach the foreground before it may go; stopping it earlier (a trip that
            // arrives at once, because the destination is right here) makes Android end the app.
            if (serviceStarted) {
                context.stopService(Intent(context, NavigationService::class.java))
            } else {
                stopWhenStarted = true
            }
        }
    }

@AndroidEntryPoint
class NavigationService : Service() {
    @Inject lateinit var trip: TripForeground

    @Inject lateinit var themes: ThemeRegistry

    /** Always Brumi's own colours, whatever theme the map uses, so the notification is recognisable at a glance. */
    private val brand get() = themes.default.variant(false).colors

    private val icons = mutableMapOf<String, Bitmap?>()

    private var updates: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + keepGoing("de melding"))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        createChannel()
        val first = trip.notice.value ?: TripNotice("Brumi", "Navigatie actief")
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(first),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: RuntimeException) {
            // Not allowed now (for example permission withdrawn): navigation then only runs while the app is open.
            stopSelf()
            return START_NOT_STICKY
        }
        trip.serviceStarted = true
        if (trip.stopWhenStarted) {
            trip.stopWhenStarted = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        // Android may deliver the start more than once: one collector is enough.
        updates?.cancel()
        updates =
            scope.launch {
                trip.notice.filterNotNull().collect { n ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(n))
                }
            }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        trip.serviceStarted = false
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val channel =
            NotificationChannel(CHANNEL, "Navigatie", NotificationManager.IMPORTANCE_LOW).apply {
                description = "De volgende instructie terwijl je navigeert"
                setShowBadge(false)
            }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun notification(n: TripNotice): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                packageManager.getLaunchIntentForPackage(packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return NotificationCompat
            .Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_navigation)
            .setContentTitle(n.title)
            .setContentText(n.text)
            .setLargeIcon(n.iconKey?.let(::maneuverIcon))
            .setColor(brand.accent.toArgb())
            .setColorized(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /** The maneuver arrow in the brand's text colour on the accent, drawn from the theme's icon. */
    private fun maneuverIcon(key: String): Bitmap? =
        icons.getOrPut(key) {
            val glyph = themes.default.icons[key] ?: return@getOrPut null
            val image = ImageBitmap(ICON_PX, ICON_PX)
            CanvasDrawScope().draw(
                Density(1f),
                LayoutDirection.Ltr,
                Canvas(image),
                Size(ICON_PX.toFloat(), ICON_PX.toFloat()),
            ) { drawGlyph(glyph, brand.onAccent) }
            image.asAndroidBitmap()
        }

    private companion object {
        const val CHANNEL = "navigation"
        const val NOTIFICATION_ID = 1
        const val ICON_PX = 144
    }
}
