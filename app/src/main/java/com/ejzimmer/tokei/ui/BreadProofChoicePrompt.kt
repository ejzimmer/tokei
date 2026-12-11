package com.ejzimmer.tokei.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ejzimmer.tokei.data.BREAD_PROOF_CHOICE_MESSAGE

/** What a bread timer shows once its proof has rung. Stop silences the alarm
 * and leaves the reminders going until a choice starts that step's timer. */
@Composable
fun BreadProofChoicePrompt(
    isRinging: Boolean,
    onStopAlarm: () -> Unit,
    onProofLonger: () -> Unit,
    onShape: () -> Unit,
) {
    Text(BREAD_PROOF_CHOICE_MESSAGE, color = Face, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onProofLonger,
            colors = ButtonDefaults.buttonColors(containerColor = SurfaceRaised, contentColor = Face),
        ) {
            Text("Proof longer")
        }
        Button(
            onClick = onShape,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background),
        ) {
            Text("Shape")
        }
    }
    if (isRinging) {
        Button(
            onClick = onStopAlarm,
            colors = ButtonDefaults.buttonColors(containerColor = SurfaceRaised, contentColor = Face),
        ) {
            Icon(StopIcon, contentDescription = "Stop", modifier = Modifier.size(20.dp))
        }
    }
}
