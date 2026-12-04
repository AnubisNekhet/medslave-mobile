package pizza.kulhad.medslave.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import pizza.kulhad.medslave.Rs

/* Autoscroll (Reels Mode, the bot button): after Settings › Reels › Autoscroll's wait the question is revealed (a sequential cloze one step per
   wait) and, after the answer's, the reel moves on, as a swipe up would. the wait starts over after a touch, and holds while anything
   is open over the card or the app is in the background. the screen stays on while it runs */
@Composable
fun AutoScroll(rs: Rs) {
    val on = rs.autoOn && rs.set.reels && rs.set.autoscroll && rs.cur != null
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
    val r = rs.reels
    val held = rs.touching ||
        !rs.resumed ||
        r.sheet != null ||
        r.dots ||
        r.reposting ||
        rs.progressOpen ||
        rs.settingsOpen ||
        rs.reelsFeed.open ||
        rs.tutorial ||
        rs.tour != null ||
        rs.dialog != null ||
        rs.noteFor != null ||
        rs.addDeck ||
        rs.importing ||
        rs.importTypes != null ||
        rs.deckChange != null ||
        rs.updater.offer != null ||
        rs.updater.notes != null
    val secs = if (rs.stage == 0) rs.set.scrollq else rs.set.scrolla
    LaunchedEffect(on, held, rs.cur, rs.stage, rs.web.seqLeft, secs) {
        if (!on || held) return@LaunchedEffect
        while (true) { // again if the step couldn't be taken (a card still on its way)
            delay((secs * 1000).toLong())
            rs.advance()
        }
    }
}

/** whether a finger is on the card area (rs.touching); takes nothing from the gestures */
suspend fun PointerInputScope.watchTouch(rs: Rs) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    rs.touching = true
    try {
        do {
            val e = awaitPointerEvent(PointerEventPass.Initial)
        } while (e.changes.any { it.pressed })
    } finally {
        rs.touching = false
    }
}
