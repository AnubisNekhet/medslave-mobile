package pizza.kulhad.medslave.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pizza.kulhad.medslave.FOLLOW_ID
import pizza.kulhad.medslave.Node
import pizza.kulhad.medslave.PickShelf
import pizza.kulhad.medslave.Picks
import pizza.kulhad.medslave.Rs
import pizza.kulhad.medslave.TagIndex
import pizza.kulhad.medslave.TagNode

/** a picker row's thing: a deck (or subject, subdeck) or a tag */
private class PickNode(val name: String, val key: String, val kids: List<PickNode>, val parent: List<String> = emptyList())

private fun deckNode(n: Node, id: String, over: List<String>): PickNode {
    val k = "$id/${n.segs.joinToString(" › ")}"
    return PickNode(n.name, k, n.kids.sortedBy { it.name.lowercase() }.map { deckNode(it, id, listOf(k) + over) }, over)
}

private fun tagNode(t: TagNode, over: List<String>): PickNode = PickNode(t.name, t.key, t.kids.map { tagNode(it, listOf(t.key) + over) }, over)

/** the reels feed (Home's long press) or the search filter (its tag button): decks (open first), tags, and presets, behind three
 icons. it comes in as Settings does */
@Composable
fun PicksPanel(rs: Rs, feed: Picks) {
    val shelf = rs.shelf
    val came = remember { Animatable(0f) }
    LaunchedEffect(Unit) { came.animateTo(1f, tween(220, easing = LinearOutSlowInEasing)) }
    var tab by remember { mutableStateOf(0) }
    val opened = remember { mutableStateListOf<String>() } // the rows folded open
    val deck = rs.deck
    val mains = remember(deck) {
        deck.parts.map { p -> PickNode(p.name, p.id, p.tree.top.sortedBy { it.name.lowercase() }.map { deckNode(it, p.id, listOf(p.id)) }) }
    }
    val tagTree by produceState<List<PickNode>?>(null, deck) {
        value = withContext(Dispatchers.IO) { runCatching { TagIndex.of(deck).tree.map { tagNode(it, emptyList()) } }.getOrDefault(emptyList()) }
    }
    val cards by produceState<Int?>(null, deck, feed.using, feed.decks, feed.tags) {
        value = withContext(Dispatchers.IO) { runCatching { feed.count() }.getOrNull() }
    }
    val body = (LocalConfiguration.current.screenHeightDp * .5f).dp
    var adding by remember { mutableStateOf(false) }
    if (adding) AddPreset(feed) { adding = false }
    Popup(
        {
            Txt(feed.title, bold = true)
            Spacer(Modifier.weight(1f))
            /* Clear lets every pick go (the box keeps its room, so the header never moves) */
            Box(
                Modifier.size(52.dp, 36.dp).then(if (feed.any) Modifier.press(shape = RoundedCornerShape(6.dp)) { feed.reset() } else Modifier),
                contentAlignment = Alignment.Center
            ) { if (feed.any) Txt("Clear", size = 14.4.sp, color = P.faint, lines = 1) }
        },
        { feed.close() },
        maxH = .9f
    ) {
        Column(
            Modifier.graphicsLayer {
                translationX = (came.value - 1) * 24 * density
                alpha = came.value
            }
        ) {
            Row(Modifier.fillMaxWidth().dashedBottom(P.divider).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
                listOf(Ic.CARDS to "Decks", Ic.TAG to "Tags", Ic.ADDBOX to "Presets").forEachIndexed { i, (icon, _) ->
                    val on = tab == i
                    Box(Modifier.size(51.dp, 40.dp).press(bg = if (on) P.press else null, shape = RoundedCornerShape(8.dp)) { tab = i }, contentAlignment = Alignment.Center) {
                        Icon(icon, 22.dp, if (on) P.text else lerp(P.card, P.icon.copy(alpha = 1f), .45f), if (on) 2.4f else 2f)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().height(body).padding(top = 8.dp)) {
                when (tab) {
                    0 -> DeckPages(rs, feed, mains, opened)
                    1 -> {
                        val t = tagTree
                        if (t == null || t.isEmpty()) {
                            Note(if (t == null) "Reading your tags…" else "None of your cards have tags.")
                        } else {
                            val rows = flat(t, opened, "t", shelf.pins, heldOpen(true, feed.tags))
                            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                                items(rows, key = { it.first.key }) { (n, d) -> PickRow(rs, feed, true, n, d, opened) }
                            }
                        }
                    }
                    else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 13.dp)) {
                        /* a custom combination (something picked, no preset on): it can be saved as one */
                        if (feed.canSave) {
                            Txt(
                                "Add this preset",
                                size = 14.4.sp,
                                bold = true,
                                color = P.hi,
                                modifier = Modifier.fillMaxWidth().press(shape = RoundedCornerShape(10.dp)) { adding = true }.padding(start = 37.dp, end = 3.dp, top = 11.dp, bottom = 11.dp)
                            )
                        }
                        PresetRow(if (feed.canSave) 1 else 0, Picks.ALL, "Nothing filtered", !feed.any) { feed.reset() }
                        PresetRow(1, "Custom", "The decks and tags you pick here", feed.using == null && feed.any) { feed.use(null) }
                        PresetRow(2, "Following", "Only accounts you follow", feed.using == FOLLOW_ID) { feed.use(FOLLOW_ID) }
                        shelf.saved.forEachIndexed { i, x -> PresetRow(i + 3, x.name, summary(rs, x), feed.using == x.id, { shelf.drop(x.id) }) { feed.use(x.id) } }
                    }
                }
            }
            val n = cards
            Txt(
                when {
                    n == null -> "Counting…"
                    n == 0 -> "${feed.name()} · nothing matches"
                    else -> "${feed.name()} · %,d card%s".format(n, if (n == 1) "" else "s")
                },
                size = 13.sp,
                color = P.faint,
                align = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().dashedBottom(P.divider, top = true).padding(vertical = 10.dp)
            )
        }
    }
}

/** a saved preset as a line: what's picked, an excluded one with - in front */
private fun summary(rs: Rs, p: PickShelf.Preset): String {
    fun mark(v: Int) = if (v == Picks.OFF) "-" else ""
    val d = p.decks.mapNotNull { (k, v) ->
        val part = rs.deck.parts.find { it.id == k.substringBefore('/') } ?: return@mapNotNull null
        mark(v) + if ('/' in k) k.substringAfter('/') else part.name
    }
    val t = p.tags.map { (k, v) -> "${mark(v)}#${k.substringAfterLast("::")}" }
    return (d + t).joinToString(", ").ifEmpty { "Nothing of it is here" }
}

/** the popup's +: a name for the picks as they are */
@Composable
private fun AddPreset(feed: Picks, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val add = {
        feed.add(name)
        close()
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(P.card).border(1.dp, P.border, RoundedCornerShape(8.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Txt("Add this preset", bold = true)
            Field(name, { name = it }, "Name", Modifier.fillMaxWidth(), go = add)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Cancel", h = 36.dp, size = 14.4.sp, pad = 16.dp, onClick = close)
                Btn("Add", p = true, h = 36.dp, size = 14.4.sp, pad = 16.dp, onClick = add)
            }
        }
    }
}

@Composable
private fun Note(text: String) = Txt(text, size = 14.sp, color = P.faint, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp))

/** the rows held open: every row above a picked (or excluded) one, up to the top, so no pick is ever folded out of sight. worked out
 from the picked keys: a tag's parents are its name cut at ::, a deck row's its path cut at › */
private fun heldOpen(tag: Boolean, picks: Map<String, Int>): Set<String> {
    val out = HashSet<String>()
    val sep = if (tag) "::" else " › "
    picks.keys.forEach { k ->
        var at = k.lastIndexOf(sep)
        var rest = k
        while (at > 0) {
            rest = rest.substring(0, at)
            out.add(rest)
            at = rest.lastIndexOf(sep)
        }
    }
    return out
}

/** the rows showing, with their depth: a row's kids follow it while it's folded open. pinned rows come first among their siblings */
private fun flat(l: List<PickNode>, opened: List<String>, kind: String, pins: Set<String>, held: Set<String>): List<Pair<PickNode, Int>> {
    val out = ArrayList<Pair<PickNode, Int>>()
    fun walk(ns: List<PickNode>, d: Int) {
        val order = if (pins.isEmpty()) ns else ns.sortedByDescending { "$kind\n${it.key}" in pins }
        order.forEach {
            out.add(it to d)
            if (it.key in held || "$kind\n${it.key}" in opened) walk(it.kids, d + 1)
        }
    }
    walk(l, 0)
    return out
}

/** a page per main deck, swiped sideways (dots and its name on top): a row for all of it, then its subjects, folding open to subdecks */
@Composable
private fun DeckPages(rs: Rs, feed: Picks, mains: List<PickNode>, opened: MutableList<String>) {
    if (mains.isEmpty()) return Note("No decks yet.")
    val st = rememberPagerState { mains.size }
    if (mains.size > 1) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            mains.indices.forEach { i -> Box(Modifier.padding(horizontal = 3.dp).size(6.dp).clip(CircleShape).background(if (i == st.currentPage) P.text else P.border)) }
        }
    }
    Txt(mains.getOrNull(st.currentPage)?.name ?: "", size = 15.sp, bold = true, lines = 1, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp))
    HorizontalPager(st, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { i ->
        val m = mains[i]
        val rows = flat(m.kids, opened, "d", rs.shelf.pins, heldOpen(false, feed.decks))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            item { PickRow(rs, feed, false, m, 0, opened, all = true) }
            items(rows, key = { it.first.key }) { (n, d) -> PickRow(rs, feed, false, n, d, opened) }
        }
    }
}

/** a chevron (when it has rows under it), the name and the three-way switch. a row with nothing under it: its name works the switch too.
 a long press on the name pins the row above its siblings, or lets it go (not the All of row) */
@Composable
private fun PickRow(rs: Rs, feed: Picks, tag: Boolean, n: PickNode, depth: Int, opened: MutableList<String>, all: Boolean = false) {
    val picks = if (tag) feed.tags else feed.decks
    val v = picks[n.key] ?: 0
    val under = n.parent.firstNotNullOfOrNull { picks[it] } ?: 0 // what a row that's off goes with
    val id = "${if (tag) "t" else "d"}\n${n.key}"
    val kids = !all && n.kids.isNotEmpty()
    val cycle = { feed.set(tag, n.key, (v + 1) % 3) }
    val held = kids && n.key in heldOpen(tag, picks) // something under it is picked: it stays open
    val fold = { if (!held) if (id in opened) opened.remove(id) else opened.add(id) }
    Row(Modifier.fillMaxWidth().padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
        if (!all) {
            val open = held || id in opened
            Box(
                Modifier.size(35.dp).then(if (kids && !held) Modifier.press { fold() } else Modifier),
                contentAlignment = Alignment.Center
            ) { if (kids) Icon(Ic.RIGHT, 18.dp, if (held) P.faint.copy(alpha = P.faint.alpha * .4f) else P.faint, 2.4f, modifier = Modifier.rotate(if (open) 90f else 0f)) }
        }
        val pinned = !all && id in rs.shelf.pins
        val pin = {
            rs.reels.buzz()
            rs.shelf.pin(id)
        }
        Row(
            Modifier.weight(1f).press(onLong = if (all) null else pin) { if (kids) fold() else cycle() }
                .padding(start = if (all) 12.dp else 8.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (pinned) Icon(Ic.PIN, 14.dp, P.hi, 2.4f)
                Txt(if (all) "All of ${n.name}" else n.name, size = 16.sp, bold = all, color = if (all) P.hi else P.text, lines = 1)
            }
            TriSwitch(v, under, cycle)
        }
    }
}

/** excluded (knob left, red), off (middle), on (right, filled); off under a picked row, its colour faintly */
@Composable
private fun TriSwitch(v: Int, under: Int, tap: () -> Unit) {
    val x by animateFloatAsState(
        if (v == Picks.ON) {
            29f
        } else if (v == Picks.OFF) {
            3f
        } else {
            16f
        },
        tween(200),
        label = "tri"
    )
    val bg = when {
        v == Picks.ON -> P.hi
        v == Picks.OFF -> P.red
        under == Picks.ON -> P.hi.copy(alpha = .29f)
        under == Picks.OFF -> P.red.copy(alpha = .29f)
        else -> P.border
    }
    Box(Modifier.size(52.dp, 26.dp).clip(RoundedCornerShape(13.dp)).background(bg).clickable(onClick = tap)) {
        Box(Modifier.offset(x = x.dp, y = 3.dp).size(20.dp).clip(CircleShape).background(if (v == 0) P.faint else P.card))
    }
}
