package com.spamfilter.app.data.providers

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Legge l'APK di CallFilter installato sul telefono e ricava host e nomi file
 * del database offline. Fa la stessa cosa di tools/extract_callfilter_urls.py,
 * ma dentro l'app.
 *
 * L'APK CallFilter contiene: gli host "api.callfilter.app" e
 * "api.filtr-zvonkov.ru", i pezzi "/iidata6", "/dddata", "-ww", "-ru" e ".zip".
 * L'app li concatena: https://<host>/iidata6<-ww>.zip e https://<host>/dddata<-ww>.zip.
 *
 * Se l'APK non è installato o i pezzi mancano, restituisce valori null:
 * in quel caso chi chiama usa gli URL predefiniti.
 */
object CallFilterApkUrls {
    const val PACKAGE = "callfilter.app"

    /** Host noti, in ordine di preferenza. */
    private val HOSTS = listOf("api.callfilter.app", "api.filtr-zvonkov.ru")

    data class Resolved(
        val baseUrl: String? = null,
        val mainFile: String? = null,
        val deltaFile: String? = null
    ) {
        val mainUrl: String?
            get() = if (baseUrl != null && mainFile != null) "$baseUrl/$mainFile" else null
        val deltaUrl: String?
            get() = if (baseUrl != null && deltaFile != null) "$baseUrl/$deltaFile" else null
    }

    /** Legge l'APK installato di CallFilter. Non usa la rete. */
    fun resolve(context: Context): Resolved {
        val dexFiles = readDexFiles(context)
        if (dexFiles.isEmpty()) return Resolved()
        return resolveFromDex(dexFiles, isRu())
    }

    /** Legge un APK scelto dall'utente (file locale). Non usa la rete. */
    fun resolveFromFile(file: File): Resolved {
        if (!file.isFile) return Resolved()
        val dexFiles = readDexFromZip(file)
        if (dexFiles.isEmpty()) return Resolved()
        return resolveFromDex(dexFiles, isRu())
    }

    private fun isRu(): Boolean =
        Locale.getDefault().country.equals("RU", ignoreCase = true)

    /** Parte senza Android: analizza i byte dei dex e compone gli URL. */
    fun resolveFromDex(dexFiles: List<ByteArray>, ru: Boolean): Resolved {
        val all = dexFiles.reduceOrNull { a, b ->
            val out = ByteArray(a.size + b.size)
            System.arraycopy(a, 0, out, 0, a.size)
            System.arraycopy(b, 0, out, a.size, b.size)
            out
        } ?: return Resolved()

        val host = HOSTS.firstOrNull { contains(all, it) }
        if (host == null) return Resolved()

        val hasIidata = contains(all, "/iidata6") || contains(all, "iidata6")
        val hasDddata = contains(all, "/dddata") || contains(all, "dddata")
        val hasZip = contains(all, ".zip")
        val hasWw = contains(all, "-ww")
        val hasRu = contains(all, "-ru")
        val suffix = if (ru && hasRu) "-ru" else if (hasWw || !ru) "-ww" else "-ru"

        val mainFile = if (hasIidata && hasZip) "iidata6$suffix.zip" else null
        val deltaFile = if (hasDddata && hasZip) "dddata$suffix.zip" else null
        return Resolved("https://$host", mainFile, deltaFile)
    }

    /** Verifica se il file esiste sul server (richiesta HEAD, senza scaricarlo). */
    fun exists(url: String, timeoutMs: Int = 8_000): Boolean {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SpamFilter/1.0")
            }
            try {
                conn.responseCode in 200..299
            } finally {
                runCatching { conn.disconnect() }
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun contains(data: ByteArray, text: String): Boolean {
        val pat = text.toByteArray(Charsets.UTF_8)
        if (pat.isEmpty() || pat.size > data.size) return false
        var i = 0
        val last = data.size - pat.size
        while (i <= last) {
            if (data[i] == pat[0]) {
                var j = 1
                while (j < pat.size && data[i + j] == pat[j]) j++
                if (j == pat.size) return true
            }
            i++
        }
        return false
    }

    private fun readDexFiles(context: Context): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val info = try {
            context.packageManager.getPackageInfo(PACKAGE, 0)
        } catch (_: Throwable) {
            return out
        }
        val ai = info.applicationInfo ?: return out
        val paths = ArrayList<String>()
        ai.sourceDir?.let { paths.add(it) }
        ai.splitSourceDirs?.let { paths.addAll(it) }
        for (path in paths.distinct()) {
            if (!File(path).isFile) continue
            out.addAll(readDexFromZip(File(path)))
        }
        return out
    }

    private fun readDexFromZip(apk: File): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        try {
            ZipFile(apk).use { zip ->
                for (entry in zip.entries()) {
                    val name = entry.name
                    if (!name.startsWith("classes") || !name.endsWith(".dex")) continue
                    if (entry.size <= 0 || entry.size > 64L * 1024 * 1024) continue
                    out.add(zip.getInputStream(entry).use { it.readBytes() })
                }
            }
        } catch (_: Throwable) {
            // APK non leggibile.
        }
        return out
    }
}
