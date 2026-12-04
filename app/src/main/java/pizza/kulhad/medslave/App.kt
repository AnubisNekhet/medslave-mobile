package pizza.kulhad.medslave

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings.Global
import android.view.PixelCopy
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect as CRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** a pass's queue entry: a note (its ordinal picked when it comes up), or a missed card coming back (rq), or the card that was up when the
 reels feed changed (pin: shown once at the start, not saved as the place) */
class Item(val n: Note, val rq: Boolean, val o: Int = 0, val pin: Boolean = false) {
    var song: String? = null // the song its reel played (Reels.key), played again when it's come back to
}
class Session(val notes: List<Note>, val name: String, val key: String, val place: String, val q: MutableList<Item>, var i: Int, var ri: Int, var first: Int?) {
    var wr = 0
}
class Cur(val item: Item, val n: Note, val o: Int, val again: Boolean, val json: String)
class Fin(val name: String, val count: Int, val wr: Int, val filtered: Int = 0) // filtered: cards the reels feed skipped
class Dlg(val text: String, val ok: String = "OK", val cancel: Boolean = false, val danger: Boolean = false, val onOk: () -> Unit = {})

/** the leaving card's picture. top: where its first row sits in the stage (px) — after a Reels drag only the card part is kept, from there */
class Ghost(val img: ImageBitmap, val d: Int, val top: Float = 0f) {
    val y = Animatable(0f)
}

val EASE_OUTISH: Easing = CubicBezierEasing(.2f, .7f, .3f, 1f)
val EASE_IN_OUT: Easing = CubicBezierEasing(.42f, 0f, .58f, 1f)
val EASE_IN: Easing = CubicBezierEasing(.42f, 0f, 1f, 1f)
val EASE: Easing = CubicBezierEasing(.25f, .1f, .25f, 1f)

class Rs(val ctx: Context) {
    val store = Store(ctx)
    val set = Settings(store)
    val web = CardWeb(ctx)
    val reels = Reels(this)
    val feed = Feed(this)
    val shelf = PickShelf(this)
    val reelsFeed = ReelsFeed(this)
    val searchPicks = SearchPicks(this)
    val updater = Updater(this) // a newer release on GitHub (checked as the app starts)
    var dark = true

    /** Reels Mode's home views: feed | menu */
    var tab by mutableStateOf("feed")
    lateinit var scope: CoroutineScope
    var activity: Activity? = null
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    // deck
    var deck by mutableStateOf(Deck.EMPTY)
    var loaded by mutableStateOf(false)

    // screens and popups
    var study by mutableStateOf(false)
    var picker by mutableStateOf<Node?>(null)
    var settingsOpen by mutableStateOf(false)
    var settingsSec by mutableStateOf<String?>(null) // the open settings section: ap | rv | da
    var progressOpen by mutableStateOf(false)
    var creditsOpen by mutableStateOf(false)
    var heatOpen by mutableStateOf(false)
    var tutorial by mutableStateOf(false)

    /* Autoscroll (ui/AutoScroll.kt): running (the bot button; not kept), and what holds it: a finger on the card, the app in the background */
    var autoOn by mutableStateOf(false)
    var touching by mutableStateOf(false)
    var resumed by mutableStateOf(true)
    var dialog by mutableStateOf<Dlg?>(null)
    var heatTick by mutableIntStateOf(0)

    // study
    var S: Session? = null
        private set
    var cur by mutableStateOf<Cur?>(null)
    var stage by mutableIntStateOf(0)
    var fin by mutableStateOf<Fin?>(null)
    private var tut = store.get(SEEN) == null // the tutorial hasn't been shown (or was reset in Settings › Progress, Updates & Help)
    private var last: Note? = null

    // import
    var busy by mutableStateOf(false)
    var dkMsg by mutableStateOf("")

    /** the import's progress screen: its current step and percent (null while it can't tell, e.g. copying the file) */
    var impStep by mutableStateOf("")
    var impPct by mutableStateOf<Float?>(null)
    val importing get() = importer != null && importTypes == null && deckChange == null
    var deckChange by mutableStateOf<DeckChange?>(null) // a deck update waiting to be confirmed
    var importTypes by mutableStateOf<List<ImportType>?>(null)
    private var importer by mutableStateOf<Importer?>(null)

    // file pickers, set by the activity
    var saveFile: (name: String, mime: String, data: ByteArray) -> Unit = { _, _, _ -> }
    var openFile: (mimes: Array<String>, then: (Uri) -> Unit) -> Unit = { _, _ -> }

    /* the card's motion: Tinder drag/fly, Flip leave, New Card Reveal; the Reels overlay rides with the card in Scroll up */
    val tx = Animatable(0f)
    val ty = Animatable(0f)
    val rot = Animatable(0f)
    val alpha = Animatable(1f)
    val scale = Animatable(1f)
    val oy = Animatable(0f)
    var ghost by mutableStateOf<Ghost?>(null)
    var leaving = false
    var stageRect = CRect.Zero // the card area in the window (px)
    var stageH = 0f // its height (px)
    var screenW = 0f
    var screenH = 0f
    var density = 1f

    /** when a cloze (or the card's Next Cloze button) was last tapped: such a tap isn't half of a Reels double tap */
    var clozeTapAt = 0L
    fun clozeOpts() = web.cloze(!set.clozebtn, set.clozebtn && set.reels)

    fun rm() = Global.getFloat(ctx.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    private fun post(f: () -> Unit) = main.post(f)

    private fun initWeb(paths: List<String>) {
        web.init(paths, set.source, set.tags, set.hidex)
        sendNotes()
    }

    /* ---- the person's own notes (a ⋯ menu's Add note / Edit note, in Reels and on posts): by Anki note id, under its answer's extra */
    var noteFor by mutableStateOf<Long?>(null) // the note being written
    var noteTick by mutableStateOf(0)
        private set
    fun notesJson(): String = store.obj(NOTEK).toString()
    fun noteText(id: Long): String = store.obj(NOTEK).optString(id.toString())
    fun saveNote(id: Long, text: String) {
        store.mapSet(NOTEK, id.toString(), text.trim().ifEmpty { null })
        noteFor = null
        sendNotes()
    }
    private fun sendNotes() {
        val j = notesJson()
        web.notes(j)
        feed.notes(j)
        noteTick++
    }

    private var pending: Uri? = null
    private var pendingLink: String? = null // a deck link that opened the app before the decks loaded
    fun loadDeck() {
        io.execute {
            DeckStore.recover(ctx)
            DeckStore.migrate(ctx)?.let { store.prefixProgress(it) } // the single deck from before: into its own folder, its progress along
            val d = DeckStore.load(ctx)
            post {
                deck = d
                loaded = true
                initWeb(d.paths)
                clozeOpts()
                if (d.broken.isNotEmpty() && dialog == null) dialog = Dlg(if (d.broken.size == 1) "One deck couldn’t be read. Delete it in Settings › Decks and add it again." else "${d.broken.size} decks couldn’t be read. Delete them in Settings › Decks and add them again.")
                pending?.let {
                    pending = null
                    importUri(it)
                }
                pendingLink?.let {
                    pendingLink = null
                    importUrl(it)
                }
            }
        }
    }

    /* ---------------------------------------------------------------- saved progress (core.js) */
    private fun lastOf(k: String): Pair<Long, Int>? = store.obj(LK).optJSONObject(k)?.let { it.optLong("n") to it.optInt("o") }
    private fun remember() {
        val s = S ?: return
        val c = cur ?: return
        store.mapSet(LK, s.place, JSONObject().put("n", c.n.id).put("o", c.o))
    }

    /** the card on show got a song: kept on its queue entry, and with the saved place so resuming there plays it again */
    fun songPlaying(k: String) {
        val s = S ?: return
        val c = cur ?: return
        c.item.song = k
        if (c.item.pin) {
            savePin(s.place, c.item.n.id, c.o, k)
        } else if (!c.item.rq) {
            store.mapSet(LK, s.place, JSONObject().put("n", c.n.id).put("o", c.o).put("s", k))
        }
    }

    /* the card pinned in front of a changed reels feed's pass, kept as the place until the pass's own first card takes over */
    private fun savePin(place: String, id: Long, o: Int, song: String?) {
        store.mapSet(LK, place, JSONObject().put("pin", JSONArray().put(id).put(o)).put("s", song ?: ""))
    }
    private fun pinOf(place: String, notes: List<Note>): Item? {
        val j = store.obj(LK).optJSONObject(place) ?: return null
        val p = j.optJSONArray("pin") ?: return null
        val n = notes.find { it.id == p.optLong(0) } ?: return null
        return p.optInt(1).takeIf { it in n.ords }?.let { o -> Item(n, false, o, pin = true).also { it.song = j.optString("s").ifEmpty { null } } }
    }
    private fun saveAgain() {
        val s = S ?: return
        val l = JSONArray()
        for (j in maxOf(s.ri + 1, s.i) until s.q.size) {
            val x = s.q[j]
            if (x.rq) l.put(JSONArray().put(x.n.id).put(x.o).put(j - s.ri))
        }
        store.mapSet(AGK, s.place, if (l.length() > 0) l else null)
    }

    /** whether next() will stop at a queued card (a card not yet drawn: any of its note's cards that isn't hidden) */
    private fun shows(x: Item) = (x.pin || rf?.invoke(x.n) != false) &&
        if (x.rq || x.pin) !feed.isHidden(x.n.id, x.o) else x.n.ords.any { !feed.isHidden(x.n.id, it) }

    private fun requeue(c: Cur): Item? {
        val s = S ?: return null
        val gap = Order.RQMIN + (Math.random() * (Order.RQMAX - Order.RQMIN + 1)).toInt()
        val at = Order.requeueAt(s.q, s.i, gap) { shows(it) }
        val x = Item(c.n, true, c.o)
        s.q.add(at, x)
        saveAgain()
        return x
    }

    /* ---------------------------------------------------------------- Reels' swipe down: back a card, its verdict undone */

    /** a card's side as it was left, so it comes back that way (an answered MCQ keeps its pick and option order: mcq, from card.js) */
    private class Kept(val o: Int, val stage: Int, val mcqOk: Boolean?, val marked: Boolean) {
        var mcq: String? = null
    }

    /** a card reviewed this session: its place in the queue, what that was before the verdict, and the copy a miss queued */
    private class Past(val i: Int, val ri: Int, val fsk: Int, val place: Any?, val kept: Kept, val requeued: Item?)
    private val past = ArrayList<Past>()
    private val kept = HashMap<Item, Kept>() // by identity (Item has no equals)

    private fun keep(side: Int = stage) = Kept(cur!!.o, side, mcqOk, reels.marked).also { k -> web.mcqState { k.mcq = it } }

    /** the card on show is leaving with a verdict: a miss comes back later; Reels Mode remembers it all for a swipe down */
    private fun verdict(c: Cur, ok: Boolean) {
        val s = S ?: return
        val rq = if (ok) null else requeue(c)
        if (!ok) s.wr++
        if (set.reels) past.add(Past(s.i, s.ri, fsk, store.obj(LK).opt(s.place), keep(1), rq)) // gone back to, it's answer side up, even if reposted from the question
    }

    /** there's a card to go back to (one hidden since it was reviewed is passed over) */
    fun canBack(): Boolean {
        val s = S ?: return false
        while (past.isNotEmpty() && past.last().let { feed.isHidden(s.q[it.i].n.id, it.kept.o) }) past.removeAt(past.lastIndex)
        return set.reels && cur != null && past.isNotEmpty()
    }

    /** back to the card reviewed before this one, as it was left, with its verdict taken back. this one keeps its side for when it
     comes round again. false: nowhere to go, or a card is already on its way */
    fun back(): Boolean {
        val s = S ?: return false
        if (leaving || reels.reposting || !canBack()) return false
        val p = past.removeAt(past.lastIndex)
        kept[s.q[s.i]] = keep()
        leave(1, false) {
            val i = p.requeued?.let { r -> s.q.indexOfFirst { it === r } } ?: -1
            if (i >= 0) {
                s.q.removeAt(i)
                s.wr--
            }
            kept[s.q[p.i]] = p.kept
            s.i = p.i - 1
            s.ri = p.ri
            fsk = p.fsk
            store.mapSet(LK, s.place, p.place)
            next(-1)
        }
        return true
    }
    fun setOrdered(v: Boolean) {
        set.ordered = v
        last = null
        set.save()
        store.set(LK, null)
        store.set(AGK, null)
        if (!v) store.set(OK, null)
    }
    fun resetProgress() {
        last = null
        store.dropProgress()
    }

    /* ---------------------------------------------------------------- study (deck.js) */
    /** a deck picked from the menu: studied, and in Reels Mode it's the reels feed from now on */
    fun go(n: Node) {
        if (set.reels) {
            reelsFeed.pick(n)
            feed.sync()
        }
        open(n)
    }

    private fun open(n: Node) {
        picker = null
        study = true
        store.set(RK, n.ps)
        begin(deck.notesFor(n), n.name, n.ps)
    }

    /** the home bar's Reels: back to the deck reviewed last (the one picked from the menu, or All decks after a change in the reels feed
     popup), the first time All decks */
    fun reelsGo() = open(recent() ?: deck.all)

    /** the reels feed popup closed with something changed: Reels goes on with every deck's cards the new feed lets through, the card that
     was up first if it's still in */
    fun reelsChanged() {
        val f = reelsFeed.predicate()
        if (f != null && deck.notes.none(f)) {
            dialog = Dlg("Nothing matches the reels feed.")
            return
        }
        store.set(RK, deck.all.ps)
        store.dropReelsPlace()
        if (!study) {
            /* changed from the Menu or the feed: Reels starts on it when it's next opened */
            S = null
            cur = null
            fin = null
            return
        }
        val s = S
        val c = cur
        val pin = if (s != null && c != null && f?.invoke(c.n) != false) Item(c.n, false, c.o, pin = true).also { it.song = c.item.song } else null
        begin(deck.notesFor(deck.all), deck.all.name, deck.all.ps, pin = pin)
    }

    /** the home bar's middle button: back to the last card reviewed, in the deck it was in */
    fun recent(): Node? = store.get(RK)?.let { deck.nodeOf(it) }
    fun resetTutorial() {
        store.set(SEEN, null)
        store.set(TOUR, null)
        tut = true
    } // the swipe demo and the app tour both show again

    /* ---- the app tour (ui/Tour.kt): the controls' bounds (root px), the part showing, the feed WebView's place in the root */
    val tourRects = androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>()
    var tour by mutableStateOf<String?>(null)
    var feedOrigin = androidx.compose.ui.geometry.Offset.Zero
    fun tourSeen(k: String) = store.obj(TOUR).optInt(k) == 1
    fun tourEnd() {
        val k = tour ?: return
        store.mapSet(TOUR, k, 1)
        tour = null
        if (k == "feed") feed.web.tourLock(false)
    }

    /** nothing else is open (a tour waits for a clear screen) */
    fun tourClear() = loaded &&
        !deck.empty &&
        !settingsOpen &&
        dialog == null &&
        updater.notes == null &&
        importTypes == null &&
        deckChange == null &&
        noteFor == null &&
        !importing &&
        !addDeck &&
        !creditsOpen &&
        picker == null &&
        !study &&
        !feed.storyOpen &&
        !feed.profileOpen &&
        !feed.searchOpen &&
        !reelsFeed.open &&
        !searchPicks.open &&
        !tutorial &&
        reels.sheet == null &&
        !progressOpen &&
        !busy

    /** an MCQ's verdict from the option tapped (null: none tapped) */
    private var mcqOk: Boolean? = null
    init {
        web.onTap = {
            clozeTapAt = SystemClock.uptimeMillis()
            if (stage == 0) advance()
        }
        web.onPick = { ok ->
            if (cur?.n?.mcq == true && stage == 0) {
                mcqOk = ok
                advance(true)
            }
        }
    }

    /** the reels feed for this session (Reels Mode, one set), only when the deck opened has cards it lets through: a deck or subject outside
     it plays in full instead of looking finished. rfName: its name (the Progress popup) */
    var rf: ((Note) -> Boolean)? = null
        private set
    val rfName: String? get() = rf?.let { reelsFeed.name() }

    /* the next card's fields, read on another thread while this one is up, so next() needn't wait on the database on the main thread */
    private val pre = Executors.newSingleThreadExecutor()
    private val ahead = java.util.concurrent.ConcurrentHashMap<Note, String>() // by identity (Note has no equals)
    private fun jsonOf(n: Note) = ahead.remove(n) ?: DeckStore.noteJson(ctx, n)
    private fun readAhead() {
        val s = S ?: return
        val n = s.q.getOrNull(s.i + 1)?.n ?: return
        if (ahead.size > 8) ahead.clear() // left over from cards that were skipped
        if (!ahead.containsKey(n)) pre.execute { if (S === s) ahead.putIfAbsent(n, DeckStore.noteJson(ctx, n)) }
    }
    private var fsk = 0 // cards the reels feed skipped this session (the end card says so)
    fun begin(notes: List<Note>, name: String, key: String, resume: Boolean = true, pin: Item? = null) {
        rf = reelsFeed.predicate()?.takeIf { f -> notes.any(f) }
        fsk = 0
        ahead.clear()
        past.clear()
        kept.clear()
        /* Reels Mode keeps one place, not one per deck */
        val place = if (set.reels) REELAT else key
        if (set.reels) store.reelsPlace("$key ${reelsFeed.signature()}", key)
        val first = pin ?: if (resume) pinOf(place, notes) else null
        val sv = if (resume) lastOf(place) else null
        val p = if (set.ordered) {
            Order.planOrdered(notes, sv)
        } else {
            val seed = if (resume) store.obj(OK).optString(place, "").ifEmpty { null } else null
            Order.planPass(notes, seed, sv, last).also { if (it.seed != seed) store.mapSet(OK, place, it.seed) }
        }
        val s = Session(notes, name, key, place, p.q.map { Item(it, false) }.toMutableList(), p.start - 1, p.start, p.first)
        S = s
        if (resume) {
            /* the saved card again: its song too (read before next() writes the place afresh) */
            s.q.getOrNull(p.start)?.takeIf { sv != null && it.n.id == sv.first && p.first == sv.second }?.let { x ->
                x.song = store.obj(LK).optJSONObject(place)?.optString("s")?.ifEmpty { null }
            }
            val ag = store.obj(AGK).optJSONArray(place)
            if (ag != null && ag.length() > 0) {
                val by = notes.associateBy { it.id }
                for (i in 0 until ag.length()) {
                    val a = ag.optJSONArray(i) ?: continue
                    val n = by[a.optLong(0)] ?: continue
                    val o = a.optInt(1)
                    if (o in n.ords) s.q.add(minOf(s.q.size, p.start + a.optInt(2)), Item(n, true, o))
                }
            }
        } else {
            store.mapSet(AGK, place, null)
        }
        if (first != null) {
            s.q.add(minOf(s.q.size, p.start), first)
            savePin(place, first.n.id, first.o, first.song)
        }
        fin = null
        progressOpen = false
        next()
        showT()
    }

    /** the next card. d: where it comes from in Scroll up, 1 = below, -1 = above */
    fun next(d: Int = 1) {
        val s = S ?: return
        /* the next card that isn't hidden (a post's menu › Hide) */
        var it: Item
        var o: Int
        while (true) {
            s.i++
            if (s.i >= s.q.size) return finish()
            it = s.q[s.i]
            o = kept[it]?.o ?: if (it.rq || it.pin) it.o else s.first ?: it.n.ords[(Math.random() * it.n.ords.size).toInt()]
            if (!it.rq && !it.pin) s.first = null
            if (feed.isHidden(it.n.id, o)) continue
            if (!it.pin && rf?.invoke(it.n) == false) {
                if (!it.rq) fsk++
                continue
            } // Reels Mode with a reels feed set: only what it lets through
            break
        }
        val n = it.n
        val c = Cur(it, n, o, it.rq, jsonOf(n))
        cur = c
        val k = kept.remove(it) // a card gone back to, or one gone back from: the side it was left on
        stage = k?.stage ?: 0
        mcqOk = k?.mcqOk
        if (!it.rq && !it.pin) {
            s.ri = s.i
            remember()
        }
        saveAgain()
        web.seqLeft = 0
        val m = set.rev
        val anim = m != "none" && !rm()
        if (anim) prepEnter(m, d)
        web.forget() // a card drawn afresh (a missed one again) mustn't pick up its last pick or wiring
        web.show(c.json, o, stage, set.flip, k?.mcq) {
            if (cur === c) {
                if (anim) runEnter(m, d) else scope.launch { pose() }
            }
        }
        reels.onCard()
        /* gone back to a card missed with Repost or Like: the button is still on. not for an MCQ with a wrong pick, which shows that itself */
        reels.marked = k?.marked == true && !(n.mcq && k.mcqOk == false)
        readAhead()
    }

    private fun finish() {
        val s = S ?: return
        ghost = null
        leaving = false
        s.q.lastOrNull()?.let { last = it.n }
        store.mapSet(AGK, s.place, null)
        cur = null
        autoOn = false
        stage = 0
        store.mapSet(LK, s.place, null)
        if (!set.ordered) store.mapSet(OK, s.place, Order.planPass(s.notes, null, null, last).seed)
        progressOpen = false
        fin = Fin(s.name, s.q.count { !it.rq && !it.pin } - fsk, s.wr, fsk)
        web.clear()
        scope.launch { pose() }
        reels.onCard()
    }
    fun redo() {
        val s = S ?: return
        begin(s.notes, s.name, s.key, false)
    }
    fun home() {
        study = false
        autoOn = false
        reels.sheet = null
        reels.onCard()
        heatTick++
    }

    private fun showT() {
        if (!tut) return
        tut = false
        store.set(SEEN, "1")
        tutorial = true
    }

    /* ---------------------------------------------------------------- going forward (review.js) */
    /** question side: reveal (or the next sequential cloze step; whole: straight to the answer). answer side: ok false = missed it (requeued) */
    fun advance(sw: Boolean = false, ok0: Boolean = true, whole: Boolean = false) {
        val c = cur ?: return
        if (leaving) return
        /* an MCQ: the picked option decides (a wrong pick comes back later; swiping down or Repost still means missed). a swipe on the
           question reveals the answer like any card */
        val reelMcq = stage == 1 && c.n.mcq && set.reels // Reels Mode: an MCQ's verdict is already decided (the pick, or right without one)
        val marked = set.reels && reels.marked // Repost or Like is on: missed, whatever else says
        val ok = if (marked) {
            false
        } else if (reelMcq) {
            mcqOk ?: true
        } else if (stage == 1 && ok0 && c.n.mcq && mcqOk != null) {
            mcqOk!!
        } else {
            ok0
        }
        if (stage == 1) {
            verdict(c, ok)
            return if (set.flip) leave(if (ok || reelMcq || marked) -1 else 1, ok) else next() // Reels Mode: an MCQ's answer always scrolls up
        }
        if (!sw && !whole && web.seqLeft > web.seqN) {
            web.step()
            return
        }
        stage = 1
        store.actBump()
        heatTick++
        if (!set.flip) {
            val fade = sw && !rm()
            web.show(c.json, c.o, 1, false) {
                if (cur === c) {
                    scope.launch {
                        pose(if (fade) 0f else 1f)
                        if (fade) alpha.animateTo(1f, tween(260, easing = EASE_OUTISH))
                    }
                }
            }
            return
        }
        web.answer(rm())
    }
    fun wrong() {
        if (cur == null) return
        if (stage == 0) return advance(true)
        if (set.flip) advance(true, false) else fly(-1)
    }

    /** Tinder: the card flies off to side d, then the direction is the verdict on the answer side */
    fun fly(d: Int, dy: Float = 0f) {
        if (leaving || cur == null) return
        if (rm()) return advance(true, d > 0)
        leaving = true
        if (stage == 1) web.glow(d.toFloat())
        scope.launch {
            val t = tween<Float>(250, easing = EASE_IN)
            launch { tx.animateTo(d * screenW, t) }
            launch { ty.animateTo(dy * .2f, t) }
            launch { rot.animateTo(d * 20f, t) }
            launch { alpha.animateTo(0f, t) }
            delay(230)
            leaving = false
            advance(true, d > 0)
        }
    }

    /** Flip: leaving an answer moves the card up (knew it, d = -1) or down (missed it, d = 1; in Reels Mode, down is going back). Scroll
     up: a picture of the old card rides off while the next one comes in from the other side; otherwise the card slides away, then the
     next one is drawn. then: what draws it */
    fun leave(d: Int, ok: Boolean = d < 0, then: () -> Unit = { next(-d) }) {
        if (leaving) return
        if (dragOff * d < 0) dragOff = 0f // dragged one way but leaving the other (a Reels MCQ): no hand-off from the drag
        if (rm()) return then()
        if (!set.reels) web.glow(if (ok) 1f else -1f)
        leaving = true
        if (set.rev == "up") {
            val go = { pic: Bitmap?, top: Float ->
                if (pic != null) {
                    val g = Ghost(pic.asImageBitmap(), d, top)
                    ghost = g
                    slide(g, stageH - kotlin.math.abs(dragOff))
                }
                then()
                scope.launch {
                    delay(450)
                    leaving = false
                }
            }
            val pre = preShot
            preShot = null
            /* dragged (Reels): the picture taken as the drag began, placed where the drag left the card — it moves on at once */
            if (pre != null && dragOff != 0f) {
                go(pre, dragOff)
                return
            }
            capture { bmp ->
                /* a picture taken now (after a drag, if the early one is missing): the card shifted by the drag, with empty stage where it
                   moved from. that strip would cover the next card coming in, so only the card's part is kept */
                val off = dragOff.roundToInt().coerceIn(-(bmp?.height ?: 1) + 1, (bmp?.height ?: 1) - 1)
                val pic = if (bmp == null || off == 0) {
                    bmp
                } else if (off < 0) {
                    Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height + off)
                } else {
                    Bitmap.createBitmap(bmp, 0, off, bmp.width, bmp.height - off)
                }
                go(pic, if (off > 0) off.toFloat() else 0f)
            }
            return
        }
        scope.launch {
            val t = tween<Float>(250, easing = EASE_IN)
            launch { ty.animateTo(d * screenH * .6f, t) }
            launch { alpha.animateTo(0f, t) }
            delay(230)
            leaving = false
            then()
        }
    }

    /** Reels' ⋯ › Hide: the card on show goes on the hidden list (like a feed post's Hide) and the reel moves on, nothing counted */
    fun hideCur() {
        val c = cur ?: return
        if (leaving) return
        val f = runCatching { org.json.JSONArray(c.json).getJSONArray(4).optString(0) }.getOrDefault("")
        val text = f.replace(Regex("<ol class=\"mcq\"[\\s\\S]*?</ol>"), "").replace(Regex("\\{\\{c\\d+::([\\s\\S]*?)(::[\\s\\S]*?)?\\}\\}"), "$1")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ").replace(Regex("<[^>]*>"), "").replace("&nbsp;", " ").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim().take(160)
        feed.hide(c.n.id, c.o, text, deck.paths.getOrElse(c.n.p) { "" }.split(" › ").joinToString(" · "))
        leave(-1, true)
    }

    /** Reels' ⋯ › Block: the card's account is blocked (its subjects hidden) and the reel moves on, nothing counted */
    fun blockCur() {
        val c = cur ?: return
        if (leaving) return
        feed.blockNote(c.n)
        leave(-1, true)
    }
    fun repost(after: () -> Unit) {
        if (cur == null || leaving) return
        scope.launch {
            delay(if (rm()) 0 else 420)
            val c = cur
            if (c != null && !leaving && !set.missswipe) {
                reels.marked = true // the card stays: it's counted missed when it's swiped on
            } else if (c != null && !leaving) {
                if (stage == 0) {
                    store.actBump()
                    heatTick++
                }
                reels.marked = true
                verdict(c, false)
                leave(-1, false)
            }
            after()
        }
    }

    private fun capture(then: (Bitmap?) -> Unit) {
        val w = activity?.window
        val r = stageRect
        if (w == null || r.width < 1 || r.height < 1) return then(null)
        val b = Bitmap.createBitmap(r.width.roundToInt(), r.height.roundToInt(), Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(
                w,
                Rect(r.left.roundToInt(), r.top.roundToInt(), r.left.roundToInt() + b.width, r.top.roundToInt() + b.height),
                b,
                { res -> then(if (res == PixelCopy.SUCCESS) b else null) },
                main
            )
        } catch (e: Exception) {
            then(null)
        }
    }

    /** snaps the card back to rest (alpha a) */
    suspend fun pose(a: Float = 1f) {
        tx.snapTo(0f)
        ty.snapTo(0f)
        rot.snapTo(0f)
        scale.snapTo(1f)
        alpha.snapTo(a)
        oy.snapTo(0f)
    }

    private var enterJob: Job? = null
    /** New Card Reveal, before the card is drawn: the start of the animation */
    /** Reels: how far the card was dragged when it was let go (px). the old card's picture carries on from there and the new one starts
     right behind it, so both travel stageH - |dragOff| together with no gap */
    var dragOff = 0f
    private var travel = 0f
    private fun prepEnter(m: String, d: Int) {
        enterJob?.cancel()
        travel = stageH - kotlin.math.abs(dragOff)
        dragOff = 0f
        val tr = travel
        enterJob = scope.launch {
            tx.snapTo(0f)
            rot.snapTo(0f)
            if (m == "up") {
                ty.snapTo(d * tr)
                oy.snapTo(d * tr)
                alpha.snapTo(0f)
                scale.snapTo(1f)
            } // unseen until the new card is drawn (it still shows the last one)
            else {
                ty.snapTo(0f)
                oy.snapTo(0f)
                scale.snapTo(.8f)
                alpha.snapTo(0f)
            }
        }
    }
    /** …and once it's on screen. pop: from 80% and transparent, overshooting to 101%. up: rises from below, overshooting 4dp */
    /** Reels: a picture of the card at rest, taken as a drag begins, so letting go needn't wait for one */
    var preShot: Bitmap? = null
    fun preCapture() {
        preShot = null
        capture { preShot = it }
    }

    /** the leaving card's picture moves off as soon as it exists (h px, overshooting 4dp); the new card joins it once drawn */
    private fun slide(g: Ghost, h: Float) {
        val k = 4 * density
        scope.launch {
            g.y.animateTo(
                g.d * h,
                keyframes {
                    durationMillis = 450
                    0f at 0 using EASE_OUTISH
                    g.d * (h + k) at 315 using EASE_IN_OUT
                    g.d * h at 450
                }
            )
            if (ghost === g) ghost = null
        }
    }
    private fun runEnter(m: String, d: Int) {
        enterJob?.cancel()
        enterJob = scope.launch {
            val g = ghost
            if (m == "up" && g != null && g.y.isRunning) {
                /* the new card rides right behind the leaving one, wherever that has got to */
                alpha.snapTo(1f)
                val hImg = g.img.height.toFloat()
                androidx.compose.runtime.snapshotFlow { g.y.value }.collect { v ->
                    val p = if (g.d < 0) g.top + v + hImg else g.top + v - stageH
                    ty.snapTo(p)
                    oy.snapTo(p)
                    if (!g.y.isRunning) {
                        ty.snapTo(0f)
                        oy.snapTo(0f)
                        enterJob?.cancel()
                    }
                }
                return@launch
            }
            if (m == "up") {
                alpha.snapTo(1f)
                val h = travel
                val k = 4 * density
                val kf = keyframes<Float> {
                    durationMillis = 450
                    d * h at 0 using EASE_OUTISH
                    -d * k at 315 using EASE_IN_OUT
                    0f at 450
                }
                launch { oy.animateTo(0f, kf) }
                ty.animateTo(0f, kf)
            } else {
                launch {
                    alpha.animateTo(
                        1f,
                        keyframes {
                            durationMillis = 380
                            0f at 0 using EASE_OUTISH
                            1f at 247 using EASE_IN_OUT
                            1f at 380
                        }
                    )
                }
                scale.animateTo(
                    1f,
                    keyframes {
                        durationMillis = 380
                        .8f at 0 using EASE_OUTISH
                        1.01f at 247 using EASE_IN_OUT
                        1f at 380
                    }
                )
            }
        }
    }

    /* ---------------------------------------------------------------- progress backup: every medslave:* key as JSON {app, v, exported, data}.
       backups made by ReelSlave (app 'reelslave', reelslave:* keys) still import */
    fun exportProgress() {
        val d = JSONObject()
        store.keys().forEach { d.put(it, store.get(it)) }
        val j = JSONObject().put("app", "medslave").put("v", 1).put("exported", Instant.now().toString()).put("data", d)
        saveFile("medslave-progress-${LocalDate.now()}.json", "application/json", j.toString(1).toByteArray())
    }
    fun importProgress() = openFile(arrayOf("application/json", "text/plain", "*/*")) { uri ->
        val j = runCatching { JSONObject(ctx.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }) }.getOrNull()
            ?: return@openFile run { dialog = Dlg("That file isn't valid JSON.") }
        val d = if (j.optString("app") in setOf("medslave", "reelslave")) j.optJSONObject("data") else null
        val m = d?.keys()?.asSequence()?.associate { it.replaceFirst(Regex("^reelslave:"), "medslave:") to d.opt(it) }
        if (m == null || m.any { (k, v) -> !k.startsWith("medslave:") || v !is String }) return@openFile run { dialog = Dlg("That isn't a medslave progress file.") }
        val ex = j.optString("exported", "").take(10)
        dialog = Dlg("Replace all progress on this device with this file" + (if (ex.isNotEmpty()) " (exported $ex)" else "") + "?", "Replace", cancel = true) {
            store.replaceAll(m.mapValues { it.value as String })
            deck.parts.singleOrNull()?.let { store.prefixProgress(it.id) } // a backup from before several decks: fitted to the one deck
            set.load()
            shelf.load()
            reelsFeed.load()
            last = null
            S = null
            cur = null
            fin = null
            ahead.clear()
            settingsOpen = false
            study = false
            heatTick++
            initWeb(deck.paths)
            clozeOpts()
            feed.show() // the feed's heatmap post shows the imported activity
        }
    }

    /* ---------------------------------------------------------------- deck import / delete (Settings › Decks): any number of decks */
    var addDeck by mutableStateOf(false) // the Add a deck window (a link or a file)
    fun deckPick() {
        if (!busy) addDeck = true
    }
    fun deckFile() {
        if (!busy) openFile(arrayOf("*/*")) { importUri(it) }
    }

    /** a deck from a link: downloaded, then the same as a file */
    fun importUrl(link: String) {
        if (!loaded) {
            pendingLink = link
            return
        }
        if (busy) return
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(link.trim())) {
            dialog = Dlg("That isn’t a link. Paste a link starting with https://")
            return
        }
        busy = true
        dkMsg = "Downloading…"
        impStep = "Downloading…"
        impPct = null
        val imp = Importer(ctx) { m, p ->
            post {
                if (importer != null) {
                    dkMsg = m + (p?.let { " · ${it.roundToInt()}%" } ?: "")
                    impStep = m
                    if (p != null) impPct = p
                }
            }
        }
        importer = imp
        io.execute {
            try {
                imp.fetch(link)
                val t = imp.scan(null)
                post {
                    if (importer === imp) {
                        dkMsg = "Choose the fields"
                        settingsOpen = false
                        importTypes = t
                    }
                }
            } catch (e: Throwable) {
                post { importFail(imp, if (e is java.io.IOException && e !is java.io.FileNotFoundException) ImportError("Couldn’t download that link (${e.message ?: "no connection"}).") else e) }
            }
        }
    }
    fun importUri(uri: Uri) {
        if (!loaded) {
            pending = uri
            return
        }
        if (busy) return
        busy = true
        dkMsg = "Reading note types…"
        impStep = "Opening the package…"
        impPct = null
        val imp = Importer(ctx) { m, p ->
            post {
                if (importer != null) {
                    dkMsg = m + (p?.let { " · ${it.roundToInt()}%" } ?: "")
                    impStep = m
                    if (p != null) impPct = p
                }
            }
        }
        importer = imp
        io.execute {
            try {
                val t = imp.scan(uri)
                post {
                    if (importer === imp) {
                        dkMsg = "Choose the fields"
                        settingsOpen = false
                        importTypes = t
                    }
                }
            } catch (e: Throwable) {
                post { importFail(imp, e) }
            }
        }
    }
    fun importGo(map: Map<String, Choice>) {
        val imp = importer ?: return
        importTypes = null
        dkMsg = "Importing…"
        impStep = "Reading cards…"
        impPct = 8f
        io.execute {
            try {
                val c = imp.build(map, DeckStore.dirs(ctx))
                if (c != null && !c.none) {
                    post { if (importer === imp) deckChange = c }
                    return@execute
                }
                imp.close()
                post {
                    if (importer === imp && c != null) {
                        importer = null
                        busy = false
                        dkMsg = ""
                        dialog = Dlg("“${c.name}” is already up to date.")
                    } else if (importer === imp) {
                        importer = null
                        busy = false
                        last = null
                        dkMsg = "Imported"
                        loadDeck()
                    }
                }
            } catch (e: Throwable) {
                post { importFail(imp, e) }
            }
        }
    }

    /** the changes confirmed: the deck is replaced and its progress starts again */
    fun updateGo() {
        val imp = importer ?: return
        val c = deckChange ?: return
        deckChange = null
        importer = null // nothing left to cancel
        dkMsg = "Updating…"
        io.execute {
            val err = runCatching { imp.apply(c) }.exceptionOrNull()
            imp.close()
            if (err != null) {
                post {
                    busy = false
                    dkMsg = ""
                    dialog = Dlg("Update failed: ${err.message ?: err}")
                }
            } else {
                reloadWithout(c.id) { dkMsg = "Updated" }
            }
        }
    }

    /** on the io thread, after a deck was deleted or replaced: its progress and the session are dropped and the decks loaded again */
    private fun reloadWithout(id: String, then: () -> Unit = {}) {
        val d = DeckStore.load(ctx)
        post {
            store.dropProgressOf("$id/")
            last = null
            S = null
            cur = null
            fin = null
            ahead.clear()
            study = false
            busy = false
            dkMsg = ""
            deck = d
            initWeb(d.paths)
            clozeOpts()
            then()
        }
    }
    fun importCancel() {
        val imp = importer ?: return
        deckChange = null
        imp.cancelled = true
        importer = null
        importTypes = null
        busy = false
        dkMsg = ""
        io.execute { imp.close() }
    }
    private fun importFail(imp: Importer, e: Throwable) {
        io.execute { imp.close() }
        if (importer !== imp) return
        importer = null
        importTypes = null
        deckChange = null
        busy = false
        dkMsg = ""
        if (e is InterruptedException) return
        val m = when (e) {
            is ImportError -> e.message
            is OutOfMemoryError -> "the importer stopped (the deck may be too big for this device)"
            is android.database.sqlite.SQLiteFullException -> "Not enough storage space on this device for this deck."
            else -> e.message ?: e.toString()
        }
        dialog = Dlg("Import failed: $m")
    }

    /** id: the deck's folder (a DeckPart's, or one on Deck.broken) */
    fun deleteDeck(id: String, name: String) {
        if (busy) return
        dialog = Dlg("Delete “$name”" + " from this device? Your place and card order in it are cleared too. Your activity history stays.", "Delete", cancel = true, danger = true) {
            busy = true
            io.execute {
                DeckStore.delete(ctx, id)
                reloadWithout(id)
            }
        }
    }
}
