package com.android.appmanager.feature.conditiondatafetcher

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SavedTagsTest {
    private val id = TagId("Mifare Classic", "00 ab 12 34")
    private val tag = SavedTag("/ext/nfc/demo.nfc", id)
    private val condition = NfcCondition(listOf(id))

    @Test fun matchesAnyByTypeAndBytes() = runBlocking {
        val feature = SavedTagsFeature.nfc {
            assertEquals(TagKind.NFC, it)
            SavedTagsData(listOf(tag))
        }
        val other = TagId("UID", id.hex)
        val short = TagId(id.type, "ab1234")
        assertEquals(ConditionResult.False, feature.isMeetsCondition(NfcCondition(listOf(other, short))))
        val same = TagId(" mifare classic ", "00:AB:12:34")
        assertEquals(ConditionResult.True, feature.isMeetsCondition(NfcCondition(listOf(other, same))))
    }

    @Test fun missingSourceAndEmptyConditions() = runBlocking {
        val feature = SavedTagsFeature.nfc(null)
        assertNull(feature.getData())
        assertEquals(ConditionResult.False, feature.isMeetsCondition(NfcCondition(emptyList())))
        assertEquals(ConditionResult.Unknown(UnknownReason.SOURCE_UNAVAILABLE), feature.isMeetsCondition(condition))
    }

    @Test fun emptyDirectoryAndReadFailureDiffer() = runBlocking {
        val feature = SavedTagsFeature.rfid {
            assertEquals(TagKind.RFID, it)
            SavedTagsData(emptyList())
        }
        val target = RfidCondition(listOf(TagId("EM4100", "0102030405")))
        assertEquals(ConditionResult.False, feature.isMeetsCondition(target))
        val failed = SavedTagsFeature.rfid { throw java.io.IOException() }
        assertEquals(ConditionResult.Unknown(UnknownReason.READ_FAILED), failed.isMeetsCondition(target))
    }

    @Test fun partialListCanOnlyProvePresence() = runBlocking {
        val feature = SavedTagsFeature.nfc { SavedTagsData(listOf(tag), complete = false) }
        assertEquals(ConditionResult.True, feature.isMeetsCondition(condition))
        assertEquals(ConditionResult.Unknown(UnknownReason.READ_FAILED),
            feature.isMeetsCondition(NfcCondition(listOf(TagId("UID", "ff")))))
    }

    @Test(expected = CancellationException::class)
    fun propagatesCancellation() {
        runBlocking { SavedTagsFeature.nfc { throw CancellationException() }.getData() }
    }
}
