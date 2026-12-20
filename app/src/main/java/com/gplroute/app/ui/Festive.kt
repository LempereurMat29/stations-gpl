package com.gplroute.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gplroute.app.data.Holiday
import kotlin.random.Random

/**
 * Fond décoré selon la fête du moment : symboles semés au hasard (toujours au même endroit),
 * très transparents, qui descendent lentement.
 */
@Composable
fun FestiveBackground(holiday: Holiday, modifier: Modifier = Modifier) {
    val items = remember(holiday) {
        val rnd = Random(holiday.name.hashCode())
        List(26) {
            Triple(rnd.nextFloat(), rnd.nextFloat(), holiday.symbols[rnd.nextInt(holiday.symbols.size)]) to
                (18 + rnd.nextInt(18))
        }
    }
    val fall by rememberInfiniteTransition(label = "fete").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Restart),
        label = "chute",
    )
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val w = maxWidth
        val h = maxHeight
        items.forEach { (pos, size) ->
            val (x, y, symbol) = pos
            val yy = (y + fall) % 1f
            Text(
                symbol,
                fontSize = size.sp,
                modifier = Modifier
                    .offset(x = w * x - 12.dp, y = h * yy - 20.dp)
                    .alpha(0.22f),
            )
        }
    }
}
