package com.ejzimmer.tokei.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ejzimmer.tokei.data.BREAD_PROOF_CHOICE_MESSAGE

/** What a bread timer shows once its proof has rung. Either choice silences
 * the alarm and starts that step's timer. */
@Composable
fun BreadProofChoicePrompt(onProofLonger: () -> Unit, onShape: () -> Unit) {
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
}
