package com.engboost.monitoringdevices.featuretest

import com.android.appmanager.feature.conditiondatafetcher.SavedTag
import com.android.appmanager.feature.conditiondatafetcher.SavedTagsData
import com.android.appmanager.feature.conditiondatafetcher.SavedTagsProvider
import com.android.appmanager.feature.conditiondatafetcher.TagId
import com.android.appmanager.feature.conditiondatafetcher.TagKind
import dev.flipper.api.Flipper
import dev.flipper.api.model.BleConnectionState
import dev.flipper.api.model.RpcStatus
import dev.flipper.api.model.StorageEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class FlipperSavedTags(private val client: Flipper) : SavedTagsProvider {
    private val lock = Mutex()

    private fun address(): String? {
        if (client.rpcStatus.value != RpcStatus.ACTIVE) return null
        return (client.connection.value as? BleConnectionState.Connected)?.device?.address
    }

    override suspend fun read(kind: TagKind): SavedTagsData? {
        val device = address() ?: return null
        return lock.withLock {
            withContext(Dispatchers.IO) {
                readDirectory(kind, { client.listFiles(it, expectedDeviceAddress = device) }) { path, size ->
                    val buffer = ByteArrayOutputStream()
                    val result = client.downloadFile(path, buffer, expectedDeviceAddress = device) { progress ->
                        check(progress.totalBytes == size) { "File changed during inventory" }
                    }
                    check(result.bytesTransferred == size && buffer.size().toLong() == size)
                    buffer.toString("UTF-8")
                }.takeIf { address() == device }
            }
        }
    }
}

private const val MAX_FILE_SIZE = 1024L * 1024

internal suspend fun readDirectory(
    kind: TagKind,
    list: suspend (String) -> List<StorageEntry>,
    download: suspend (String, Long) -> String
): SavedTagsData {
    val (root, extension) = when (kind) {
        TagKind.NFC -> "/ext/nfc" to ".nfc"
        TagKind.RFID -> "/ext/lfrfid" to ".rfid"
    }
    val directories = ArrayDeque<String>()
    directories.add(root)
    val tags = mutableListOf<SavedTag>()
    var complete = true

    suspend fun <T> attempt(operation: suspend () -> T): T? = try {
        currentCoroutineContext().ensureActive()
        operation()
    } catch (error: CancellationException) {
        throw error
    } catch (error: SecurityException) {
        throw error
    } catch (_: Exception) {
        complete = false
        null
    }

    while (directories.isNotEmpty()) {
        val directory = directories.removeFirst()
        val entries = if (directory == root) list(root) else attempt { list(directory) } ?: continue
        for (entry in entries) {
            val name = entry.name
            if (!entry.isDirectory && !name.endsWith(extension, ignoreCase = true)) continue
            if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name) {
                complete = false
                continue
            }
            val path = "$directory/$name"
            if (entry.isDirectory) {
                directories.add(path)
            } else {
                attempt {
                    require(entry.sizeBytes in 1..MAX_FILE_SIZE)
                    val id = parseId(kind, download(path, entry.sizeBytes))
                    tags.add(SavedTag(path, id))
                }
            }
        }
    }
    return SavedTagsData(tags, complete)
}

private fun parseId(kind: TagKind, text: String): TagId {
    val (format, type, value) = when (kind) {
        TagKind.NFC -> Triple("Flipper NFC device", "Device type", "UID")
        TagKind.RFID -> Triple("Flipper RFID key", "Key type", "Data")
    }
    val fields = mutableMapOf<String, String>()
    for (line in text.lineSequence()) {
        val key = line.substringBefore(':').trim()
        if (key == "Filetype" || key == type || key == value) {
            require(fields.put(key, line.substringAfter(':', "").trim()) == null)
        }
    }
    require(fields["Filetype"] == format)
    return TagId(fields.getValue(type), fields.getValue(value))
}
