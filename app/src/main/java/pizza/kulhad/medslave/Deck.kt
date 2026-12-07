package pizza.kulhad.medslave

import android.content.Context
import android.database.Cursor
import android.database.CursorWindow
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/* Imported decks live in the app's own files, one folder each: decks/<id>/deck.db (SQLite) and decks/<id>/media/ (one file per image);
   <id> is the import time in ms, so the folders sort in import order. The app works on all of them merged (Deck), with each deck's
   own tree kept as a DeckPart (the Menu's pages, Credits' pages, Settings › Decks).
   deck.db: info(k, v) holds meta, paths, pc and subject names as JSON; notes(id, k, p, ords, cids, flds, tags, subj, op) one row per
   note, fields as a JSON array. Notes are loaded without their fields; a card's fields are read when it's drawn. */

/** a note: n[0] id, n[1] kind b/c/o, n[2] path index, n[3] card ordinals (fields, tags and the Anki card ids stay in the db; noteJson
 reads them when the card is drawn) */
class Note(val id: Long, val k: Char, val p: Int, val ords: IntArray, val src: Int = 0) {
    var mcq = false
} // src: which deck (its DeckPart index)   // mcq: an imported MCQ (its options in the fields)
class Subject(val name: String, val notes: List<Note>)
class Meta(val name: String, val notes: Int, val cards: Int, val media: Int, val bytes: Long, val imported: String) {
    fun json(): String = JSONObject().put("name", name).put("notes", notes).put("cards", cards).put("media", media).put("bytes", bytes).put("imported", imported).toString()
    companion object {
        fun of(s: String?) = s?.let { runCatching { JSONObject(it).let { o -> Meta(o.optString("name"), o.optInt("notes"), o.optInt("cards"), o.optInt("media"), o.optLong("bytes"), o.optString("imported")) } }.getOrNull() }
    }
}

/** a deck tree node (deck.js init): name, path segments, path string, kids, card count. src: the deck it belongs to (-1: every deck) */
class Node(val id: Int, val name: String, val segs: List<String>, all: Boolean = false, val src: Int = -1, pre: String = "") {
    /** the deck's key for saved progress; "*" for All decks (no real path is "*"). one deck's nodes have its id in front ("<id>/…") */
    val ps: String = pre + if (all) "*" else segs.joinToString(" › ")
    val kids = mutableListOf<Node>()
    var cnt = 0
}

/** one imported deck: its folder id, meta, size on disk, and its own tree (subjects without notes; its nodes study only its cards).
 name: its parent deck's (the main deck the importer dropped), else the file's. link: where it was downloaded from (null: a file) */
class DeckPart(val id: String, val meta: Meta?, val bytes: Long, val tree: Deck, root: String? = null, val link: String? = null) {
    val name = root?.ifBlank { null } ?: meta?.name?.ifBlank { null } ?: "Deck"
}

/** a path under its deck's name, which isn't repeated when the path already starts with it (cards in the main deck itself) */
internal fun underName(name: String, path: String) = if (path == name || path.startsWith("$name › ")) path else "$name › $path"

/** broken: the folder ids of decks that couldn't be read (listed in Settings › Decks so they can be deleted; not in parts, so Note.src stays a parts index) */
class Deck(val paths: List<String>, val pc: IntArray, val subjects: List<Subject>, val meta: Meta?, val parts: List<DeckPart> = emptyList(), src: Int = -1, pre: String = "", val broken: List<String> = emptyList()) {
    val empty get() = subjects.isEmpty()

    /** the paths as cards, posts and search hits show them: with more than one deck each starts with its deck's name (the main deck,
     dropped from `paths` at import). display only */
    val shownPaths: List<String> by lazy { if (parts.size < 2) paths else parts.flatMap { p -> p.tree.paths.map { underName(p.name, it) } } }

    /** every note, subject by subject, and where each one is: the one id lookup for the whole app (the feed, Saved Cards, search), made on first use */
    val notes: List<Note> by lazy { subjects.flatMap { it.notes } }
    private val at: HashMap<Long, Int> by lazy { HashMap<Long, Int>(notes.size * 2).also { m -> notes.forEachIndexed { i, n -> m[n.id] = i } } }
    private val subAt: IntArray by lazy {
        IntArray(notes.size).also { a ->
            var i = 0
            subjects.forEachIndexed { s, sb -> repeat(sb.notes.size) { a[i++] = s } }
        }
    }

    /** a note's place in `notes` (-1: not loaded) */
    fun indexOf(id: Long): Int = at[id] ?: -1
    fun noteOf(id: Long): Note? = at[id]?.let { notes[it] }

    /** a note's subject (an index into subjects; null: not loaded) */
    fun subjectOf(id: Long): Int? = at[id]?.let { subAt[it] }
    val hasMcq by lazy { subjects.any { s -> s.notes.any { it.mcq } } }
    val nodes = mutableListOf<Node>()
    val top = mutableListOf<Node>()

    init {
        val pm = paths.map { p ->
            val sg = p.split(" › ")
            var lst = top
            sg.indices.map { i ->
                var n = lst.find { it.name == sg[i] }
                if (n == null) {
                    n = Node(nodes.size, sg[i], sg.subList(0, i + 1), src = src, pre = pre)
                    nodes.add(n)
                    lst.add(n)
                }
                lst = n.kids
                n
            }
        }
        pc.forEachIndexed { pi, c -> pm[pi].forEach { it.cnt += c } }
        fun srt(l: MutableList<Node>) {
            l.sortWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
            l.forEach { srt(it.kids) }
        }
        top.forEach { srt(it.kids) }
    }

    /** the notes under a node: its own path and every path below it */
    /** All decks: the first row on the Menu, every card in the deck */
    val all = Node(-1, "All Decks", emptyList(), all = true, src = src, pre = pre)

    /** the notes under a node (of this deck or of one of its parts): its own path and every path below it, only its deck's when it has one */
    fun notesFor(n: Node): List<Note> {
        val mine = { x: Note -> n.src < 0 || x.src == n.src }
        if (n.segs.isEmpty()) return if (n.src < 0) notes else notes.filter(mine)
        val s = subjects.find { it.name == n.segs[0] } ?: return emptyList()
        val ps = n.segs.joinToString(" › ")
        val ok = BooleanArray(paths.size) { paths[it] == ps || paths[it].startsWith("$ps › ") }
        return s.notes.filter { ok[it.p] && mine(it) }
    }

    /** a node by its progress key, in this deck or any of its parts */
    fun nodeOf(ps: String): Node? = if (ps == all.ps) all else nodes.find { it.ps == ps } ?: parts.firstNotNullOfOrNull { p -> p.tree.nodeOf(ps) }

    companion object {
        val EMPTY = Deck(emptyList(), IntArray(0), emptyList(), null)
    }
}

object DeckStore {
    fun root(ctx: Context) = File(ctx.filesDir, "decks")

    /** the deck folders, oldest first */
    fun dirs(ctx: Context): List<File> = root(ctx).listFiles()?.filter { File(it, "deck.db").exists() }?.sortedBy { it.name.toLongOrNull() ?: Long.MAX_VALUE }.orEmpty()

    /** a new deck's folder */
    fun newDir(ctx: Context): File = File(root(ctx), System.currentTimeMillis().toString())

    /** the one deck from before there could be several (deck.db and media/ in filesDir) moves into its own folder; returns its id */
    fun migrate(ctx: Context): String? {
        val old = File(ctx.filesDir, "deck.db")
        if (!old.exists()) return null
        val d = File(root(ctx), old.lastModified().toString())
        d.mkdirs()
        if (!old.renameTo(File(d, "deck.db"))) return null
        File(ctx.filesDir, "media").let { if (it.exists()) it.renameTo(File(d, "media")) }
        File(old.path + "-journal").delete()
        return d.name
    }

    /** an image's file: its name URL-encoded, or a hash when that's too long for a file name */
    fun mediaName(key: String): String {
        val e = URLEncoder.encode(key, "UTF-8")
        if (e.length <= 160) return e
        val h = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return h + "." + key.substringAfterLast('.', "bin").take(5)
    }

    /** an image by its name, from whichever deck has it */
    fun mediaFile(key: String): File? {
        val n = mediaName(key)
        return srcs.firstNotNullOfOrNull { d -> File(d, "media/$n").takeIf { it.exists() } }
    }

    fun create(f: File): SQLiteDatabase {
        f.delete()
        File(f.path + "-journal").delete()
        val db = SQLiteDatabase.openOrCreateDatabase(f, null)
        db.execSQL("CREATE TABLE info(k TEXT PRIMARY KEY, v TEXT)")
        db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY, k TEXT, p INTEGER, ords TEXT, cids TEXT, flds TEXT, tags TEXT, subj INTEGER, op INTEGER)")
        return db
    }

    @Volatile private var srcs: List<File> = emptyList() // the loaded decks' folders, by Note.src
    private var dbs = HashMap<Int, SQLiteDatabase>()
    private var retired: List<SQLiteDatabase> = emptyList() // the connections from before the last reload, closed at the next one
    private fun openAt(f: File): SQLiteDatabase? = if (!f.exists()) {
        null
    } else {
        runCatching { SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS) }.getOrNull()
    }

    @Synchronized private fun open(src: Int): SQLiteDatabase? {
        dbs[src]?.let { if (it.isOpen) return it }
        return openAt(File(srcs.getOrNull(src) ?: return null, "deck.db"))?.also { dbs[src] = it }
    }

    @Synchronized fun close() {
        dbs.values.forEach { runCatching { it.close() } }
        dbs.clear()
    }

    /** the new decks' connections in. the old ones stay open until the reload after this one (a card being read on another thread,
     the feed's, finishes first); read-only connections to a deleted file still work */
    private fun swap(ds: List<File>, nd: HashMap<Int, SQLiteDatabase>) {
        val gone = synchronized(this) {
            val g = retired
            retired = dbs.values.toList()
            dbs = nd
            srcs = ds
            g
        }
        gone.forEach { runCatching { it.close() } }
    }

    /** every deck, merged: paths one after another (each note's p moved along), subjects of the same name together. a note already in
     an earlier deck is skipped */
    fun load(ctx: Context): Deck {
        val ok = ArrayList<File>()
        val nd = HashMap<Int, SQLiteDatabase>()
        try {
            return loadAll(dirs(ctx), ok, nd)
        } finally {
            swap(ok, nd)
        }
    }

    /** ok: the folders that loaded, in Note.src order. a deck that can't be read adds nothing (not even some of its notes) and goes on Deck.broken */
    private fun loadAll(ds: List<File>, ok: ArrayList<File>, nd: HashMap<Int, SQLiteDatabase>): Deck {
        val paths = ArrayList<String>()
        val pc = ArrayList<Int>()
        val parts = ArrayList<DeckPart>()
        val broken = ArrayList<String>()
        val bySub = LinkedHashMap<String, ArrayList<Note>>()
        val seen = HashSet<Long>()
        ds.forEach { dir ->
            val src = parts.size
            val d = openAt(File(dir, "deck.db")) ?: run {
                broken.add(dir.name)
                return@forEach
            }
            try {
                val info = HashMap<String, String>()
                d.rawQuery("SELECT k, v FROM info", null).use { c -> while (c.moveToNext()) info[c.getString(0)] = c.getString(1) }
                val ps = JSONArray(info["paths"] ?: "[]").let { a -> List(a.length()) { a.getString(it) } }
                val pcs = JSONArray(info["pc"] ?: "[]").let { a -> IntArray(a.length()) { a.getInt(it) } }
                val names = JSONArray(info["subjects"] ?: "[]").let { a -> List(a.length()) { a.getString(it) } }
                val off = paths.size
                val mcq = mcqIds(d, dir, info["mcq"])
                val mine = ArrayList<Pair<String, Note>>()
                d.rawQuery("SELECT id, k, p, ords, subj FROM notes ORDER BY id", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        if (id in seen) continue
                        val sn = names.getOrNull(c.getInt(4)) ?: continue
                        val p = c.getInt(2)
                        if (p !in ps.indices) continue
                        val n = Note(id, c.getString(1)[0], p + off, ints(c.getString(3)), src)
                        if (id in mcq) n.mcq = true
                        mine.add(sn to n)
                    }
                }
                val meta = Meta.of(info["meta"])
                val size = File(dir, "deck.db").length() + (meta?.bytes ?: File(dir, "media").listFiles()?.sumOf { it.length() } ?: 0L) // the images' size as imported, not a walk of the folder
                val part = DeckPart(dir.name, meta, size, Deck(ps, pcs, names.map { Subject(it, emptyList()) }, meta, src = src, pre = "${dir.name}/"), info["root"], info["link"]?.ifBlank { null })
                /* read in full: now it joins the others */
                mine.forEach { (sn, n) ->
                    seen.add(n.id)
                    bySub.getOrPut(sn) { ArrayList() }.add(n)
                }
                paths.addAll(ps)
                pcs.forEach { pc.add(it) }
                nd[src] = d
                ok.add(dir)
                parts.add(part)
            } catch (e: Exception) {
                runCatching { d.close() }
                broken.add(dir.name)
            }
        }
        if (parts.isEmpty()) return if (broken.isEmpty()) Deck.EMPTY else Deck(emptyList(), IntArray(0), emptyList(), null, broken = broken)
        val coll = java.text.Collator.getInstance()
        val subs = bySub.keys.sortedWith { a, b -> coll.compare(a, b) }.map { Subject(it, bySub[it]!!) }
        val ms = parts.mapNotNull { it.meta }
        val meta = if (parts.size == 1) parts[0].meta else Meta("${parts.size} decks", ms.sumOf { it.notes }, ms.sumOf { it.cards }, ms.sumOf { it.media }, ms.sumOf { it.bytes }, ms.joinToString(",") { it.imported })
        return Deck(paths, pc.toIntArray(), subs, meta, parts, broken = broken)
    }

    /** the MCQ and Match notes: from the deck's info (imports since 1.99 note them), else from mcq.json beside it, else found once by
     searching the fields (a full read of the deck) and kept in mcq.json, so it's never searched again */
    private fun mcqIds(d: SQLiteDatabase, dir: File, info: String?): Set<Long> {
        fun parse(s: String) = runCatching { JSONArray(s).let { a -> (0 until a.length()).map { a.getLong(it) }.toHashSet() } }.getOrNull()
        info?.let { parse(it) }?.let { return it }
        val side = File(dir, "mcq.json")
        if (side.exists()) parse(side.readText())?.let { return it }
        val m = HashSet<Long>()
        d.rawQuery("SELECT id FROM notes WHERE flds LIKE '%mcq-o%' OR flds LIKE '%mt-src%'", null).use { c -> while (c.moveToNext()) m.add(c.getLong(0)) }
        runCatching { side.writeText(JSONArray(m.toList()).toString()) }
        return m
    }

    /** the note as the card page wants it: [id, kind, path, ords, fields, tags, cids]. a read that fails (a deck just deleted) gives empty fields */
    fun noteJson(ctx: Context, n: Note): String {
        var f = "[]"
        var t = "[]"
        var ci = ""
        val read = { c: Cursor ->
            c.use {
                if (it.moveToFirst()) {
                    f = it.getString(0)
                    t = it.getString(1)
                    ci = it.getString(2) ?: ""
                }
            }
        }
        val sql = "SELECT flds, tags, cids FROM notes WHERE id=?"
        val args = arrayOf(n.id.toString())
        runCatching {
            open(n.src)?.let { d ->
                /* the usual 2 MB cursor window; a row bigger than that (fields with inline images) is read again with a big one */
                try {
                    read(d.rawQuery(sql, args))
                } catch (e: android.database.sqlite.SQLiteException) {
                    read(bigQuery(d, sql, args))
                }
            }
        }
        return "[${n.id},\"${n.k}\",${n.p},[${n.ords.joinToString(",")}],$f,$t,[$ci]]"
    }

    /** a loaded deck's folder (by Note.src) */
    fun dirOf(src: Int): File? = srcs.getOrNull(src)

    /** rows of (id, text) from a loaded deck's db (the search: its search table, the notes' tags) */
    fun query(src: Int, sql: String, args: Array<String>, f: (Long, String) -> Unit) {
        val d = open(src) ?: return
        bigQuery(d, sql, args).use { c -> while (c.moveToNext()) f(c.getLong(0), c.getString(1) ?: "") }
    }

    /** a deck's note ids and the link it came from, for an import to compare with; null: it can't be read */
    internal fun have(dir: File): Have? = runCatching {
        SQLiteDatabase.openDatabase(File(dir, "deck.db").path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val ids = HashSet<Long>()
            db.rawQuery("SELECT id FROM notes", null).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
            Have(dir.name, info(db, "link"), ids)
        }
    }.getOrNull()

    private fun info(db: SQLiteDatabase, k: String): String? = db.rawQuery("SELECT v FROM info WHERE k=?", arrayOf(k)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    /** a deck's name as the Menu has it: its dropped main deck, else the package's */
    fun nameOf(dir: File): String = runCatching {
        SQLiteDatabase.openDatabase(File(dir, "deck.db").path, null, SQLiteDatabase.OPEN_READONLY).use { db -> info(db, "root") ?: Meta.of(info(db, "meta"))?.name }
    }.getOrNull() ?: "this deck"

    private fun replaced(ctx: Context) = File(ctx.filesDir, "replaced")

    /** the new deck.db and media/ take a deck's folder; the old one is kept aside until they're in */
    fun replace(ctx: Context, id: String, db: File, media: File): Boolean {
        val dir = File(root(ctx), id)
        val aside = File(replaced(ctx), id)
        aside.deleteRecursively()
        replaced(ctx).mkdirs()
        if (!dir.renameTo(aside)) return false
        val ok = dir.mkdirs() && media.renameTo(File(dir, "media")) && db.renameTo(File(dir, "deck.db"))
        if (ok) {
            aside.deleteRecursively()
        } else {
            dir.deleteRecursively()
            aside.renameTo(dir)
        }
        return ok
    }

    /** an update the app was closed in the middle of: the old deck goes back unless the new one made it in */
    fun recover(ctx: Context) {
        replaced(ctx).listFiles()?.forEach { old ->
            val dir = File(root(ctx), old.name)
            if (!File(dir, "deck.db").exists()) {
                dir.deleteRecursively()
                old.renameTo(dir)
            } else {
                old.deleteRecursively()
            }
        }
    }

    /** one deck's folder goes */
    fun delete(ctx: Context, id: String) {
        File(root(ctx), id).deleteRecursively()
    } // its open connection keeps working until the reload swaps it out

    fun bytes(ctx: Context): Long = root(ctx).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun ints(s: String) = if (s.isEmpty()) IntArray(0) else s.split(',').map { it.toInt() }.toIntArray()
}

/** a query whose rows may be bigger than Android's 2 MB cursor window (fields with inline images, big note type JSON) */
fun bigQuery(db: SQLiteDatabase, sql: String, args: Array<String>? = null): Cursor {
    val c = db.rawQuery(sql, args)
    if (Build.VERSION.SDK_INT >= 28 && c is SQLiteCursor) c.setWindow(CursorWindow("big", 20L * 1024 * 1024))
    return c
}
