package com.killersparrow1.clashtrackers.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.Decor
import com.killersparrow1.clashtrackers.widget.SeasonDecorGate
import kotlinx.coroutines.delay

/** The decoration for today (re-checked every minute so it appears and goes away by itself). */
@Composable
fun rememberSeasonDecor(): Decor? {
    val c = LocalContext.current
    var d by remember { mutableStateOf(SeasonDecorGate.current(c)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            d = SeasonDecorGate.current(c)
        }
    }
    return d
}

/** Draws [decor] over the Home title: hats on the first letter, the lamp after the last, the lantern hanging beside it. */
@Composable
fun BoxScope.SeasonDecorView(decor: Decor, reduced: Boolean) {
    when (decor) {
        Decor.SANTA_HAT -> Image(
            painterResource(R.drawable.santa_hat), null,
            Modifier.align(Alignment.TopStart).offset(x = (-5).dp, y = (-9).dp).size(22.dp, 18.dp).graphicsLayer { rotationZ = -8f },
        )
        Decor.WITCH_HAT -> Image(
            painterResource(R.drawable.witch_hat), null,
            Modifier.align(Alignment.TopStart).offset(x = (-9).dp, y = (-14).dp).size(30.dp, 25.dp).graphicsLayer { rotationZ = -10f },
        )
        Decor.PARTY_HAT -> Image(
            painterResource(R.drawable.decor_party_hat), null,
            Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-21).dp).size(22.dp, 25.dp).graphicsLayer { rotationZ = -12f },
        )
        Decor.DIYA -> Image(
            painterResource(R.drawable.decor_diya), null,
            Modifier.align(Alignment.CenterEnd).offset(x = 28.dp, y = 2.dp).size(26.dp, 24.dp),
        )
        Decor.LANTERN -> {
            val sway = if (reduced) 0f else {
                val t = rememberInfiniteTransition(label = "lantern")
                val v by t.animateFloat(-6f, 6f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "sway")
                v
            }
            Image(
                painterResource(R.drawable.decor_lantern), null,
                Modifier.align(Alignment.TopEnd).offset(x = 20.dp, y = (-12).dp).size(17.dp, 31.dp)
                    .graphicsLayer { rotationZ = sway; transformOrigin = TransformOrigin(0.5f, 0f) },
            )
        }
    }
}
