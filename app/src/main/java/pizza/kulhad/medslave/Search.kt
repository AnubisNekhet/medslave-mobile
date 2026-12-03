package pizza.kulhad.medslave

import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONArray

/* The feed's search view (Feed.search): Anki-style queries over every card's text, deck and tags.
   A query: words (all of them must be in the card), "quoted phrases", -word (not), `or` between terms, (groups), * (any run of
   characters) and _ (any one character), \ before a character to take it as it is. deck:name (or deck::name) is that deck and its
   subdecks, by its full name with :: between the levels (the main deck first, or from the subject down); tag:name (or tag::name) a tag
   and the tags under it; tag:none a card without tags. Text is matched against the fields with their HTML taken out, any case.
   The pure parts (parseQuery, Doc, searchText, likeOf, needed) have unit tests; SearchStore keeps the text in the decks, SearchIndex searches. */

/** a note as search sees it: its text (the fields without HTML, lowercase), its deck's full name and its path from the subject down
 ("main::subject::sub", "subject::sub", lowercase) and its tags (lowercase) */
internal class Doc(val text: String, val deck: String, val path: String, val tags: List<String>)

internal sealed interface Q {
    fun ok(d: Doc): Boolean
}

/** a glob (* and _ wildcards, \ escapes) as a regex body */
internal fun globRe(s: String): String {
    val b = StringBuilder()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\\' && i + 1 < s.length -> {
                b.append(esc(s[i + 1]))
                i++
            }
            c == '*' -> b.append(".*")
            c == '_' -> b.append('.')
            else -> b.append(esc(c))
        }
        i++
    }
    return b.toString()
}
private fun esc(c: Char) = if (c in "\\^$.|?*+()[]{}") "\\$c" else c.toString()

/** whether a glob has a wildcard (one not escaped) */
private fun wild(s: String): Boolean {
    var i = 0
    while (i < s.length) {
        if (s[i] == '\\') {
            i += 2
            continue
        }
        if (s[i] == '*' || s[i] == '_') return true
        i++
    }
    return false
}
private fun unescape(s: String) = s.replace(Regex("\\\\(.)"), "$1")

internal class QText(val p: String) : Q {
    private val lit = if (wild(p)) null else unescape(p)
    private val re = if (lit == null) Regex(globRe(p), RegexOption.DOT_MATCHES_ALL) else null
    override fun ok(d: Doc) = if (lit != null) d.text.contains(lit) else re!!.containsMatchIn(d.text)
}

/** a deck and its subdecks: the full name, or the path from the subject down */
internal class QDeck(p: String) : Q {
    private val re = Regex("^(?:${globRe(p)})(?:::.*)?$", RegexOption.DOT_MATCHES_ALL)
    override fun ok(d: Doc) = re.matches(d.deck) || re.matches(d.path)
}

/** a tag and the tags under it; tag:none: no tags */
internal class QTag(p: String) : Q {
    private val none = p == "none"
    private val re = Regex("^(?:${globRe(p)})(?:::.*)?$", RegexOption.DOT_MATCHES_ALL)
    override fun ok(d: Doc) = if (none) d.tags.isEmpty() else d.tags.any { re.matches(it) }
}
internal class QNot(val q: Q) : Q {
    override fun ok(d: Doc) = !q.ok(d)
}
internal class QAll(val l: List<Q>) : Q {
    override fun ok(d: Doc) = l.all { it.ok(d) }
}
internal class QAny(val l: List<Q>) : Q {
    override fun ok(d: Doc) = l.any { it.ok(d) }
}

private sealed class Tk {
    object LP : Tk()
    object RP : Tk()
    object OR : Tk()
    object NEG : Tk()
    class T(val s: String) : Tk()
}

/** a query's tokens: quotes group (and go), a - in front negates, ( ) group, `or` / `and` are words only unquoted */
private fun tokens(s: String): List<Tk> {
    val out = ArrayList<Tk>()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c.isWhitespace() -> i++
            c == '(' -> {
                out.add(Tk.LP)
                i++
            }
            c == ')' -> {
                out.add(Tk.RP)
                i++
            }
            c == '-' && i + 1 < s.length && !s[i + 1].isWhitespace() -> {
                out.add(Tk.NEG)
                i++
            }
            else -> {
                val b = StringBuilder()
                var q = false
                var quoted = false
                var depth = 0 // brackets inside a word ("f(x)") stay in it
                while (i < s.length) {
                    val ch = s[i]
                    if (ch == '\\' && i + 1 < s.length) {
                        b.append(ch).append(s[i + 1])
                        i += 2
                        continue
                    }
                    if (ch == '"') {
                        q = !q
                        quoted = true
                        i++
                        continue
                    }
                    if (!q) {
                        if (ch.isWhitespace()) break
                        if (ch == '(') depth++
                        if (ch == ')') {
                            if (depth == 0) break
                            depth--
                        }
                    }
                    b.append(ch)
                    i++
                }
                val t = b.toString()
                when {
                    !quoted && t.equals("or", true) -> out.add(Tk.OR)
                    !quoted && t.equals("and", true) -> {}
                    t.isNotEmpty() -> out.add(Tk.T(t))
                }
            }
        }
    }
    return out
}

private class Parser(val t: List<Tk>) {
    var i = 0
    fun all(): Q? {
        val l = ArrayList<Q>()
        while (i < t.size) {
            or()?.let { l.add(it) }
            if (i < t.size && (t[i] === Tk.RP || t[i] === Tk.OR)) i++ // a stray ) or or
        }
        return join(l, ::QAll)
    }
    fun or(): Q? {
        val l = ArrayList<Q>()
        and()?.let { l.add(it) }
        while (i < t.size && t[i] === Tk.OR) {
            i++
            and()?.let { l.add(it) }
        }
        return join(l, ::QAny)
    }
    fun and(): Q? {
        val l = ArrayList<Q>()
        while (i < t.size && t[i] !== Tk.RP && t[i] !== Tk.OR) unary()?.let { l.add(it) }
        return join(l, ::QAll)
    }
    fun unary(): Q? = when (val k = t.getOrNull(i)) {
        Tk.NEG -> {
            i++
            if (i < t.size && (t[i] === Tk.RP || t[i] === Tk.OR)) null else unary()?.let { QNot(it) }
        }
        Tk.LP -> {
            i++
            val q = or()
            if (i < t.size && t[i] === Tk.RP) i++
            q
        }
        is Tk.T -> {
            i++
            term(k.s)
        }
        else -> null
    }
    private fun join(l: List<Q>, mk: (List<Q>) -> Q) = if (l.isEmpty()) null else l.singleOrNull() ?: mk(l)
}

private fun term(raw: String): Q? {
    val low = raw.lowercase()
    if (low.startsWith("deck:")) return low.removePrefix("deck:").trimStart(':').takeIf { it.isNotEmpty() }?.let { QDeck(it) }
    if (low.startsWith("tag:")) return low.removePrefix("tag:").trimStart(':').takeIf { it.isNotEmpty() }?.let { QTag(it) }
    return QText(low)
}

/** a query (null: an empty one, which matches everything) */
internal fun parseQuery(s: String): Q? = Parser(tokens(s)).all()

private val ENTS = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "#39" to "'")

private val CLOZE = Regex("\\{\\{c\\d+::([\\s\\S]*?)(?:::([\\s\\S]*?))?\\}\\}")
private val SCRIPT = Regex("<(script|style)\\b[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
private val BREAK = Regex("<br\\s*/?>|</?(div|p|li|ol|ul|tr|td|th|table|h\\d)\\b[^>]*>", RegexOption.IGNORE_CASE)
private val TAG = Regex("<[^>]*>")
private val ENT = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);")
private val SPACE = Regex("\\s+")

/** a field's text as search sees it: clozes as their text (and hint), no tags, entities decoded, spaces collapsed, lowercase */
internal fun searchText(x: String): String {
    var t = x
    if ("{{c" in t) t = t.replace(CLOZE) { m -> m.groupValues[1] + " " + m.groupValues[2] }
    if ('<' in t) {
        if ("<script" in t || "<style" in t || "<SCRIPT" in t || "<STYLE" in t) t = t.replace(SCRIPT, " ")
        t = t.replace(BREAK, " ").replace(TAG, "")
    }
    if ('&' in t) {
        t = t.replace(ENT) { m ->
            val e = m.groupValues[1]
            if (e[0] == '#') {
                runCatching { String(Character.toChars(if (e[1] == 'x' || e[1] == 'X') e.substring(2).toInt(16) else e.substring(1).toInt())) }.getOrDefault(m.value)
            } else {
                ENTS[e.lowercase()] ?: m.value
            }
        }
    }
    return t.replace(SPACE, " ").trim().lowercase()
}

/** whether a note's deck key ("<src>/<path>") is under a picked deck: "<src>" (a whole deck) or "<src>/<path>" (and below it) */
internal fun underDeck(nk: String, k: String) = if ('/' !in k) nk.substringBefore('/') == k else nk == k || nk.startsWith("$k › ")

/** whether a note's tags (lowercase) have a picked tag (lowercase) or one under it */
internal fun underTag(tags: List<String>, k: String) = tags.any { it == k || it.startsWith("$k::") }

/* the pickers' picks, each (key, excluded). every row is its own: what's under a picked row goes with it unless a row nearer the card
   is picked too (a deck on, one of its subdecks excluded; or the other way round) */

/** the nearest pick over a card: true excluded, false included, null none (the picks over it are one chain, the longest key the nearest) */
private inline fun nearest(picks: List<Pair<String, Boolean>>, under: (String) -> Boolean): Boolean? {
    var best: Pair<String, Boolean>? = null
    for (p in picks) if (under(p.first) && p.first.length > (best?.first?.length ?: -1)) best = p
    return best?.second
}

/** with no pick over it, a card is in only when nothing is included */
internal fun deckPicked(nk: String, picks: List<Pair<String, Boolean>>) = nearest(picks) { underDeck(nk, it) }?.not() ?: picks.all { it.second }

/** the deck picks over one loaded deck's notes, worked out once per deck path (a note's path says it all). for one thread's use, or
 several: they'd only work the same answer out twice */
internal class DeckPicks(private val deck: Deck, private val picks: List<Pair<String, Boolean>>) {
    private val known = ByteArray(deck.paths.size) // 0 not yet, 1 in, 2 out
    fun ok(n: Note): Boolean {
        if (picks.isEmpty()) return true
        if (known[n.p] == 0.toByte()) known[n.p] = if (deckPicked("${n.src}/${deck.paths[n.p]}", picks)) 1 else 2
        return known[n.p] == 1.toByte()
    }
}

/** the tag picks, worked out once per distinct tag. each of a note's tags goes by its own nearest pick: one excluded leaves the note
 out, else one included lets it in. one thread's use */
internal class TagPicks(private val picks: List<Pair<String, Boolean>>) {
    private val open = picks.all { it.second } // nothing included: a note no pick is over is in
    private val known = HashMap<String, Int>() // 0 no pick over it, 1 included, 2 excluded
    fun ok(tags: List<String>): Boolean {
        if (picks.isEmpty()) return true
        var included = false
        for (t in tags) {
            val v = known.getOrPut(t) {
                when (nearest(picks) { t.startsWith(it) && (t.length == it.length || t.startsWith("::", it.length)) }) {
                    null -> 0
                    false -> 1
                    true -> 2
                }
            }
            if (v == 2) return false
            if (v == 1) included = true
        }
        return included || open
    }
}

internal fun tagsPicked(tags: List<String>, picks: List<Pair<String, Boolean>>) = TagPicks(picks).ok(tags)

/** a glob as a LIKE pattern anywhere in the text (\\ escapes): * → %, _ stays _, a literal % or _ escaped */
internal fun likeOf(p: String): String {
    val b = StringBuilder("%")
    var i = 0
    while (i < p.length) {
        val c = p[i]
        when {
            c == '\\' && i + 1 < p.length -> {
                val n = p[i + 1]
                b.append(if (n == '%' || n == '_' || n == '\\') "\\$n" else n.toString())
                i++
            }
            c == '*' -> b.append('%')
            c == '%' -> b.append("\\%")
            else -> b.append(c)
        }
        i++
    }
    return b.append('%').toString()
}

/** the text terms every hit must have (the query's top-level words and phrases), as LIKE patterns: a search reads only rows that have them */
internal fun needed(q: Q?): List<String> = when (q) {
    is QText -> listOf(likeOf(q.p))
    is QAll -> q.l.flatMap { needed(it) }
    else -> emptyList()
}

/** whether a query looks at the text at all (a search by deck and tag alone reads nothing from the decks) */
internal fun usesText(q: Q?): Boolean = when (q) {
    is QText -> true
    is QNot -> usesText(q.q)
    is QAll -> q.l.any { usesText(it) }
    is QAny -> q.l.any { usesText(it) }
    else -> false
}

/** a note's fields (the JSON array kept in the db) as one search text */
internal fun fieldsText(f: String): String = searchText(
    runCatching { org.json.JSONArray(f).let { a -> (0 until a.length()).joinToString(" ") { a.optString(it) } } }.getOrDefault(f)
)

/* ---- the search text in each deck's db: search(id, t), every note's fields as searchText makes them. written at import (Importer.build),
   or once for a deck from before (SearchIndex.build), so a search reads only what it needs and keeps no text in memory */
object SearchStore {
    private const val VER = "1" // bump when searchText changes: every deck's table is made again

    /** (re)makes the table from the db's notes (inside the caller's transaction) */
    fun fill(db: SQLiteDatabase, progress: (Int) -> Unit = {}) {
        db.execSQL("DROP TABLE IF EXISTS search")
        db.execSQL("CREATE TABLE search(id INTEGER PRIMARY KEY, t TEXT)")
        val ins = db.compileStatement("INSERT INTO search(id, t) VALUES (?,?)")
        var k = 0
        bigQuery(db, "SELECT id, flds FROM notes").use { c ->
            while (c.moveToNext()) {
                ins.clearBindings()
                ins.bindLong(1, c.getLong(0))
                ins.bindString(2, fieldsText(c.getString(1) ?: "[]"))
                ins.executeInsert()
                if (++k % 250 == 0) progress(k)
            }
        }
        db.execSQL("INSERT OR REPLACE INTO info(k, v) VALUES ('search', ?)", arrayOf(VER))
    }

    /** a deck's table, made now when it's missing or older; progress counts its notes */
    fun ensure(f: File, progress: (Int) -> Unit) {
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { db ->
            val v = runCatching { DatabaseUtils.stringForQuery(db, "SELECT v FROM info WHERE k='search'", null) }.getOrNull()
            if (v == VER) return
            db.beginTransaction()
            try {
                fill(db, progress)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}

/** a tag in the pickers' tree: its last part, its full name (lowercase), the notes under it, the tags under it (by name) */
class TagNode(val name: String, val key: String, val count: Int, val kids: List<TagNode>)

/** every note's tags (lowercase, by Deck.notes position), and the names as written. used by the search and the reels feed */
class TagIndex private constructor(val deck: Deck, val tags: Array<List<String>>, private val names: Map<String, String>) {
    /** the tags as a tree split at :: , sorted by name */
    val tree: List<TagNode> by lazy { makeTree() }
    private fun makeTree(): List<TagNode> {
        class T(val n: String, val k: String) {
            var c = 0
            val s = LinkedHashMap<String, T>()
        }
        val root = T("", "")
        tags.forEach { l ->
            val hit = HashSet<String>()
            l.forEach { tag ->
                var at = root
                val segs = tag.split("::").filter { it.isNotEmpty() }
                segs.forEachIndexed { j, sg ->
                    val k = segs.subList(0, j + 1).joinToString("::")
                    at = at.s.getOrPut(sg) { T(sg, k) }
                    if (hit.add(k)) at.c++
                }
            }
        }
        fun node(t: T): TagNode = TagNode(names[t.k] ?: t.n, t.k, t.c, t.s.values.map { node(it) }.sortedBy { it.name.lowercase() })
        return node(root).kids
    }

    /** a tag's last part as written (its key: the full name, lowercase) */
    fun nameOf(key: String) = names[key] ?: key.substringAfterLast("::")

    companion object {
        private var last: TagIndex? = null

        /** the loaded deck's tags, read once (blocking: call it off the main thread where possible) */
        @Synchronized fun of(d: Deck): TagIndex {
            last?.takeIf { it.deck === d }?.let { return it }
            val tags = Array<List<String>>(d.notes.size) { emptyList() }
            val names = HashMap<String, String>()
            val same = HashMap<String, String>() // one String per distinct tag
            d.parts.indices.forEach { src ->
                DeckStore.query(src, "SELECT id, tags FROM notes", emptyArray()) { id, t ->
                    val i = d.indexOf(id)
                    if (i < 0 || d.notes[i].src != src) return@query // the copy in an earlier deck is the one loaded
                    tags[i] = runCatching { JSONArray(t).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList()).map { tag ->
                        val segs = tag.split("::")
                        segs.indices.forEach { j ->
                            val k = segs.subList(0, j + 1).joinToString("::").lowercase()
                            if (k !in names) names[k] = segs[j]
                        }
                        tag.lowercase().let { same.getOrPut(it) { it } }
                    }
                }
            }
            return TagIndex(d, tags, names).also { last = it }
        }
    }
}

/** the loaded deck, ready to search: each note's tags (lowercase, by Deck.notes position) in memory, the text in the decks' search tables */
class SearchIndex private constructor(val deck: Deck, private val tags: Array<List<String>>) {
    private val pathKey = arrayOfNulls<String>(deck.paths.size).also { a -> deck.notes.forEach { n -> if (a[n.p] == null) a[n.p] = "${n.src}/${deck.paths[n.p]}" } }
    private val full = Array(deck.paths.size) { p -> deck.paths[p].split(" › ").joinToString("::") }
    private val mains = Array(deck.paths.size) { "" }.also { a -> deck.notes.forEach { n -> a[n.p] = deck.parts.getOrNull(n.src)?.name ?: "" } }

    /** a note's deck key ("<src>/<path>"), for the picked decks */
    fun key(n: Note) = pathKey[n.p] ?: "${n.src}/${deck.paths[n.p]}"
    fun tagsAt(i: Int) = tags[i]
    private val deckLow by lazy { Array(deck.paths.size) { p -> "${mains[p]}::${full[p]}".lowercase() } }
    private val pathLow by lazy { Array(deck.paths.size) { p -> full[p].lowercase() } }
    private fun doc(i: Int, text: String): Doc {
        val p = deck.notes[i].p
        return Doc(text, deckLow[p], pathLow[p], tags[i])
    }

    /** the notes (Deck.notes positions) that keep() lets through and the query matches. the text is read only when the query needs it,
     and then only the rows with its required words (SQL LIKE), each checked in full after */
    internal fun run(q: Q?, keep: (Int) -> Boolean): List<Int> {
        val out = ArrayList<Int>()
        if (!usesText(q)) {
            deck.notes.indices.forEach { i -> if (keep(i) && (q == null || q.ok(doc(i, "")))) out.add(i) }
            return out
        }
        val likes = needed(q)
        val sql = "SELECT id, t FROM search" + if (likes.isEmpty()) "" else " WHERE " + likes.joinToString(" AND ") { "t LIKE ? ESCAPE '\\'" }
        deck.parts.indices.forEach { src ->
            DeckStore.query(src, sql, likes.toTypedArray()) { id, t ->
                val i = deck.indexOf(id)
                if (i >= 0 && deck.notes[i].src == src && keep(i) && q!!.ok(doc(i, t))) out.add(i)
            }
        }
        return out
    }

    companion object {
        /** makes any deck's missing search table (progress: notes done of all), then reads every note's tags */
        fun build(d: Deck, progress: (Int, Int) -> Unit = { _, _ -> }): SearchIndex {
            val total = maxOf(1, d.notes.size)
            var before = 0
            d.parts.indices.forEach { src ->
                DeckStore.dirOf(src)?.let { dir -> SearchStore.ensure(File(dir, "deck.db")) { k -> progress(before + k, total) } }
                before += d.notes.count { it.src == src }
            }
            return SearchIndex(d, TagIndex.of(d).tags)
        }
    }
}
