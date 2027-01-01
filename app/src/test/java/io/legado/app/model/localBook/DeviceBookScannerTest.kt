package io.legado.app.model.localBook

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class DeviceBookScannerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `finds books across nested directories and multiple volumes`() = runBlocking {
        val primary = temporary.newFolder("phone")
        val card = temporary.newFolder("sdcard")
        create(primary, "Download/novel.TXT")
        create(primary, "Books/nested/book.epub")
        create(card, "Library/book.PDF")
        create(card, "Library/collection.zip")
        create(card, "Library/image.jpg")
        val found = mutableListOf<File>()
        scanDeviceBooks(listOf(primary, card)) { found.addAll(it) }
        assertEquals(setOf("novel.TXT", "book.epub", "book.PDF", "collection.zip"), found.map { it.name }.toSet())
    }

    @Test
    fun `derives and deduplicates shared roots without selecting folders`() {
        val phone = temporary.newFolder("phone")
        val card = temporary.newFolder("sdcard")
        val roots = bookStorageRoots(phone, listOf(
            File(phone, "Android/data/example/files"),
            File(card, "Android/data/example/files"),
        ))
        assertEquals(listOf(phone, card), roots)
    }

    @Test
    fun `missing directories and protected Android directories do not stop scan`() = runBlocking {
        val root = temporary.newFolder("phone")
        create(root, "Android/data/other/private.txt")
        create(root, "Android/obb/other/private.epub")
        create(root, "Download/available.txt")
        val found = mutableListOf<File>()
        scanDeviceBooks(listOf(File(root, "missing"), root)) { found.addAll(it) }
        assertEquals(listOf("available.txt"), found.map { it.name })
    }

    @Test
    fun `overlapping roots and directory symlink cycles do not duplicate books`() = runBlocking {
        val root = temporary.newFolder("phone")
        val books = File(root, "Books").apply { mkdirs() }
        create(books, "novel.txt")
        Files.createSymbolicLink(File(books, "loop").toPath(), root.toPath())
        val found = mutableListOf<File>()
        scanDeviceBooks(listOf(root, books)) { found.addAll(it) }
        assertEquals(listOf("novel.txt"), found.map { it.name })
    }

    @Test
    fun `scan cancellation propagates and stops further results`() = runBlocking {
        val root = temporary.newFolder("phone")
        create(root, "one.txt")
        create(root, "nested/two.txt")
        var batches = 0
        try {
            scanDeviceBooks(listOf(root)) {
                batches++
                throw CancellationException("Cancelled by user")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(1, batches)
        }
    }

    private fun create(root: File, path: String) {
        File(root, path).apply {
            parentFile.mkdirs()
            writeText("test book")
        }
    }
}
