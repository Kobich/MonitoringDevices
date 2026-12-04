package com.android.appmanager.feature.filemanager.data.repository

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.android.appmanager.feature.filemanager.FileManagerFolders
import com.android.appmanager.feature.filemanager.data.source.ExternalDocumentSource
import com.android.appmanager.feature.filemanager.data.source.InternalFileSource
import com.android.appmanager.feature.filemanager.domain.model.FileEntry
import com.android.appmanager.feature.filemanager.domain.model.StoragePath
import com.android.appmanager.feature.filemanager.domain.model.TransferSummary
import com.android.appmanager.feature.filemanager.util.mimeTypeOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Files under [rootDirectory]. All methods may throw [IOException]. */
internal class FileStorageRepository @AssistedInject constructor(
    @Assisted("root") rootDirectory: File,
    @Assisted("parent") storageParent: File,
    @Assisted folders: FileManagerFolders,
    private val documentSource: ExternalDocumentSource
) {
    private val internalSource = InternalFileSource(rootDirectory, folders, storageParent)
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun exists(path: StoragePath): Boolean = io {
        internalSource.isReserved(path) || internalSource.resolve(path).exists()
    }

    suspend fun isDirectory(path: StoragePath): Boolean = io {
        internalSource.resolveIfAccessible(path)?.isDirectory == true
    }

    suspend fun fileOf(path: StoragePath): File = io {
        internalSource.resolve(path).also { file ->
            if (!file.isFile) throw IOException("$path is not a file")
        }
    }

    /** Unsorted. */
    suspend fun list(directory: StoragePath): List<FileEntry> = io {
        children(directory).map { (path, file) -> file.toFileEntry(path) }
    }

    suspend fun createDirectory(path: StoragePath): Unit = io {
        if (internalSource.isReserved(path) || !internalSource.resolve(path).mkdir()) {
            throw IOException("Can't create folder $path")
        }
    }

    suspend fun delete(path: StoragePath): Unit = io {
        deleteTree(path)
    }

    private fun deleteTree(path: StoragePath) {
        val file = internalSource.resolveForDeletion(path)
        if (file.isDirectory) {
            val names = file.list() ?: throw IOException("Can't read folder $path")
            names.forEach { name -> deleteTree(path.child(name)) }
        }
        if (!file.delete() && file.exists()) throw IOException("Can't delete $path")
    }

    /** Name clashes are resolved as `name (1).ext`. */
    suspend fun importFiles(
        sources: List<Uri>,
        destination: StoragePath
    ): TransferSummary = io {
        val directory = internalSource.resolve(destination)
        sources.forEach { uri ->
            coroutineContext.ensureActive()
            val name = documentSource.displayName(uri) ?: uri.lastPathSegment ?: "file"
            copyDocumentToFile(uri, internalSource.uniqueChild(directory, name))
        }
        TransferSummary(files = sources.size, directories = 0)
    }

    /** Into a new folder inside [destination]. */
    suspend fun importDirectory(
        sourceTree: Uri,
        destination: StoragePath
    ): TransferSummary = io {
        val tree = documentSource.tree(sourceTree)
        val target = internalSource.uniqueChild(
            directory = internalSource.resolve(destination),
            rawName = tree.name ?: "folder"
        )
        val counter = TransferCounter()

        try {
            target.mkdirOrThrow()
            counter.directories++
            copyDocumentTree(tree, target, counter)
        } catch (error: Throwable) {
            target.deleteRecursively()
            throw error
        }
        counter.toSummary()
    }

    /** A document created for the export is removed if it fails; one the user chose to replace is kept. */
    suspend fun exportFile(path: StoragePath, destination: Uri): Unit = io {
        val isNewDocument = !documentSource.hasContent(destination)
        try {
            internalSource.resolve(path).inputStream().use { input ->
                documentSource.openOutput(destination).use { output -> input.copyTo(output) }
            }
        } catch (error: Throwable) {
            if (isNewDocument) documentSource.deleteSingle(destination)
            throw error
        }
    }

    /** Items created before a failure are removed. */
    suspend fun exportToDirectory(
        paths: List<StoragePath>,
        destinationTree: Uri
    ): TransferSummary = io {
        val tree = documentSource.tree(destinationTree)
        val counter = TransferCounter()
        val createdItems = mutableListOf<DocumentFile>()

        try {
            paths.forEach { path ->
                coroutineContext.ensureActive()
                exportItem(path, tree, counter) { item -> createdItems += item }
            }
        } catch (error: Throwable) {
            createdItems.forEach { item -> runCatching { item.delete() } }
            throw error
        }
        counter.toSummary()
    }

    private suspend fun copyDocumentTree(
        source: DocumentFile,
        target: File,
        counter: TransferCounter
    ) {
        source.listFiles().forEach { child ->
            coroutineContext.ensureActive()
            val childTarget = internalSource.uniqueChild(target, child.name ?: "unnamed")
            when {
                child.isDirectory -> {
                    childTarget.mkdirOrThrow()
                    counter.directories++
                    copyDocumentTree(child, childTarget, counter)
                }

                child.isFile -> {
                    copyDocumentToFile(child.uri, childTarget)
                    counter.files++
                }
            }
        }
    }

    /** [onCreated] receives the created top-level item. */
    private suspend fun exportItem(
        path: StoragePath,
        target: DocumentFile,
        counter: TransferCounter,
        onCreated: (DocumentFile) -> Unit = {}
    ) {
        val source = internalSource.resolve(path)
        if (source.isDirectory) {
            val directory = target.createDirectoryOrThrow(source.name)
            onCreated(directory)
            counter.directories++

            children(path).forEach { (child, _) ->
                coroutineContext.ensureActive()
                exportItem(child, directory, counter)
            }
        } else {
            val document = target.createFile(mimeTypeOf(source.name), source.name)
                ?: throw IOException("Can't create ${source.name} in the selected folder")
            onCreated(document)
            source.inputStream().use { input ->
                documentSource.openOutput(document.uri).use { output -> input.copyTo(output) }
            }
            counter.files++
        }
    }

    private fun children(path: StoragePath): List<Pair<StoragePath, File>> {
        val names = internalSource.resolve(path).list() ?: throw IOException("Can't read folder $path")
        return names.mapNotNull { name ->
            val child = path.child(name)
            internalSource.resolveIfAccessible(child)?.let { file -> child to file }
        }
    }

    private fun copyDocumentToFile(source: Uri, target: File) {
        if (!target.createNewFile()) throw IOException("Can't create file ${target.name}")
        try {
            documentSource.openInput(source).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(ioDispatcher) { block() }

    private class TransferCounter(
        var files: Int = 0,
        var directories: Int = 0
    ) {
        fun toSummary() = TransferSummary(files = files, directories = directories)
    }

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("root") rootDirectory: File,
            @Assisted("parent") storageParent: File,
            folders: FileManagerFolders
        ): FileStorageRepository
    }
}

private fun File.toFileEntry(path: StoragePath): FileEntry {
    val isDirectory = isDirectory
    return FileEntry(
        path = path,
        name = name,
        isDirectory = isDirectory,
        sizeBytes = if (isDirectory) 0L else length(),
        childCount = if (isDirectory) list()?.size ?: 0 else 0,
        lastModifiedMillis = lastModified()
    )
}

private fun File.mkdirOrThrow() {
    if (!mkdir()) throw IOException("Can't create folder $name")
}

private fun DocumentFile.createDirectoryOrThrow(name: String): DocumentFile {
    return createDirectory(name) ?: throw IOException("Can't create folder $name in the selected location")
}
