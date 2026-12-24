package com.ejzimmer.tokei.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ejzimmer.tokei.data.RunCounts
import com.ejzimmer.tokei.data.TimerKind
import com.ejzimmer.tokei.data.TimerStatus
import com.ejzimmer.tokei.data.isWorkTimer
import java.time.LocalDate

@Composable
fun TimerListScreen(
    viewModel: TimerViewModel,
    notificationsGranted: Boolean,
    exactAlarmGranted: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarm: () -> Unit,
) {
    val timers by viewModel.timers.collectAsState()
    val nowMs by viewModel.clockTick.collectAsState()
    val workState by viewModel.workState.collectAsState()
    val listState = rememberLazyListState()
    // The timer just added with a button below, until its card has taken
    // focus. New timers go on the end of the list, which on a full screen is
    // out of sight -- so scroll it in first; the card grabs focus once it's
    // composed.
    var newTimerId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(newTimerId) {
        val index = timers.indexOfFirst { it.id == newTimerId }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Background) {
        Column(modifier = Modifier.padding(16.dp).fillMaxSize()) {
            Text(
                "時計 Tokei",
                color = Face,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            if (!notificationsGranted) {
                PermissionBanner(
                    "Enable notifications so a finished timer can be stopped from the lock screen.",
                    "Enable",
                    onRequestNotifications,
                )
            }
            if (!exactAlarmGranted) {
                PermissionBanner(
                    "Allow exact alarms so timers ring precisely on time, even locked or backgrounded.",
                    "Allow",
                    onRequestExactAlarm,
                )
            }

            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(timers, key = { it.id }) { timer ->
                    TimerCard(
                        timer = timer,
                        workInfo = if (timer.isWorkTimer) {
                            workCardInfo(
                                state = workState,
                                timer = timer,
                                today = LocalDate.now(),
                                nowMs = nowMs,
                            )
                        } else {
                            null
                        },
                        runCount = RunCounts.getRunCount(timer.id),
                        nowMs = nowMs,
                        onRename = { viewModel.rename(timer.id, it) },
                        onDelete = { viewModel.deleteTimer(timer.id) },
                        onSoundChange = { viewModel.setSound(timer.id, it) },
                        onPreviewSound = { viewModel.previewSound(timer.soundId) },
                        onDigit = { phase, field, digit -> viewModel.enterDigit(timer.id, phase, field, digit) },
                        onBackspace = { phase, field -> viewModel.backspaceDigit(timer.id, phase, field) },
                        onStartPause = {
                            if (timer.status == TimerStatus.RUNNING) {
                                viewModel.pause(timer.id)
                            } else {
                                viewModel.start(timer.id)
                            }
                        },
                        onReset = { viewModel.reset(timer.id) },
                        onStopAlarm = { viewModel.stopAlarm(timer.id) },
                        onSelectPhase = { phase -> viewModel.selectPhase(timer.id, phase) },
                        onRestSoundChange = { viewModel.setRestSound(timer.id, it) },
                        onPreviewRestSound = { viewModel.previewSound(timer.restSoundId) },
                        onPutBreadInFridge = { viewModel.putBreadInFridge(timer.id) },
                        onTakeBreadOutOfFridge = { viewModel.takeBreadOutOfFridge(timer.id) },
                        onProofBreadLonger = { viewModel.proofBreadLonger(timer.id) },
                        onShapeBread = { viewModel.shapeBread(timer.id) },
                        onHolidayModeChange = viewModel::setHolidayMode,
                        autoFocus = timer.id == newTimerId,
                        onAutoFocused = { newTimerId = null },
                    )
                }
            }

            // One button per kind rather than a menu: there are only three,
            // and adding a timer shouldn't cost two taps.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                // An equal share of the width each rather than their natural
                // size: at a large system font scale intrinsic-width buttons
                // run off the side of a narrow phone. Slimmer side padding
                // than the default so three labels still fit side by side.
                listOf(
                    TimerKind.COUNTDOWN to "+ Countdown",
                    TimerKind.POMODORO to "+ Pomodoro",
                    TimerKind.STOPWATCH to "+ Stopwatch",
                ).forEach { (kind, label) ->
                    Button(
                        onClick = { newTimerId = viewModel.addTimer(kind) },
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceRaised, contentColor = Face),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner(message: String, actionLabel: String, onClick: () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        Text(message, color = FaceDim, fontSize = 13.sp)
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Text(actionLabel)
        }
    }
}
