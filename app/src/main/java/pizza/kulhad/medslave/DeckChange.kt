package pizza.kulhad.medslave

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONArray

/* Updating a deck: a link import of a deck that's already here (the same link, or mostly the same notes) replaces it, after the changes
   are shown. a note whose content is the same keeps its old fields; the others take the package's. the deck keeps its folder (so its id:
   the reels feed names it), its progress starts again */

/** a note in a change list: its first words, its deck path, how many cards it makes */
class ChangeRow(val text: String, val path: String, val cards: Int)

/** an update waiting to be confirmed (Importer.build); id, name: the deck it replaces */
class DeckChange(val id: String, val name: String, val removed: List<ChangeRow>, val added: List<ChangeRow>, val updated: List<ChangeRow>) {
    val none get() = removed.isEmpty() && added.isEmpty() && updated.isEmpty()
}

/** a deck already here, as an import looks for the one it updates */
internal class Have(val id: String, val link: String?, val ids: Set<Long>)

/** the deck a link import updates: the one from the same link (the most alike, if several), else one holding most of the package's notes */
internal fun updateTarget(link: String, ids: Set<Long>, decks: List<Have>): Have? {
    val shared = { d: Have -> ids.count { it in d.ids } }
    decks.filter { it.link == link }.maxByOrNull(shared)?.let { return it }
    return decks.maxByOrNull(shared)?.takeIf { shared(it) * 2 > ids.size }
}

private val ACCENT = Regex("rgb\\(var\\(--ctp-[a-z]+\\)\\)")

/** fields as they're compared: odd span colours get a random accent at each import (SpanColors), so which accent doesn't count */
internal fun sameFields(a: String, b: String) = a == b || a.replace(ACCENT, "accent") == b.replace(ACCENT, "accent")

private val LISTS = Regex("<ol class=\"mcq\"[\\s\\S]*?</ol>|<table class=\"mt-src\">[\\s\\S]*?</table>")

/** a note's first words for the change list (an occlusion's are its header) */
internal fun preview(k: String, fields: List<String>): String {
    val f = if (k == "o") fields.getOrElse(1) { "" } else fields.getOrElse(0) { "" }
    val t = strip(f.replace(LISTS, " ")).trim()
    return t.ifEmpty { if (k == "o") "Image occlusion" else "A card" }.let { if (it.length > 90) it.take(88).trimEnd() + "…" else it }
}

private val MEDIA = Regex("data-m=\\\\?\"(.*?)\\\\?\"")

private class Side(db: File, val media: File) : AutoCloseable {
    val d: SQLiteDatabase = SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    private val paths: List<String>
    private val root: String?
    init {
        val info = HashMap<String, String>()
        d.rawQuery("SELECT k, v FROM info WHERE k IN ('paths', 'root')", null).use { c -> while (c.moveToNext()) info[c.getString(0)] = c.getString(1) }
        paths = JSONArray(info["paths"] ?: "[]").let { a -> List(a.length()) { a.getString(it) } }
        root = info["root"]
    }
    val notes: Cursor = bigQuery(d, "SELECT id, k, p, ords, flds, tags FROM notes ORDER BY id")
    var on = notes.moveToNext()
    val id get() = notes.getLong(0)
    fun next() {
        on = notes.moveToNext()
    }
    fun path() = paths.getOrElse(notes.getInt(2)) { "" }

    /** the path with the dropped main deck back on it */
    fun fullPath() = path().let { if (root == null || it == root) it else "$root › $it" }
    fun fields(): List<String> = JSONArray(notes.getString(4)).let { a -> List(a.length()) { a.getString(it) } }
    fun row() = ChangeRow(preview(notes.getString(1), fields()), path(), DeckStore.ints(notes.getString(3)).size)
    fun mediaSize(name: String) = File(media, DeckStore.mediaName(name)).let { if (it.exists()) it.length() else -1L }
    override fun close() {
        notes.close()
        d.close()
    }
}

/** the old deck (its folder) against the new one; the new db's unchanged notes get their old fields back */
internal fun diffDecks(id: String, name: String, old: File, newDb: File, newMedia: File): DeckChange {
    val removed = ArrayList<ChangeRow>()
    val added = ArrayList<ChangeRow>()
    val updated = ArrayList<ChangeRow>()
    val keep = ArrayList<Long>() // unchanged notes whose fields differ only in their accents
    Side(File(old, "deck.db"), File(old, "media")).use { a ->
        Side(newDb, newMedia).use { b ->
            while (a.on || b.on) {
                if (!b.on || (a.on && a.id < b.id)) {
                    removed.add(a.row())
                    a.next()
                } else if (!a.on || b.id < a.id) {
                    added.add(b.row())
                    b.next()
                } else {
                    val x = a.notes.getString(4)
                    val y = b.notes.getString(4)
                    val same = listOf(1, 3, 5).all { a.notes.getString(it) == b.notes.getString(it) } &&
                        a.fullPath() == b.fullPath() &&
                        sameFields(x, y) &&
                        MEDIA.findAll(y).map { it.groupValues[1].replace("&quot;", "\"") }.all { a.mediaSize(it) == b.mediaSize(it) }
                    if (!same) {
                        updated.add(b.row())
                    } else if (x != y) {
                        keep.add(b.id)
                    }
                    a.next()
                    b.next()
                }
            }
        }
    }
    if (keep.isNotEmpty()) {
        SQLiteDatabase.openDatabase(File(old, "deck.db").path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { a ->
            SQLiteDatabase.openDatabase(newDb.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { b ->
                b.beginTransaction()
                try {
                    keep.forEach { n ->
                        bigQuery(a, "SELECT flds FROM notes WHERE id=?", arrayOf(n.toString())).use { c -> if (c.moveToFirst()) b.execSQL("UPDATE notes SET flds=? WHERE id=?", arrayOf<Any>(c.getString(0), n)) }
                    }
                    b.setTransactionSuccessful()
                } finally {
                    b.endTransaction()
                }
            }
        }
    }
    return DeckChange(id, name, removed, added, updated)
}
