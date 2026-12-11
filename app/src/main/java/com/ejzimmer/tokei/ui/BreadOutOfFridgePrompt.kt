package com.ejzimmer.tokei.ui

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
import com.ejzimmer.tokei.data.BREAD_IN_FRIDGE_MESSAGE

/** What a bread timer shows overnight: no countdown, just the button that
 * takes the bread out and starts the proof. */
@Composable
fun BreadOutOfFridgePrompt(onTakeOutOfFridge: () -> Unit) {
    Text(BREAD_IN_FRIDGE_MESSAGE, color = Face, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Button(
        onClick = onTakeOutOfFridge,
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background),
    ) {
        Icon(StartIcon, contentDescription = "It's out of the fridge", modifier = Modifier.size(20.dp))
    }
}
