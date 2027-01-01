package io.legado.app.model.localBook

import io.legado.app.constant.AppPattern.archiveFileRegex
import io.legado.app.constant.AppPattern.bookFileRegex
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Shared storage roots, including removable cards exposed through app-specific directories. */
internal fun bookStorageRoots(primary: File, externalAppDirs: List<File>): List<File> =
    (listOf(primary) + externalAppDirs.mapNotNull { directory ->
        directory.absolutePath.takeIf { "/Android/" in it }
            ?.substringBefore("/Android/")?.let(::File)
    }).distinctBy { it.canonicalPath }

/** Skip inaccessible directories independently; one denied directory must not stop the scan. */
internal suspend fun scanDeviceBooks(roots: List<File>, onFiles: (List<File>) -> Unit) {
    val pending = ArrayDeque<File>()
    val visited = hashSetOf<String>()
    val excluded = roots.flatMap { root ->
        listOf(File(root.canonicalFile, "Android/data").path, File(root.canonicalFile, "Android/obb").path)
    }.toSet()
    pending.addAll(roots)
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val directory = pending.removeFirst()
        val canonical = try {
            directory.canonicalPath
        } catch (_: Exception) {
            continue
        }
        if (canonical in excluded || !visited.add(canonical)) continue
        val children = try {
            directory.listFiles() ?: continue
        } catch (_: SecurityException) {
            continue
        }
        val books = ArrayList<File>()
        for (file in children) {
            currentCoroutineContext().ensureActive()
            try {
                if (file.isDirectory) {
                    pending.add(file)
                } else if (file.isFile && file.canRead() &&
                    (file.name.matches(bookFileRegex) || file.name.matches(archiveFileRegex))
                ) {
                    books.add(file)
                }
            } catch (_: SecurityException) {
                // Other volumes/directories remain available.
            }
        }
        if (books.isNotEmpty()) onFiles(books)
    }
}
