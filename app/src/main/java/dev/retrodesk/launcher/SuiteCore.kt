package dev.retrodesk.launcher

import java.io.File
import java.util.zip.ZipFile

// The parts of Package Manager's updating that need no Android, so they can be tested on their own.

/** How an offered version compares with what is installed. */
enum class Fit { NEW, UPDATE, CURRENT, NEWER }

fun fitOf(installed: Long?, offered: Long): Fit = when {
    installed == null -> Fit.NEW
    installed < offered -> Fit.UPDATE
    installed > offered -> Fit.NEWER
    else -> Fit.CURRENT
}

/** Installing RetroDesk over itself ends this process, so it always goes last. */
fun <T> selfLast(list: List<T>, self: String, pkg: (T) -> String): List<T> = list.sortedBy { if (pkg(it) == self) 1 else 0 }

/** True when a zip holds at least one APK. */
fun zipHasApks(f: File): Boolean = runCatching { ZipFile(f).use { z -> z.entries().asSequence().any { !it.isDirectory && it.name.endsWith(".apk", true) } } }.getOrDefault(false)

/**
 * Unpacks the APKs in [zip] (such as a build download from GitHub) into [into], which is emptied first.
 * Folders inside the zip are ignored, so no entry can be written anywhere else.
 */
fun unpackApks(zip: File, into: File, limit: Long = 800L shl 20): List<File> {
    into.deleteRecursively(); into.mkdirs()
    val out = ArrayList<File>()
    var total = 0L
    runCatching {
        ZipFile(zip).use { z ->
            for (e in z.entries()) {
                if (e.isDirectory || !e.name.endsWith(".apk", true)) continue
                val name = e.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.')
                var target = File(into, name)
                var n = 2
                while (target.exists()) target = File(into, "${n++}-$name")
                z.getInputStream(e).use { i ->
                    target.outputStream().use { o ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val got = i.read(buf)
                            if (got < 0) break
                            total += got
                            require(total <= limit) { "too large" }
                            o.write(buf, 0, got)
                        }
                    }
                }
                out.add(target)
            }
        }
    }.onFailure { into.deleteRecursively(); return emptyList() }
    return out
}
