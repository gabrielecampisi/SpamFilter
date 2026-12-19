package com.spamfilter.app.data

import com.spamfilter.app.data.providers.CallFilterOfflineDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class CallFilterOfflineDbTest {
    private fun le32(v: Long): ByteArray = byteArrayOf(
        (v and 0xff).toByte(),
        ((v shr 8) and 0xff).toByte(),
        ((v shr 16) and 0xff).toByte(),
        ((v shr 24) and 0xff).toByte()
    )

    private fun zdata(entries: List<Triple<Long, Int, Int>>, version: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        out.write('Z'.code)
        out.write('I'.code)
        out.write(le32(entries.size.toLong()))
        out.write(version)
        for ((num, region, value) in entries) {
            out.write(le32(num))
            out.write(region and 0xff)
            out.write(value and 0xff)
        }
        return out.toByteArray()
    }

    @Test
    fun decodeValueBlockedAndCategory() {
        assertEquals(CallFilterOfflineDb.DbEntry(true, 2), CallFilterOfflineDb.decodeValue(120))
        assertEquals(CallFilterOfflineDb.DbEntry(true, 1), CallFilterOfflineDb.decodeValue(111))
        assertEquals(CallFilterOfflineDb.DbEntry(true, 8), CallFilterOfflineDb.decodeValue(180))
        assertEquals(CallFilterOfflineDb.DbEntry(false, 3), CallFilterOfflineDb.decodeValue(30))
        assertEquals(CallFilterOfflineDb.DbEntry(false, null), CallFilterOfflineDb.decodeValue(0))
    }

    @Test
    fun findNumberInZdata() {
        val data = zdata(
            listOf(
                Triple(2701421L, 0, 80),
                Triple(279103454L, 0, 120),
                Triple(331234567L, 0, 110)
            )
        )
        assertEquals(
            CallFilterOfflineDb.DbEntry(true, 2),
            CallFilterOfflineDb.findInZdata(data, "390279103454")
        )
        assertEquals(
            CallFilterOfflineDb.DbEntry(true, 1),
            CallFilterOfflineDb.findInZdata(data, "393331234567")
        )
        assertNull(CallFilterOfflineDb.findInZdata(data, "390999999999"))
        assertNull(CallFilterOfflineDb.findInZdata(ByteArray(0), "390279103454"))
        assertNull(CallFilterOfflineDb.findInZdata(ByteArray(6), "390279103454"))
        assertNull(
            CallFilterOfflineDb.findInZdata(
                zdata(listOf(Triple(279103454L, 0, 120)), version = 3),
                "390279103454"
            )
        )
    }

    @Test
    fun lookupDeltaUsesThreeDigitPrefix() {
        val tmp = File.createTempFile("cf-delta", ".zip")
        try {
            ZipOutputStream(tmp.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("db390.zdata"))
                z.write(zdata(listOf(Triple(279103454L, 0, 130))))
                z.closeEntry()
                z.putNextEntry(ZipEntry("db393.zdata"))
                z.write(zdata(listOf(Triple(331234567L, 0, 30))))
                z.closeEntry()
                z.putNextEntry(ZipEntry("counter.dat"))
                z.write("63272".toByteArray())
                z.closeEntry()
            }
            ZipFile(tmp).use { zip ->
                assertEquals(
                    CallFilterOfflineDb.Lookup.Found(true, 3),
                    CallFilterOfflineDb.lookupDelta(zip, "390279103454")
                )
                // Valore < 100: il delta dice che il numero non è più segnalato.
                assertEquals(
                    CallFilterOfflineDb.Lookup.Found(false, 3),
                    CallFilterOfflineDb.lookupDelta(zip, "393331234567")
                )
                assertEquals(
                    CallFilterOfflineDb.Lookup.NotFound,
                    CallFilterOfflineDb.lookupDelta(zip, "390999999999")
                )
                assertEquals(
                    CallFilterOfflineDb.Lookup.NotFound,
                    CallFilterOfflineDb.lookupDelta(zip, "12345")
                )
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun lookupZipUsesLongestPrefix() {
        val tmp = File.createTempFile("cf-offline", ".zip")
        try {
            ZipOutputStream(tmp.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("db3900.zdata"))
                z.write(zdata(listOf(Triple(279103454L, 0, 80))))
                z.closeEntry()
                z.putNextEntry(ZipEntry("db39027.zdata"))
                z.write(zdata(listOf(Triple(279103454L, 0, 120))))
                z.closeEntry()
                z.putNextEntry(ZipEntry("index.dat"))
                z.write(le32(0))
                z.closeEntry()
            }
            ZipFile(tmp).use { zip ->
                assertEquals(
                    CallFilterOfflineDb.Lookup.Found(true, 2),
                    CallFilterOfflineDb.lookup(zip, "390279103454")
                )
                assertEquals(
                    CallFilterOfflineDb.Lookup.NotFound,
                    CallFilterOfflineDb.lookup(zip, "390279103455")
                )
            }
        } finally {
            tmp.delete()
        }
    }
}
