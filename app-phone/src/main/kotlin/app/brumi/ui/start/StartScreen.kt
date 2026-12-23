package app.brumi.ui.start

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.brumi.R
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.components.StartBackdrop

/**
 * The logo while the app starts, in the style of [theme]; a tap skips it. It continues Android's own start window
 * (see [StartArt]) without a visible step: first that window's plain colour, then the theme's pattern blends in.
 */
@Composable
fun StartScreen(visible: Boolean, theme: ThemeSpec?, onSkip: () -> Unit) {
    AnimatedVisibility(visible, enter = EnterTransition.None, exit = fadeOut(tween(FADE_MS))) {
        val backdrop = remember { Animatable(0f) }
        LaunchedEffect(theme != null) { if (theme != null) backdrop.animateTo(1f, tween(BLEND_MS)) }
        val skip = Modifier.clickable(interactionSource = null, indication = null, onClick = onSkip)
        if (theme != null) StartArtwork(theme, skip) { backdrop.value }
    }
}

/** The start screen itself, with its pattern as visible as [backdrop] says. */
@Composable
internal fun StartArtwork(theme: ThemeSpec, modifier: Modifier = Modifier, backdrop: () -> Float) {
    Box(modifier.fillMaxSize().background(theme.start.middle), contentAlignment = Alignment.Center) {
        StartBackdrop(theme.start, Modifier.fillMaxSize().graphicsLayer { alpha = backdrop() })
        Image(
            painterResource(StartArt.of(theme.id).logo),
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier.requiredSize(LOGO),
        )
    }
}

/** The size Android 12 and later give the icon in their start window. */
private val LOGO = 288.dp
private const val BLEND_MS = 450
private const val FADE_MS = 300
