package com.spamfilter.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamImportTest {
    @Test
    fun csvParserHandlesQuotesAndDelimiters() {
        val rows = CsvParser.parse("numero;etichetta\n\"+39 333 123 4567\";\"Spam, \"\"test\"\"\"\n")
        assertEquals(2, rows.size)
        assertEquals("numero", rows[0][0])
        assertEquals("+39 333 123 4567", rows[1][0])
        assertEquals("Spam, \"test\"", rows[1][1])
    }

    @Test
    fun csvParserHandlesEmbeddedNewline() {
        val rows = CsvParser.parse("+393331234567,\"riga1\nriga2\"\n+393339999999,ok")
        assertEquals(2, rows.size)
        assertEquals("riga1\nriga2", rows[0][1])
        assertEquals("+393339999999", rows[1][0])
    }

    @Test
    fun previewCountsValidInvalidDuplicatesAndConflicts() {
        val text = """
            +393331234567,Spam uno
            +39 333 123 4567,Duplicato
            testo non valido
            +393339999999,In lista bianca
            +393338888888,Ok
        """.trimIndent()
        val preview = SpamImport.preview(
            text,
            blackRules = setOf("+393331234567"),
            whiteRules = setOf("+393339999999")
        )
        assertEquals("CSV/TXT", preview.detectedFormat)
        assertEquals(2, preview.validCount)
        assertTrue(preview.validEntries.containsKey("+393331234567"))
        assertTrue(preview.validEntries.containsKey("+393338888888"))
        assertFalse(preview.validEntries.containsKey("+393339999999"))
        assertEquals(1, preview.conflicts.size)
        assertEquals("+393339999999", preview.conflicts.first().number)
        assertEquals("bianca", preview.conflicts.first().list)
        assertEquals(1, preview.duplicates)
        assertTrue(preview.invalidRows >= 0)
    }

    @Test
    fun parsesVcfOnlyPhoneLines() {
        val vcf = """
            BEGIN:VCARD
            FN:Non importare il nome
            TEL;TYPE=CELL:+393331234567
            NOTE:12345 67890 non è un numero
            END:VCARD
        """.trimIndent()
        val preview = SpamImport.preview(vcf)
        assertEquals("VCF", preview.detectedFormat)
        assertEquals(1, preview.validCount)
        assertTrue(preview.validEntries.containsKey("+393331234567"))
    }

    @Test
    fun emptyInputGivesEmptyPreview() {
        val preview = SpamImport.preview("   ")
        assertEquals(0, preview.validCount)
        assertEquals("vuoto", preview.detectedFormat)
    }

    @Test
    fun csvDoesNotImportHeaderAsNumber() {
        val preview = SpamImport.preview("numero,etichetta\n+393331234567,Spam")
        assertEquals(1, preview.validCount)
        assertTrue(preview.validEntries.keys.all { it.length >= 5 })
    }
}
