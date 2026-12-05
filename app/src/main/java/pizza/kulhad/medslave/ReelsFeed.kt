package pizza.kulhad.medslave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/* Picking cards by decks and tags (the popup in ui/ReelsFeedPanel.kt): the reels feed (a long press on Home) and the search view's
   filter (its tag button). Custom (the default) is the decks and tags picked there, three ways each; a preset is Following or a
   combination saved from the popup's Presets tab. Changing any switch under a preset turns it into Custom, starting from what the preset showed.
   Deck keys are "<deck id>" or "<deck id>/<path>", tag keys the tag's full name in lowercase; each pick is ON or OFF (excluded). */

private fun picksIn(j: JSONObject, k: String): Map<String, Int> = j.optJSONObject(k)?.let { m -> m.keys().asSequence().associateWith { m.optInt(it) } }.orEmpty()

/** what both popups share: the saved presets and the pinned rows */
class PickShelf(private val rs: Rs) {
    /** a custom combination saved under a name */
    class Preset(val id: String, val name: String, val decks: Map<String, Int>, val tags: Map<String, Int>)

    var saved by mutableStateOf(emptyList<Preset>())
        private set

    /** the popup rows pinned above their siblings ("d\n<deck key>" or "t\n<tag key>"; a long press) */
    var pins by mutableStateOf(emptySet<String>())
        private set

    init {
        load()
    }

    fun load() {
        pins = runCatching { JSONArray(rs.store.get(REELPIN) ?: "[]").let { a -> List(a.length()) { a.getString(it) }.toSet() } }.getOrDefault(emptySet())
        saved = runCatching {
            JSONArray(rs.store.get(REELPRE) ?: "[]").let { a ->
                List(a.length()) { a.getJSONObject(it).let { p -> Preset(p.getString("id"), p.optString("name"), picksIn(p, "d"), picksIn(p, "t")) } }
            }
        }.getOrDefault(emptyList())
        migrate()
    }

    fun pin(id: String) {
        pins = if (id in pins) pins - id else pins + id
        rs.store.set(REELPIN, JSONArray(pins.toList()).toString())
    }

    private fun save() {
        rs.store.set(REELPRE, JSONArray(saved.map { JSONObject().put("id", it.id).put("name", it.name).put("d", JSONObject(it.decks)).put("t", JSONObject(it.tags)) }).toString())
    }

    fun add(name: String, decks: Map<String, Int>, tags: Map<String, Int>): Preset {
        val p = Preset("p${System.currentTimeMillis()}", name.trim().ifEmpty { "Preset ${saved.size + 1}" }, decks, tags)
        saved = saved + p
        save()
        return p
    }

    /** whoever has it on keeps its picks, as custom ones */
    fun drop(id: String) {
        rs.reelsFeed.leaving(id)
        rs.searchPicks.leaving(id)
        saved = saved.filter { it.id != id }
        save()
    }

    /* the feed filters there used to be (also in an older backup) become presets, keeping their ids */
    private fun migrate() {
        val old = rs.store.get(FILTERS) ?: return
        val l = runCatching {
            JSONArray(old).let { a ->
                List(a.length()) {
                    a.getJSONObject(it).let { f ->
                        Preset(f.getString("id"), f.optString("name"), f.optJSONArray("decks")?.let { d -> List(d.length()) { i -> d.getString(i) } }.orEmpty().associateWith { Picks.ON }, emptyMap())
                    }
                }
            }
        }.getOrNull() ?: return
        saved = saved + l.filter { f -> saved.none { it.id == f.id } }
        save()
        rs.store.set(FILTERS, null)
        rs.store.set(FACTIVE, null)
    }
}

/** one set of picks: what's on in a popup */
abstract class Picks(protected val rs: Rs) {
    abstract val title: String
    var open by mutableStateOf(false)
        private set
    protected var preset by mutableStateOf<String?>(null) // FOLLOW_ID or a saved preset's id (null: custom)
    protected var ownDecks by mutableStateOf(emptyMap<String, Int>())
    protected var ownTags by mutableStateOf(emptyMap<String, Int>())

    /** the name of the deck picked from the menu, while the custom picks are still just what that pick made them */
    var picked by mutableStateOf<String?>(null)
        protected set
    private var before = ""

    private val own get() = rs.shelf.saved.find { it.id == preset }

    /** the preset in use (null: custom, also when the one it was has been deleted) */
    val using: String? get() = if (preset == FOLLOW_ID) preset else own?.id

    fun name(): String = when {
        using == FOLLOW_ID -> "Following"
        using != null -> own?.name ?: ""
        !any -> ALL
        else -> picked?.takeIf { decks.keys.any { k -> rs.deck.parts.any { it.id == k.substringBefore('/') } } || rs.deck.parts.isEmpty() } ?: "Custom"
    }

    /** the picks the switches show: the preset's, or the custom ones */
    val decks: Map<String, Int> get() = if (using == null) ownDecks else own?.decks.orEmpty()
    val tags: Map<String, Int> get() = if (using == null) ownTags else own?.tags.orEmpty()

    /** anything but an empty custom set */
    val any get() = using != null || ownDecks.isNotEmpty() || ownTags.isNotEmpty()

    /** a custom combination with something picked: the popup's + can save it */
    val canSave get() = using == null && any

    /** what's picked, whatever it's called: the same picks under another name are the same */
    fun signature(): String = if (using == FOLLOW_ID) FOLLOW_ID else "${decks.toSortedMap()}${tags.toSortedMap()}"

    /** something was changed */
    protected abstract fun changed()

    /** the popup closed (differs: not what it opened with) */
    protected open fun closed(differs: Boolean) {}

    /** the picks as they are, saved under a name and put on */
    fun add(name: String) = use(rs.shelf.add(name, decks, tags).id)

    fun leaving(id: String) {
        if (using != id) return
        ownDecks = decks
        ownTags = tags
        use(null)
    }

    fun use(id: String?) {
        preset = id
        if (id != null) picked = null
        changed()
    }

    /** the popup's Clear: custom, with nothing picked */
    fun reset() {
        picked = null
        preset = null
        ownDecks = emptyMap()
        ownTags = emptyMap()
        changed()
    }

    /** a switch changed (v: 0 lets the row go) */
    fun set(tag: Boolean, key: String, v: Int) {
        val d = decks
        val t = tags
        fun Map<String, Int>.with() = if (v == 0) this - key else this + (key to v)
        ownDecks = if (tag) d else d.with()
        ownTags = if (tag) t.with() else t
        preset = null
        picked = null
        changed()
    }

    fun show() {
        before = signature()
        open = true
    }

    fun close() {
        if (!open) return
        open = false
        closed(before != signature())
    }

    /* every note's deck key and every tag in use, kept per loaded deck: predicate() is asked often, on the main thread */
    private class Have(val deck: Deck) {
        val paths: List<String> by lazy { deck.notes.mapTo(HashSet()) { "${it.src}/${deck.paths[it.p]}" }.toList() }
        val tags: List<String> by lazy { TagIndex.of(deck).tags.flatMapTo(HashSet()) { it }.toList() }
    }

    @Volatile private var have: Have? = null
    private fun have(d: Deck) = have?.takeIf { it.deck === d } ?: Have(d).also { have = it }

    /** tag picks need every note's tags: read them ahead (off the main thread), so opening Reels needn't */
    fun warm() {
        if (tags.isNotEmpty()) runCatching { have(rs.deck).tags }
    }

    /** the picks as a test, whatever the mode (null: everything). reads the tags the first time, when tags are picked */
    fun matcher(): ((Note) -> Boolean)? {
        if (using == FOLLOW_ID) return rs.feed.followed()
        val deck = rs.deck
        /* picks of decks and tags that aren't here (deleted, or gone in an update) count for nothing: they have no row to switch off */
        val src = deck.parts.withIndex().associate { it.value.id to it.index }
        val have = have(deck)
        val dp = decks.mapNotNull { (k, v) ->
            val i = src[k.substringBefore('/')] ?: return@mapNotNull null
            val key = if ('/' in k) "$i/${k.substringAfter('/')}" else "$i"
            if (have.paths.none { underDeck(it, key) }) null else key to (v == OFF)
        }
        val picked = tags
        val index = if (picked.isEmpty()) null else TagIndex.of(deck)
        val tp = if (index == null) {
            emptyList()
        } else {
            picked.filter { underTag(have.tags, it.key) }.map { it.key to (it.value == OFF) }
        }
        if (dp.isEmpty() && tp.isEmpty()) return null
        val decks = DeckPicks(deck, dp)
        val byTag = TagPicks(tp)
        return { n -> decks.ok(n) && (tp.isEmpty() || deck.indexOf(n.id).let { it >= 0 && byTag.ok(index!!.tags[it]) }) }
    }

    /** the cards the feed lets through (for the popup; reads every note, so off the main thread) */
    fun count(): Int {
        val f = matcher()
        return rs.deck.notes.sumOf { if (f == null || f(it)) it.ords.size else 0 }
    }

    companion object {
        const val ON = 1
        const val OFF = 2

        /** what an empty set of picks is called */
        const val ALL = "All Decks"
    }
}

/** which cards reels draw from. the feed's posts and stories follow it too when Settings › Reels › Use reels filter is on */
class ReelsFeed(rs: Rs) : Picks(rs) {
    override val title = "Reels feed"

    init {
        load()
    }

    fun load() {
        val o = rs.store.obj(REELFEED)
        preset = o.optString("preset").ifEmpty { null }
        ownDecks = picksIn(o, "d")
        ownTags = picksIn(o, "t")
        picked = o.optString("n").ifEmpty { null }
    }

    override fun changed() {
        rs.store.set(REELFEED, JSONObject().put("preset", preset ?: "").put("d", JSONObject(ownDecks)).put("t", JSONObject(ownTags)).put("n", picked ?: "").toString())
    }

    override fun closed(differs: Boolean) {
        if (!differs) return
        rs.reelsChanged()
        rs.feed.sync()
    }

    /** Reels Mode: whether a card is in the reels feed (null: everything is, or not Reels Mode) */
    fun predicate(): ((Note) -> Boolean)? = if (rs.set.reels) matcher() else null

    /** a deck picked from the menu takes the reels feed over: Custom with just it (All decks: no picks at all), the tags let go */
    fun pick(n: Node) {
        val parts = rs.deck.parts
        val whole = n.ps.substringAfterLast('/') == "*"
        val of = if (n.src >= 0) listOfNotNull(parts.getOrNull(n.src)) else parts
        ownDecks = if (whole && (n.src < 0 || parts.size == 1)) {
            emptyMap()
        } else {
            of.associate { (if (whole) it.id else "${it.id}/${n.segs.joinToString(" › ")}") to ON }
        }
        ownTags = emptyMap()
        preset = null
        picked = when {
            ownDecks.isEmpty() -> null
            whole -> of.firstOrNull()?.name
            else -> n.name
        }
        changed()
    }
}

/** the search view's filter: not kept, and the results follow every change */
class SearchPicks(rs: Rs) : Picks(rs) {
    override val title = "Search filter"
    override fun changed() = rs.feed.sendPicks()

    /** a new deck: the search starts over */
    fun clear() {
        close()
        preset = null
        ownDecks = emptyMap()
        ownTags = emptyMap()
    }
}
