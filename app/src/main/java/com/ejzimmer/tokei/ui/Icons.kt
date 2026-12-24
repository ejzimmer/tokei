package com.ejzimmer.tokei.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// The handful of glyphs the buttons need, drawn here rather than pulled in
// from material-icons-extended -- that artifact carries a few thousand
// vectors to get five of them. Every path is on the standard 24x24 icon
// grid, and the fill is a placeholder: Icon() tints them at the call site.

/** Circular arrow -- the reset buttons. */
val ResetIcon = iconVector(
    "reset",
    "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-8 8s3.58 8 8 8c3.73 0 6.84-2.55 " +
        "7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 " +
        "4.22 1.78L13 11h7V4l-2.35 2.35z",
)

/** Triangle -- start/resume. */
val StartIcon = iconVector("start", "M8 5v14l11-7z")

/** Two bars -- pause, and the work timer's stop, which is the same act. */
val PauseIcon = iconVector("pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z")

/** A flag on a pole -- when the work dial's ring fills. */
val FlagIcon = iconVector("flag", "M14.4 6L14 4H5v17h2v-7h5.6l.4 2h7V6z")

/** A square -- silencing a ringing alarm, which stops rather than pauses. */
val StopIcon = iconVector("stop", "M6 6h12v12H6z")

/** A tick -- saying the bread is in the fridge. */
val CheckIcon = iconVector("check", "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z")

/** A beamed pair of notes -- previewing a timer's tone. Three paths: the
 * stems and their beam as one outline, then a head hung off each stem. */
val MusicNotesIcon = iconVector(
    "musicNotes",
    "M9 17V5l11-2v12h-2V5.4l-7 1.2V17z",
    "M3.9 17a3 2.4 0 1 0 6 0a3 2.4 0 1 0 -6 0z",
    "M12.9 15a3 2.4 0 1 0 6 0a3 2.4 0 1 0 -6 0z",
)

/** A beach umbrella -- the work timer's holiday mode. */
val HolidayIcon = iconVector(
    "holiday",
    "M13.13 14.56l1.43-1.43 6.44 6.44L19.57 21zm4.29-5.73l2.86-2.86c-3.95-3.95-10.35-3.96-14.3-.02 " +
        "3.93-1.3 8.31-.25 11.44 2.88zM5.95 5.98c-3.94 3.95-3.93 10.35.02 14.3l2.86-2.86C5.7 14.29 " +
        "4.65 9.91 5.95 5.98zm.02-.02l-.01.01c-.38 3.01 1.17 6.88 4.3 10.02l5.73-5.73c-3.13-3.13-7.01-4.68-10.02-4.3z",
)

private fun iconVector(name: String, vararg pathData: String): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    pathData.forEach { builder.addPath(addPathNodes(it), fill = SolidColor(Color.White)) }
    return builder.build()
}
