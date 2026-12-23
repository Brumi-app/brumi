package app.brumi.ui.start

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.brumi.R

/**
 * The white logo on Brumi's purple while the app starts; a tap skips it. This is the brand, not the theme: it is the
 * same for every theme and continues Android's own start window (`Theme.Brumi.Start`) without a visible change.
 */
@Composable
fun StartScreen(visible: Boolean, onSkip: () -> Unit) {
    AnimatedVisibility(visible, enter = EnterTransition.None, exit = fadeOut(tween(FADE_MS))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colorResource(R.color.ic_launcher_background))
                .clickable(interactionSource = null, indication = null, onClick = onSkip),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.ic_logo_white),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.requiredSize(LOGO),
            )
        }
    }
}

/** The size Android 12 and later give the icon in their start window. */
private val LOGO = 288.dp
private const val FADE_MS = 300
