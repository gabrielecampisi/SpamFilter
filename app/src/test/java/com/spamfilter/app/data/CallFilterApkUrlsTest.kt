package com.spamfilter.app.data

import com.spamfilter.app.data.providers.CallFilterApkUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallFilterApkUrlsTest {
    private fun dex(vararg parts: String): ByteArray =
        parts.joinToString("\u0000").toByteArray(Charsets.UTF_8)

    @Test
    fun buildsUrlsFromApkStrings() {
        val bytes = dex(
            "api.callfilter.app",
            "api.filtr-zvonkov.ru",
            "/iidata6",
            "/dddata",
            "-ww",
            "-ru",
            ".zip"
        )
        val r = CallFilterApkUrls.resolveFromDex(listOf(bytes), ru = false)
        assertEquals("https://api.callfilter.app", r.baseUrl)
        assertEquals("iidata6-ww.zip", r.mainFile)
        assertEquals("dddata-ww.zip", r.deltaFile)
        assertEquals("https://api.callfilter.app/iidata6-ww.zip", r.mainUrl)
        assertEquals("https://api.callfilter.app/dddata-ww.zip", r.deltaUrl)

        val ruRes = CallFilterApkUrls.resolveFromDex(listOf(bytes), ru = true)
        assertEquals("iidata6-ru.zip", ruRes.mainFile)
        assertEquals("dddata-ru.zip", ruRes.deltaFile)
    }

    @Test
    fun usesOnlyHostFoundInApk() {
        val bytes = dex("api.filtr-zvonkov.ru", "/iidata6", "-ww", ".zip")
        val r = CallFilterApkUrls.resolveFromDex(listOf(bytes), ru = false)
        assertEquals("https://api.filtr-zvonkov.ru/iidata6-ww.zip", r.mainUrl)
        assertNull(r.deltaUrl)
    }

    @Test
    fun missingStringsGiveNull() {
        val r = CallFilterApkUrls.resolveFromDex(listOf(dex("com.example.app")), ru = false)
        assertNull(r.baseUrl)
        assertNull(r.mainUrl)
        assertNull(r.deltaUrl)
        assertNull(CallFilterApkUrls.resolveFromDex(emptyList(), ru = false).baseUrl)
    }
}
