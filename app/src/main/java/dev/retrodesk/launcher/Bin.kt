package dev.retrodesk.launcher

import android.os.Environment
import org.json.JSONObject
import java.io.File

/** One file or folder in RetroDesk's own bin. */
class BinItem(val id: String, val dir: File, val name: String, val origin: String, val deleted: Long, val size: Long, val isDir: Boolean) {
    val stored get() = File(dir, id)
}

/**
 * The bin for real files. Each storage volume keeps a hidden ".RetroDeskBin" folder at its root, so a delete
 * is a rename on the same volume (instant, no copy). A small ".meta" file per item remembers where it came from.
 */
object BinStore {
    private const val FOLDER = ".RetroDeskBin"

    fun volumeRoot(f: File): File {
        val p = f.absolutePath
        val internal = Environment.getExternalStorageDirectory().path
        return when {
            p.startsWith("$internal/") || p == internal -> File(internal)
            p.startsWith("/storage/") -> File("/storage/" + p.removePrefix("/storage/").substringBefore('/'))
            else -> File(internal)
        }
    }

    private fun binDirs(): List<File> {
        val roots = mutableListOf(File(Environment.getExternalStorageDirectory().path))
        File("/storage").listFiles()?.forEach { if (it.name != "emulated" && it.name != "self" && it.isDirectory) roots.add(it) }
        return roots.map { File(it, FOLDER) }.filter { it.isDirectory }
    }

    /** Moves [f] into its volume's bin. Returns true on success. */
    fun trash(f: File): Boolean = runCatching {
        if (!f.exists() || f.name == FOLDER) return false
        val dir = File(volumeRoot(f), FOLDER).apply { mkdirs() }
        val id = System.currentTimeMillis().toString(36) + (0..9999).random().toString(36)
        val size = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
        val meta = JSONObject().put("name", f.name).put("origin", f.absolutePath).put("at", System.currentTimeMillis())
            .put("size", size).put("dir", f.isDirectory)
        File(dir, "$id.meta").writeText(meta.toString())
        if (f.renameTo(File(dir, id))) true
        else { File(dir, "$id.meta").delete(); false }
    }.getOrDefault(false)

    fun list(): List<BinItem> = binDirs().flatMap { d ->
        (d.listFiles { x -> x.name.endsWith(".meta") } ?: emptyArray()).mapNotNull { m ->
            runCatching {
                val j = JSONObject(m.readText()); val id = m.name.removeSuffix(".meta")
                if (!File(d, id).exists()) { m.delete(); return@runCatching null }
                BinItem(id, d, j.getString("name"), j.getString("origin"), j.getLong("at"), j.getLong("size"), j.optBoolean("dir"))
            }.getOrNull()
        }
    }.sortedByDescending { it.deleted }

    fun totalSize(items: List<BinItem> = list()) = items.sumOf { it.size }

    /** Puts an item back where it came from (with a free name if that spot is taken). Returns an error or null. */
    fun restore(i: BinItem): String? = runCatching {
        val origin = File(i.origin)
        val parent = origin.parentFile ?: return "Original folder is gone"
        parent.mkdirs()
        val dest = if (origin.exists()) Files.freeName(parent, origin.name) else origin
        if (!i.stored.renameTo(dest)) { i.stored.copyRecursively(dest); i.stored.deleteRecursively() }
        File(i.dir, i.id + ".meta").delete()
        null
    }.getOrElse { "Couldn't restore ${i.name}" }

    fun purge(i: BinItem) { i.stored.deleteRecursively(); File(i.dir, i.id + ".meta").delete() }

    fun empty() { list().forEach { purge(it) } }

    /** Deletes the oldest items until the bin fits under [capBytes]. 0 means no cap. */
    fun enforceCap(capBytes: Long) {
        if (capBytes <= 0) return
        var items = list(); var total = totalSize(items)
        for (i in items.sortedBy { it.deleted }) { if (total <= capBytes) break; purge(i); total -= i.size }
    }
}
