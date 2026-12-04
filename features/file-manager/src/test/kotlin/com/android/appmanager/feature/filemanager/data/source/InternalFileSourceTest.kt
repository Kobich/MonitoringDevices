package com.android.appmanager.feature.filemanager.data.source

import com.android.appmanager.feature.filemanager.FileManagerFolder
import com.android.appmanager.feature.filemanager.FileManagerFolders
import com.android.appmanager.feature.filemanager.domain.model.StoragePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class InternalFileSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "storage") }
    private val source by lazy { InternalFileSource(root) }

    @Test
    fun `the root is created on first use`() {
        assertEquals(root.canonicalFile, source.resolve(StoragePath.ROOT))
        assertEquals(true, root.isDirectory)
    }

    @Test
    fun `a nested path stays inside the root`() {
        assertEquals(File(root, "Media/a.png").canonicalFile, source.resolve(StoragePath("Media/a.png")))
    }

    @Test(expected = IOException::class)
    fun `dot-dot can't leave the root`() {
        source.resolve(StoragePath("../outside.txt"))
    }

    @Test(expected = IOException::class)
    fun `a symlink can't leave the root`() {
        source.resolve(StoragePath.ROOT)
        val outside = folder.newFolder("outside")
        val link = File(root, "link").toPath()
        val created = runCatching { Files.createSymbolicLink(link, outside.toPath()) }.isSuccess
        assumeTrue("symlinks aren't available here", created)

        source.resolve(StoragePath("link/secret.txt"))
    }

    @Test
    fun `only granted feature folders can be resolved`() {
        val allowed = FileManagerFolder("allowed")
        val hidden = FileManagerFolder("hidden")
        val restricted = InternalFileSource(root, FileManagerFolders(setOf(allowed, hidden), setOf(allowed)))
        listOf("allowed", "hidden", "personal").forEach { name -> File(root, name).mkdirs() }

        assertEquals(File(root, "allowed"), restricted.resolve(StoragePath("allowed")))
        assertEquals(File(root, "personal"), restricted.resolve(StoragePath("personal")))
        assertEquals(null, restricted.resolveIfAccessible(StoragePath("hidden")))
        assertEquals(null, restricted.resolveIfAccessible(StoragePath("hidden/saved/path")))
        assertEquals(false, restricted.isReserved(StoragePath("personal/hidden")))
    }

    @Test(expected = IOException::class)
    fun `a granted feature folder cannot be deleted`() {
        val allowed = FileManagerFolder("allowed")
        val restricted = InternalFileSource(root, FileManagerFolders(setOf(allowed), setOf(allowed)))
        File(root, "allowed").mkdirs()

        assertEquals(File(root, "allowed/file.txt"), restricted.resolveForDeletion(StoragePath("allowed/file.txt")))
        restricted.resolveForDeletion(StoragePath("allowed"))
    }

    @Test
    fun `an ungranted folder name stays reserved even when it does not exist`() {
        val hidden = FileManagerFolder("hidden")
        val restricted = InternalFileSource(root, FileManagerFolders(known = setOf(hidden)))

        assertTrue(restricted.isReserved(StoragePath("hidden")))
        assertEquals("hidden (1)", restricted.uniqueChild(restricted.resolve(StoragePath.ROOT), "hidden").name)
    }

    @Test
    fun `an alias to a hidden folder cannot be resolved`() {
        val hidden = FileManagerFolder("hidden")
        val restricted = InternalFileSource(root, FileManagerFolders(known = setOf(hidden)))
        val hiddenDirectory = File(restricted.resolve(StoragePath.ROOT), "hidden").apply { mkdir() }
        val link = File(root, "alias").toPath()
        val created = runCatching { Files.createSymbolicLink(link, hiddenDirectory.toPath()) }.isSuccess
        assumeTrue("symlinks aren't available here", created)

        assertEquals(null, restricted.resolveIfAccessible(StoragePath("alias")))
        assertEquals(null, restricted.resolveIfAccessible(StoragePath("alias/secret.txt")))
    }

    @Test
    fun `a taken name gets a number before the extension`() {
        val directory = source.resolve(StoragePath.ROOT)
        File(directory, "report.pdf").createNewFile()
        File(directory, "report (1).pdf").createNewFile()
        File(directory, "notes").createNewFile()
        File(directory, ".hidden").createNewFile()

        assertEquals("report (2).pdf", source.uniqueChild(directory, "report.pdf").name)
        assertEquals("notes (1)", source.uniqueChild(directory, "notes").name)
        assertEquals(".hidden (1)", source.uniqueChild(directory, ".hidden").name)
        assertEquals("new.txt", source.uniqueChild(directory, "new.txt").name)
    }

    @Test
    fun `file names are cleaned`() {
        assertEquals("a_b_c", InternalFileSource.sanitizeFileName("a/b\\c"))
        assertEquals("tab_name", InternalFileSource.sanitizeFileName("tab\tname"))
        assertEquals("trimmed", InternalFileSource.sanitizeFileName("  trimmed  "))
        assertEquals("unnamed", InternalFileSource.sanitizeFileName(""))
        assertEquals("unnamed", InternalFileSource.sanitizeFileName(".."))
    }

    @Test
    fun `long names fit the file system limit in bytes and keep the extension`() {
        val latin = InternalFileSource.sanitizeFileName("x".repeat(300) + ".pdf")
        val cyrillic = InternalFileSource.sanitizeFileName("отчёт ".repeat(40) + ".docx")
        val emoji = InternalFileSource.sanitizeFileName("😀".repeat(100) + ".txt")

        listOf(latin, cyrillic, emoji).forEach { name -> assertTrue(name, name.toByteArray().size <= 243) }
        assertTrue(latin.endsWith("x.pdf"))
        assertTrue(cyrillic, cyrillic.startsWith("отчёт отчёт") && cyrillic.endsWith(".docx"))
        assertTrue(emoji.endsWith("😀.txt"))
        assertEquals("short.pdf", InternalFileSource.sanitizeFileName("short.pdf"))
    }

    @Test
    fun `a long taken name still fits with its number`() {
        val directory = source.resolve(StoragePath.ROOT)
        val name = "отчёт ".repeat(40) + ".docx"
        val first = source.uniqueChild(directory, name).apply { createNewFile() }
        val second = source.uniqueChild(directory, name)

        assertTrue(second.name, second.name.endsWith(" (1).docx"))
        assertTrue(second.name.toByteArray().size <= 255)
        assertTrue(second.createNewFile())
        assertEquals(first.name.removeSuffix(".docx"), second.name.removeSuffix(" (1).docx"))
    }
}
