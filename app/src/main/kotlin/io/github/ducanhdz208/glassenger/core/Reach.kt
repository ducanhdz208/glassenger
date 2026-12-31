package io.github.ducanhdz208.glassenger.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest

/** From where Glassenger reads what it saves or shares, and where it puts what it hands to other apps. */
object Reach {
    /**
     * Whether a file may leave Glassenger. An address of a message can name any file, so only what Glassenger keeps of pictures and files may: the engine's,
     * in [engines]/engine…/pictures, and what lies right in the [cache] or among the camera's there. [more] is where the made-up people keep theirs.
     * The logins, the messages and the drafts lie elsewhere.
     */
    fun mayRead(file: File, engines: File, cache: File, more: File? = null): Boolean = runCatching {
        val at = file.canonicalFile
        val folder = at.parentFile ?: return false
        val engine = folder.parentFile
        folder.name == "pictures" && engine != null && engine.name.startsWith("engine") && engine.parentFile == engines.canonicalFile ||
            folder == cache.canonicalFile || at.path.startsWith(File(cache.canonicalFile, "camera").path + File.separator) ||
            more != null && at.path.startsWith(more.canonicalPath + File.separator)
    }.getOrDefault(false)

    /** Where a server sends on to from [from], or null when that is not to be followed: only https. */
    fun next(from: String, location: String?): String? = runCatching {
        if (location.isNullOrBlank()) return null
        URL(URL(from), location.trim()).takeIf { it.protocol == "https" && it.host.isNotEmpty() }?.toString()
    }.getOrNull()

    /**
     * Where the copy of a file goes that another app is to get. Each has a folder of its own, by where it came [from], so that two of the same
     * name don't take each other's place. The folders are cleared away after a day, see GlassengerApp.
     */
    fun place(cache: File, from: String, name: String): File {
        val own = MessageDigest.getInstance("SHA-256").digest(from.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        val folder = File(File(cache, "shared"), own)
        folder.mkdirs()
        folder.setLastModified(System.currentTimeMillis())
        return File(folder, Measure.fileName(name))
    }
}

/** Copies what comes in, but never more than [most] bytes. -1 when there is more, and what was written by then is of no use. */
fun InputStream.copyAtMost(to: OutputStream, most: Long): Long {
    val piece = ByteArray(256 * 1024)
    var done = 0L
    while (true) {
        val got = read(piece)
        if (got < 0) return done
        done += got
        if (done > most) return -1
        to.write(piece, 0, got)
    }
}
