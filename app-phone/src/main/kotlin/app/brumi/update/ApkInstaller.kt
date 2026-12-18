package app.brumi.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** Where installing an update stands. */
sealed interface InstallState {
    data object Idle : InstallState

    /** [percent] is null while the size is unknown. */
    data class Downloading(val percent: Int?) : InstallState

    /** Handed to Android; it asks the user to confirm (and, the first time, to allow installs from Brumi). */
    data object Confirming : InstallState

    data class Failed(val message: String) : InstallState
}

/**
 * Downloads a release APK and installs it with Android's [PackageInstaller]. Android always asks the user to
 * confirm; the APK must be signed with the same key as the installed app.
 */
@Singleton
class ApkInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val state: StateFlow<InstallState> = status

        /** Android's confirmation screen, for the activity to show; cleared once shown. */
        val confirm: StateFlow<Intent?> = pendingConfirm

        fun confirmShown() {
            pendingConfirm.value = null
        }

        /**
         * Whether the Play Store is the installer of record: Brumi from Google Play, or installed with
         * `scripts/installeer-voor-android-auto.sh` so Android Auto accepts it (issue #28). Installing an update
         * ourselves would make Brumi the installer and Android Auto would refuse it again.
         */
        fun installedByPlay(): Boolean {
            val pm = context.packageManager
            val installer =
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        pm.getInstallSourceInfo(context.packageName).installingPackageName
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstallerPackageName(context.packageName)
                    }
                }.getOrNull()
            return installer == PLAY_STORE
        }

        suspend fun install(url: String) {
            if (status.value is InstallState.Downloading) return
            status.value = InstallState.Downloading(null)
            try {
                withContext(Dispatchers.IO) { downloadAndCommit(url) }
                status.value = InstallState.Confirming
            } catch (e: IOException) {
                status.value =
                    InstallState.Failed("Downloaden lukt niet. Controleer je verbinding en probeer het opnieuw.")
            } catch (e: SecurityException) {
                status.value = InstallState.Failed("Android staat installeren niet toe: ${e.message.orEmpty()}")
            } catch (e: RuntimeException) {
                status.value = InstallState.Failed("Installeren lukt niet: ${e.message.orEmpty()}")
            }
        }

        private fun downloadAndCommit(url: String) {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            var connection: HttpURLConnection? = null
            var committed = false
            try {
                connection = (URL(url).openConnection() as HttpURLConnection)
                connection.instanceFollowRedirects = true
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.setRequestProperty("User-Agent", "Brumi")
                if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    session.openWrite("brumi.apk", 0, total).use { out ->
                        val buffer = ByteArray(BUFFER)
                        var done = 0L
                        var shown = -1
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != shown) {
                                    shown = percent
                                    status.value = InstallState.Downloading(percent)
                                }
                            }
                        }
                        session.fsync(out)
                    }
                }
                val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
                val flags =
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val callback = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                session.commit(callback.intentSender)
                committed = true
            } finally {
                // Whatever went wrong (no network, a full disk, a refusal): no half-written session stays behind.
                if (!committed) runCatching { session.abandon() }
                session.close()
                connection?.disconnect()
            }
        }

        companion object {
            private const val PLAY_STORE = "com.android.vending"
            private const val TIMEOUT_MILLIS = 30_000
            private const val BUFFER = 64 * 1024

            private val status = MutableStateFlow<InstallState>(InstallState.Idle)
            private val pendingConfirm = MutableStateFlow<Intent?>(null)

            /** The result Android reports for a session. */
            internal fun onResult(intent: Intent) {
                when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirm =
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                        pendingConfirm.value = confirm
                        status.value = InstallState.Confirming
                    }
                    // On success Android replaces the app and restarts nothing; the old process ends.
                    PackageInstaller.STATUS_SUCCESS -> status.value = InstallState.Idle
                    PackageInstaller.STATUS_FAILURE_ABORTED -> status.value = InstallState.Idle
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        status.value =
                            InstallState.Failed(
                                "Deze versie past niet over de geïnstalleerde app (andere ondertekening). " +
                                    "Verwijder Brumi en installeer de nieuwe versie opnieuw.",
                            )
                    else ->
                        status.value =
                            InstallState.Failed(
                                "Installeren is niet gelukt" +
                                    (
                                        intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" }
                                            ?: "."
                                    ),
                            )
                }
            }
        }
    }

/** Receives the outcome of an install session. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ApkInstaller.onResult(intent)
}
