package com.spamfilter.app.data

import com.spamfilter.app.data.providers.CallFilterOfflineDb
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveValidationTest {
    private fun archive(validSecond: Boolean): File {
        val file = File.createTempFile("archive-test", ".zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            for (index in 0..1) {
                val data = ByteArray(7 + 6 * 2000).also { Random(index.toLong()).nextBytes(it) }
                data[0] = if (index == 1 && !validSecond) 0 else 90
                data[1] = 73; data[2] = 0xd0.toByte(); data[3] = 7; data[4] = 0; data[5] = 0; data[6] = 4
                zip.putNextEntry(ZipEntry("db39$index.zdata"))
                zip.write(data); zip.closeEntry()
            }
        }
        return file
    }
    @Test fun allEntriesMustBeValidNotJustFirst() {
        val valid = archive(true)
        val invalid = archive(false)
        try {
            assertTrue(CallFilterOfflineDb.validateArchive(valid, true))
            assertFalse(CallFilterOfflineDb.validateArchive(invalid, true))
        } finally { valid.delete(); invalid.delete() }
    }
    @Test fun customCompleteCannotUseUnrelatedPublicDelta() {
        assertNull(CallFilterOfflineDb.deltaFor("https://example.test/other.zip"))
        assertEquals("https://example.test/dddata-ww.zip", CallFilterOfflineDb.deltaFor("https://example.test/iidata6-ww.zip"))
    }
}
