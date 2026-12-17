package com.engboost.monitoringdevices.flipper

import com.android.appmanager.feature.conditiondatafetcher.NfcData
import com.android.appmanager.feature.conditiondatafetcher.RfidData
import com.android.appmanager.feature.conditiondatafetcher.flipper.FlipperTagSource
import com.android.appmanager.feature.conditiondatafetcher.nfc.NfcTag
import com.android.appmanager.feature.conditiondatafetcher.rfid.RfidTag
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

class FlipperSavedTags(private val client: Flipper) : FlipperTagSource {
    private val lock = Mutex()

    private fun address(): String? {
        if (client.rpcStatus.value != RpcStatus.ACTIVE) return null
        return (client.connection.value as? BleConnectionState.Connected)?.device?.address
    }

    override suspend fun readNfc(): NfcData? =
        read("/ext/nfc", ".nfc", ::parseNfc)?.let { NfcData(it.tags, it.complete) }

    override suspend fun readRfid(): RfidData? =
        read("/ext/lfrfid", ".rfid", ::parseRfid)?.let { RfidData(it.tags, it.complete) }

    private suspend fun <T> read(
        root: String,
        extension: String,
        parse: (String, String) -> T
    ): DirectoryResult<T>? {
        val device = address() ?: return null
        return lock.withLock {
            withContext(Dispatchers.IO) {
                readDirectory(root, extension, parse, { client.listFiles(it, expectedDeviceAddress = device) }) { path, size ->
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

internal data class DirectoryResult<T>(val tags: List<T>, val complete: Boolean)

internal suspend fun <T> readDirectory(
    root: String,
    extension: String,
    parse: (String, String) -> T,
    list: suspend (String) -> List<StorageEntry>,
    download: suspend (String, Long) -> String
): DirectoryResult<T> {
    val directories = ArrayDeque<String>()
    directories.add(root)
    val tags = mutableListOf<T>()
    var complete = true

    suspend fun <R> attempt(operation: suspend () -> R): R? = try {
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
                    tags.add(parse(path, download(path, entry.sizeBytes)))
                }
            }
        }
    }
    return DirectoryResult(tags, complete)
}

internal fun parseNfc(path: String, text: String): NfcTag {
    val fields = parseFields(text, "Flipper NFC device", "Device type", "UID")
    return NfcTag(path, fields.getValue("Device type"), fields.getValue("UID"))
}

internal fun parseRfid(path: String, text: String): RfidTag {
    val fields = parseFields(text, "Flipper RFID key", "Key type", "Data")
    return RfidTag(path, fields.getValue("Key type"), fields.getValue("Data"))
}

private fun parseFields(text: String, format: String, type: String, value: String): Map<String, String> {
    val fields = mutableMapOf<String, String>()
    for (line in text.lineSequence()) {
        val key = line.substringBefore(':').trim()
        if (key == "Filetype" || key == type || key == value) {
            require(fields.put(key, line.substringAfter(':', "").trim()) == null)
        }
    }
    require(fields["Filetype"] == format)
    return fields
}
