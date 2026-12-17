package com.android.appmanager.feature.conditiondatafetcher

import kotlinx.coroutines.CancellationException

/** NFC: Device type + UID. LF RFID: Key type + Data. */
data class TagId(val type: String, val hex: String) {
    internal val normalizedType = type.trim().lowercase()
    internal val normalizedHex = hex.filterNot { it.isWhitespace() || it == ':' || it == '-' }.uppercase()

    init {
        require(normalizedType.isNotEmpty()) { "Tag type is required" }
        require(normalizedHex.isNotEmpty() && normalizedHex.length % 2 == 0 &&
            normalizedHex.all { it in '0'..'9' || it in 'A'..'F' }) { "Expected hexadecimal bytes" }
    }
}

data class SavedTag(val path: String, val id: TagId)

data class SavedTagsData(val tags: List<SavedTag>, val complete: Boolean = true) : DataType

enum class TagKind { NFC, RFID }

fun interface SavedTagsProvider {
    /** Null when disconnected. A partial read must set complete to false. */
    suspend fun read(kind: TagKind): SavedTagsData?
}

class SavedTagsFeature<P : ConditionInput> private constructor(
    private val provider: SavedTagsProvider?,
    private val kind: TagKind,
    private val source: SourceId,
    private val targets: (P) -> List<TagId>
) : DataFeature<SavedTagsData>, ConditionFeature<P> {
    companion object {
        fun nfc(provider: SavedTagsProvider?) =
            SavedTagsFeature(provider, TagKind.NFC, SourceId.NFC, NfcCondition::tags)

        fun rfid(provider: SavedTagsProvider?) =
            SavedTagsFeature(provider, TagKind.RFID, SourceId.RFID, RfidCondition::tags)
    }

    override fun getId() = source

    private suspend fun read(): Reading<SavedTagsData> = try {
        provider?.read(kind)?.let { Reading.Success(it) }
            ?: Reading.Failure(UnknownReason.SOURCE_UNAVAILABLE)
    } catch (error: CancellationException) {
        throw error
    } catch (_: SecurityException) {
        Reading.Failure(UnknownReason.PERMISSION_DENIED)
    } catch (_: Exception) {
        Reading.Failure(UnknownReason.READ_FAILED)
    }

    override suspend fun getData() = read().valueOrNull()

    override suspend fun isMeetsCondition(input: P): ConditionResult {
        val wanted = targets(input).map { it.normalizedType to it.normalizedHex }.toSet()
        if (wanted.isEmpty()) return ConditionResult.False
        return when (val result = read()) {
            is Reading.Failure -> ConditionResult.Unknown(result.reason)
            is Reading.Success -> when {
                result.value.tags.any { (it.id.normalizedType to it.id.normalizedHex) in wanted } ->
                    ConditionResult.True
                result.value.complete -> ConditionResult.False
                else -> ConditionResult.Unknown(UnknownReason.READ_FAILED)
            }
        }
    }
}
