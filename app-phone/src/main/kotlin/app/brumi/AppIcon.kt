package app.brumi

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.theme.ThemeRegistry
import app.brumi.trip.NavigationSession
import app.brumi.trip.keepGoing
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's icon in the launcher follows the chosen theme. Every theme has its own entry in the manifest (drawn by
 * `tools/app-icons.py`), and exactly one of them is enabled.
 */
@Singleton
class AppIcon
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val themes: ThemeRegistry,
        private val session: NavigationSession,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + keepGoing("het app-icoon"))

        /**
         * Puts the right icon in the launcher. Android closes a screen that was opened with the icon that goes away,
         * so only call this when the app is out of sight; nothing happens during a trip or while another app's
         * screen (such as a file picker) is open on top of ours.
         */
        fun follow() {
            scope.launch {
                val chosen = settings.settings.first()
                if (session.run.value != null || coveredByOther()) return@launch
                show(if (chosen.themedAppIcon) themes[chosen.themeId].id else ThemeRegistry.DEFAULT_THEME_ID)
            }
        }

        private fun coveredByOther(): Boolean =
            context
                .getSystemService(ActivityManager::class.java)
                .appTasks
                .mapNotNull { it.taskInfo?.topActivity }
                .any { it.className != BrumiActivity::class.java.name }

        /** The new icon first, so there is never a moment without one. */
        internal fun show(themeId: String) {
            set(themeId, true)
            themes.themes.filter { it.id != themeId }.forEach { set(it.id, false) }
        }

        private fun set(themeId: String, on: Boolean) {
            val name = ComponentName(context, entry(themeId))
            val now =
                when (context.packageManager.getComponentEnabledSetting(name)) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> themeId == ThemeRegistry.DEFAULT_THEME_ID
                    else -> false
                }
            if (now == on) return
            context.packageManager.setComponentEnabledSetting(
                name,
                if (on) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }

        companion object {
            /** The manifest entry with the icon of [themeId]. */
            internal fun entry(themeId: String): String =
                if (themeId == ThemeRegistry.DEFAULT_THEME_ID) {
                    "app.brumi.MainActivity"
                } else {
                    "app.brumi.icon." + themeId.replace('-', '_')
                }
        }
    }

/** After an update: a theme that no longer exists may not leave the app without an icon. */
@AndroidEntryPoint
class AppUpdatedReceiver : BroadcastReceiver() {
    @Inject lateinit var appIcon: AppIcon

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) appIcon.follow()
    }
}
