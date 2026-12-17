package com.engboost.monitoringdevices.featuretest

import com.android.appmanager.feature.conditiondatafetcher.TagId
import com.android.appmanager.feature.conditiondatafetcher.TagKind
import dev.flipper.api.model.StorageEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FlipperSavedTagsTest {
    private fun file(name: String) = StorageEntry(name, false, 100)

    @Test fun nestedNfcSkipsShadowAndOtherFormats() = runBlocking {
        val data = readDirectory(TagKind.NFC, { path ->
            when (path) {
                "/ext/nfc" -> listOf(StorageEntry("folder", true, 0), file("a.shd"), file("b.rfid"))
                "/ext/nfc/folder" -> listOf(file("a.NFC"))
                else -> error(path)
            }
        }) { path, _ ->
            assertEquals("/ext/nfc/folder/a.NFC", path)
            "Filetype: Flipper NFC device\r\nVersion: 4\r\n# UID\r\nDevice type: UID\r\nUID: 01 02 03 04\r\n"
        }
        assertTrue(data.complete)
        assertEquals(TagId("UID", "01 02 03 04"), data.tags.single().id)
    }

    @Test fun retainsGoodRfidFilesOnPartialFailure() = runBlocking {
        val data = readDirectory(TagKind.RFID, { path ->
            assertEquals("/ext/lfrfid", path)
            listOf(file("bad.rfid"), file("broken.rfid"), file("../escape.rfid"), file("good.rfid"))
        }) { path, _ ->
            when (path) {
                "/ext/lfrfid/bad.rfid" -> "Filetype: Flipper RFID key\nKey type: EM4100\nData: 123"
                "/ext/lfrfid/broken.rfid" -> throw java.io.IOException()
                "/ext/lfrfid/good.rfid" -> "Filetype: Flipper RFID key\nVersion: 1\nKey type: EM4100\nData: 01 02 03 04 05"
                else -> throw AssertionError(path)
            }
        }
        assertFalse(data.complete)
        assertEquals(TagId("EM4100", "01 02 03 04 05"), data.tags.single().id)
    }
}
