package org.numbiex.project

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.numbiex.project.theme.NumbiexTypography

@Composable
internal fun LogoLoopDialog(onDismiss: () -> Unit) {
    val timeline = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            timeline.snapTo(0f)
            timeline.animateTo(LOGO_REVEAL_SECONDS, tween((LOGO_REVEAL_SECONDS * 1000).toInt(), easing = LinearEasing))
            delay(LOGO_LOOP_PAUSE_MILLIS)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Logo study", color = Muted, fontSize = NumbiexTypography.Label)
                TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
            }
            NumbiexLogo(Modifier.fillMaxWidth(), timeline.value, ink = LogoInk)
        }
    }
}
