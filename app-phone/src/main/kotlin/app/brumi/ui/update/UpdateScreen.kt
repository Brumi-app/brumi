package app.brumi.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.data.update.AvailableUpdate
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.ui.components.SectionTitle
import app.brumi.ui.components.ThemedBackground
import app.brumi.update.InstallState

/**
 * Shown instead of the app while a newer release exists: what changed since the installed version, and a button
 * that downloads and installs it. Without an APK in the release it opens the release page instead.
 */
@Composable
fun UpdateScreen(
    update: AvailableUpdate,
    installed: String,
    install: InstallState,
    onInstall: () -> Unit,
    onOpenPage: () -> Unit,
    /** Installed with the Play Store as installer (for Android Auto): no install here, only advice. */
    installedByPlay: Boolean = false,
    onLater: () -> Unit = {},
) {
    val t = BrumiTheme.current
    ThemedBackground(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .safeDrawingPadding()
                    .padding(16.dp)
                    .widthIn(max = 560.dp)
                    .themedSurface()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("Nieuwe versie beschikbaar")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThemedIcon("file", t.colors.accent, size = 28.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Brumi ${update.version}", style = t.typography.title, color = t.colors.onPanel)
                    Text(
                        "Je gebruikt versie $installed. Installeer eerst de nieuwe versie; daarna kun je verder.",
                        style = t.typography.body,
                        color = t.colors.onPanel,
                    )
                }
            }
            val notes = update.notes.filter { it.changes.isNotEmpty() }
            if (notes.isNotEmpty()) {
                SectionTitle("Wat is er nieuw")
                notes.forEach { release ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Versie ${release.version}", style = t.typography.label, color = t.colors.onPanelMuted)
                        release.changes.forEach { change ->
                            Text("•  $change", style = t.typography.body, color = t.colors.onPanel)
                        }
                    }
                }
            }
            val status =
                when (install) {
                    is InstallState.Downloading -> "Downloaden…" + (install.percent?.let { " $it%" } ?: "")
                    InstallState.Confirming -> "Bevestig de installatie in het venster van Android."
                    is InstallState.Failed -> install.message
                    InstallState.Idle -> null
                }
            status?.let {
                Text(
                    it,
                    style = t.typography.body,
                    color = if (install is InstallState.Failed) t.colors.danger else t.colors.onPanelMuted,
                )
            }
            if (installedByPlay) {
                Text(
                    "Brumi is geïnstalleerd zodat Android Auto hem toelaat. Werk hem bij met " +
                        "scripts/installeer-voor-android-auto.sh; een update via de app zou Android Auto " +
                        "weer laten weigeren.",
                    style = t.typography.body,
                    color = t.colors.onPanel,
                )
                t.slots.actionButton(
                    ActionButtonParams("Nu niet", null, onLater, ButtonEmphasis.Primary),
                    Modifier,
                )
            } else if (update.apkUrl != null) {
                t.slots.actionButton(
                    ActionButtonParams(
                        if (install is InstallState.Failed) "Opnieuw proberen" else "Installeren",
                        "file",
                        { if (install !is InstallState.Downloading) onInstall() },
                        ButtonEmphasis.Primary,
                    ),
                    Modifier,
                )
            } else {
                t.slots.actionButton(
                    ActionButtonParams("Bekijken op GitHub", "file", onOpenPage, ButtonEmphasis.Primary),
                    Modifier,
                )
            }
        }
    }
}
