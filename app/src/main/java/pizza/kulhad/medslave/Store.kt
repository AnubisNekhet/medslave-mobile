package pizza.kulhad.medslave

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/* Progress and settings, kept in the app's SharedPreferences: one JSON value per key, the same shapes the web version kept in
   localStorage (so ReelSlave progress backups still import). The deck itself is in the app's files (Deck.kt). */
const val LK = "medslave:last" // resume point per deck {key: {n, o}}
const val OK = "medslave:order" // seed per deck
const val AGK = "medslave:again" // missed cards still to come back per deck [[id, o, k], …]
const val SK = "medslave:settings"
const val AK = "medslave:activity" // answers revealed per day {yyyy-mm-dd: n}
const val SEEN = "medslave:seen"
const val TOUR = "medslave:tour" // the app tour's parts seen {"menu": 1, "feed": 1} (ui/Tour.kt)
const val HIDDEN = "medslave:hidden" // hidden cards [[note id, ordinal, text, deck path], …] (a post's menu › Hide)
const val HIDSUB = "medslave:hiddenSubjects" // hidden subjects [[subject name, the handle blocked for it], …] (Block on an account)
const val FILTERS = "medslave:filters" // the old feed filters, turned into reels feed presets when found (ReelsFeed.load)
const val FOLLOWING = "medslave:following" // the accounts followed (their handles; a profile's Follow button)
const val FACTIVE = "medslave:filter" // the old feed filter that was on
const val REELFEED = "medslave:reelsfeed" // the reels feed {preset: following or a saved preset's id, or none (custom), d: {deck key: 1 on, 2 excluded}, t: {tag: …}}
const val REELPRE = "medslave:reelpresets" // presets saved from the reels feed [{id, name, d, t}] (its +)
const val REELPIN = "medslave:reelpins" // the reels feed popup's pinned rows ["d\n<deck key>" | "t\n<tag key>"]
const val REELAT = "0/reels" // Reels Mode's one saved place: its key in LK, OK and AGK (no deck's id is 0, so no deck's progress takes it along)
const val REELSIG = "0/reels:sig" // in OK: what that place belongs to (the deck and the reels feed)
const val SAVED = "medslave:saved" // saved cards [[note id, ordinal], …] (the feed's save button)
const val PLAYLISTS = "medslave:playlists" // the user's playlists [{name, songs: [[title, artist, preview, art]]}]
const val VK = "app:version" // the version that last ran (release notes after an update); not medslave:*, so backups neither carry nor wipe it
const val NOTEK = "medslave:notes" // the person's own notes {note id: text} (a ⋯ menu's Add note); a deck update keeps them
const val RK = "medslave:recent" // the deck reviewed last (its path), for the home bar's resume button

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("medslave", Context.MODE_PRIVATE)

    /** no medslave data at all yet: the first card opened shows the tutorial */
    val firstVisit = keys().isEmpty()

    fun get(k: String): String? = p.getString(k, null)
    fun set(k: String, v: String?) {
        p.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply()
    }
    fun keys(): List<String> = p.all.keys.filter { it.startsWith("medslave:") }
    fun obj(k: String): JSONObject = try {
        JSONObject(get(k) ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }
    fun mapSet(k: String, key: String, v: Any?) {
        val m = obj(k)
        if (v == null) m.remove(key) else m.put(key, v)
        set(k, m.toString())
    }

    /** progress import: every medslave:* key replaced by the file's */
    fun replaceAll(data: Map<String, String>) {
        val e = p.edit()
        keys().forEach { e.remove(it) }
        data.forEach { (k, v) -> e.putString(k, v) }
        e.commit()
    }

    /** the one deck from before there could be several moved into folder id: its saved places, orders, missed cards and recent deck
     get the id in front of their keys, like every deck's now ("<id>/Anatomy"; All decks is "<id>/" then a star) */
    fun prefixProgress(id: String) {
        val mine = Regex("^\\d+/") // already a deck's key
        listOf(LK, OK, AGK).forEach { k ->
            val o = obj(k)
            val n = JSONObject()
            o.keys().forEach { n.put(if (mine.containsMatchIn(it)) it else "$id/$it", o.get(it)) }
            if (o.length() > 0) set(k, n.toString())
        }
        get(RK)?.let { if (!mine.containsMatchIn(it)) set(RK, "$id/$it") }
    }

    /** Reels Mode keeps one place, for what's playing now (sig: the deck and the reels feed): when that changes, the old one is forgotten.
     the first time, it takes over the deck's own saved place (from), saved before there was one place */
    fun reelsPlace(sig: String, from: String) {
        val was = obj(OK).optString(REELSIG)
        if (was == sig) return
        listOf(LK, OK, AGK).forEach { k -> mapSet(k, REELAT, if (was.isEmpty()) obj(k).opt(from) else null) }
        mapSet(OK, REELSIG, sig)
    }

    /** the reels feed was changed: Reels' place, order and missed cards go, even if the picks are put back before Reels is next opened */
    fun dropReelsPlace() {
        listOf(LK, OK, AGK).forEach { k -> mapSet(k, REELAT, null) }
        mapSet(OK, REELSIG, "-") // matches no signature, and isn't empty (which would adopt a deck's old place)
    }

    /** one deck's saved places, orders and missed cards (keys starting with pre) go */
    fun dropProgressOf(pre: String) {
        listOf(LK, OK, AGK).forEach { k ->
            val o = obj(k)
            o.keys().asSequence().toList().filter { it.startsWith(pre) }.forEach { o.remove(it) }
            set(k, o.toString())
        }
        if (get(RK)?.startsWith(pre) == true) set(RK, null)
    }
    fun dropProgress() {
        val e = p.edit()
        e.remove(LK)
        e.remove(OK)
        e.remove(AGK)
        e.remove(RK)
        e.apply()
    }

    fun actMap(): Map<String, Int> {
        val o = obj(AK)
        return o.keys().asSequence().associateWith { o.optInt(it) }
    }
    fun actBump(by: Int = 1) {
        val k = LocalDate.now().toString()
        val m = obj(AK)
        m.put(k, maxOf(0, m.optInt(k) + by))
        set(AK, m.toString())
    }
}

val THEMES = listOf("default", "you", "amoled", "ctp", "tokyo", "nord", "dracula") // you: Material You (Android 12+)

/* settings, as JSON under medslave:settings */
/** Autoscroll's waits, in seconds: the sliders' ends and step */
val SCROLLS = 2f..10f
const val SCROLLSTEP = .5f

class Settings(private val st: Store) {
    var ordered by mutableStateOf(false)
    var style by mutableStateOf("tinder") // tinder | flip (older saves: doom)
    var reveal by mutableStateOf("pop") // none | pop | up
    var theme by mutableStateOf("default")
    var accent by mutableStateOf(-1) // the accent: an index into the theme's accents(); -1 = the theme's blue, the default (Settings › Appearance)
    var redlike by mutableStateOf(true) // likes in Instagram red instead of the accent, on by default (Settings › Reels; stored as likered)
    var likemiss by mutableStateOf(false) // Reels Mode: Like is the "missed it" button and Repost is hidden (Settings › Reviewing); off: Repost
    var missswipe by mutableStateOf(true) // Reels Mode: Repost or Like swipes on by itself (Settings › Reviewing › Swipe after answering wrong); off: the card stays, marked
    var fakeload by mutableStateOf(true) // pretend-online waits: post placeholders, comment and refresh delays (Settings › Reels)
    var mode by mutableStateOf("auto") // light or dark: auto (the phone's) | light | dark (Settings › Appearance › Mode)
    var reels by mutableStateOf(true) // on for a first visit
    var feedreels by mutableStateOf(false) // the feed's posts and stories follow the reels feed, off by default (Settings › Reels)
    var source by mutableStateOf(false)
    var goff by mutableStateOf(setOf<String>()) // music genres switched off
    var muted by mutableStateOf(false) // reel music muted (the note button)
    var music by mutableStateOf(true) // Reels Mode: songs on reels, posts and stories; off: no music anywhere and no music button (Settings › Reels › Music)
    var nocom by mutableStateOf(false) // Reels Mode: hide comments (Settings › Reels)
    var gifs by mutableStateOf(true) // GIFs among the comments in the comment sheet (Settings › Reels › GIFs in comments)
    var tags by mutableStateOf(false) // show a card's tags at its bottom (Settings › Reviewing)
    var hidex by mutableStateOf(true) // an MCQ's explanation on the back of its answer card, on by default (Settings › Reviewing; stored as exback)
    var volkeys by mutableStateOf(false) // the volume keys answer cards (Settings › Reviewing)
    var clozebtn by mutableStateOf(false) // sequential clozes step by a button, not a tap on the cloze (Settings › Reviewing)
    var avatar by mutableStateOf("waves") // Reels Mode's account avatars: waves | solid (Settings › Appearance › Profile style)
    var autoupdate by mutableStateOf(false) // a newer release downloads and installs by itself, off by default (Settings › Progress, Updates & Help; stored as autoinstall)
    var sysinstall by mutableStateOf(false) // updates open in Android's own install screen, not an install session (Settings › Progress, Updates & Help)
    var autoscroll by mutableStateOf(false) // Reels Mode: the bot button under Save, which moves through the reels by itself (Settings › Reels › Autoscroll)
    var scrollq by mutableStateOf(6f) // …seconds it waits on a question (SCROLLS)
    var scrolla by mutableStateOf(4f) // …and on an answer

    init {
        load()
    }
    fun load() {
        val o = st.obj(SK)
        ordered = o.optBoolean("ordered", false)
        style = o.optString("style", "tinder")
        reveal = o.optString("reveal", "pop")
        theme = o.optString("theme", "default").let { if (it in THEMES) it else "default" }
        accent = o.optInt("accent", -1)
        redlike = o.optBoolean("likered", true)
        likemiss = o.optBoolean("likemiss", false)
        missswipe = o.optBoolean("missswipe", true)
        fakeload = o.optBoolean("fakeload", true)
        mode = o.optString("mode", "auto").let { if (it in listOf("auto", "light", "dark")) it else "auto" }
        reels = o.optBoolean("reels", true)
        feedreels = o.optBoolean("feedreels", false)
        source = o.optBoolean("source", false)
        nocom = o.optBoolean("nocom", false)
        gifs = o.optBoolean("gifs", true)
        tags = o.optBoolean("tags", false)
        volkeys = o.optBoolean("volkeys", false)
        hidex = o.optBoolean("exback", true)
        clozebtn = o.optBoolean("clozebtn", false)
        avatar = o.optString("avatar", "waves").let { if (it == "solid") it else "waves" }
        autoupdate = o.optBoolean("autoinstall", false) // not "autoupdate": every save wrote that one, with the old default (on)
        sysinstall = o.optBoolean("sysinstall", false)
        autoscroll = o.optBoolean("autoscroll", false)
        scrollq = o.optDouble("scrollq", 6.0).toFloat().coerceIn(SCROLLS)
        scrolla = o.optDouble("scrolla", 4.0).toFloat().coerceIn(SCROLLS)
        muted = o.optBoolean("muted", false)
        music = o.optBoolean("music", true)
        goff = o.optJSONArray("goff")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet()
    }
    fun save() {
        st.set(
            SK,
            JSONObject().put("ordered", ordered).put("style", style).put("reveal", reveal).put("theme", theme).put("mode", mode).put("fakeload", fakeload).put("likered", redlike).put("likemiss", likemiss).put("missswipe", missswipe).put("accent", accent)
                .put("reels", reels).put("feedreels", feedreels).put("source", source).put("nocom", nocom).put("gifs", gifs).put("tags", tags).put("volkeys", volkeys).put("exback", hidex).put("clozebtn", clozebtn).put("avatar", avatar).put("autoinstall", autoupdate).put("sysinstall", sysinstall)
                .put("autoscroll", autoscroll).put("scrollq", scrollq.toDouble()).put("scrolla", scrolla.toDouble()).put("muted", muted).put("music", music).put("goff", JSONArray(goff.toList())).toString()
        )
    }

    /** Reels Mode forces Flip + Scroll up */
    val flip get() = reels || style == "flip" || style == "doom"
    val rev get() = if (reels) "up" else reveal
}
