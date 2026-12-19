package com.spamfilter.app.data.providers

import android.content.Context
import com.spamfilter.app.data.Prefs
import com.spamfilter.app.data.DownloadMonitor
import com.spamfilter.app.data.Rules
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

/**
 * Database offline di CallFilter (iidata6-ww.zip, circa 31 MB).
 *
 * Lo zip pubblico contiene file db<prefisso>.zdata, uno per prefisso del numero.
 * Formato zdata: "ZI", conteggio record (4 byte, little endian), versione (1 byte),
 * poi record da 6 byte: numero (4 byte, little endian), codice area (1 byte),
 * valore (1 byte). Valore >= 100: numero segnalato; la decina è la categoria (1..8).
 * Valore < 100: numero non segnalato; la decina è la categoria (1..8).
 *
 * Il file viene scaricato in background dal worker e resta valido finché non
 * arriva un aggiornamento completo. Senza file valido il provider usa la rete.
 */
object CallFilterOfflineDb {
    const val SOURCE_URL = "https://api.callfilter.app/iidata6-ww.zip"
    const val DELTA_URL = "https://api.callfilter.app/dddata-ww.zip"
    private const val ZIP_NAME = "callfilter-iidata6-ww.zip"
    private const val DELTA_ZIP_NAME = "callfilter-dddata-ww.zip"
    private const val DELTA_FILE_NAME = "dddata-ww.zip"
    private const val MIN_ZIP_BYTES = 5L * 1024 * 1024
    private const val MAX_ZIP_BYTES = 120L * 1024 * 1024
    private const val MIN_DELTA_BYTES = 5L * 1024
    private const val MAX_DELTA_BYTES = 10L * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    data class DbEntry(val blocked: Boolean, val category: Int?)

    data class UpdateResult(val ok: Boolean, val error: String? = null)

    sealed class Lookup {
        /** Database non disponibile o non valido: usare la rete. */
        object NotReady : Lookup()
        /** Database consultato: il numero non è segnalato. */
        object NotFound : Lookup()
        data class Found(val blocked: Boolean, val category: Int?) : Lookup()
    }

    fun file(context: Context): File = File(context.filesDir, ZIP_NAME)

    fun deltaFile(context: Context): File = File(context.filesDir, DELTA_ZIP_NAME)

    /** URL del file completo: quello impostato dall'utente se valido, altrimenti il predefinito. */
    fun sourceUrl(context: Context): String {
        val custom = Prefs(context).callfilterOfflineUrl
        return if (custom.startsWith("https://")) custom else SOURCE_URL
    }

    /** URL del file delta: nella stessa cartella del file completo, se ha il nome standard. */
    fun deltaUrl(context: Context): String? = deltaFor(sourceUrl(context))

    fun deltaFor(base: String): String? {
        val cut = base.lastIndexOf('/')
        return if (cut > 0 && base.substring(cut + 1) == "iidata6-ww.zip") {
            base.substring(0, cut + 1) + DELTA_FILE_NAME
        } else {
            null // Non associare il delta pubblico a un completo di provenienza ignota.
        }
    }

    /** Controlla che il file esista sul server. Restituisce null se manca. */
    private fun pickUrl(context: Context, delta: Boolean): String? {
        val url = (if (delta) deltaUrl(context) else sourceUrl(context)) ?: return null
        return if (CallFilterApkUrls.exists(url)) url else null
    }

    data class ApkAnalysis(
        val mainUrl: String?,
        val deltaUrl: String?,
        val mainExists: Boolean,
        val deltaExists: Boolean,
        val mainUpdated: Boolean,
        val deltaUpdated: Boolean,
        val error: String? = null,
        val deltaError: String? = null
    )

    /** Analisi manuale: legge l'APK CallFilter e controlla se i file esistono. Non scarica. */
    fun analyzeApk(
        context: Context,
        resolved: CallFilterApkUrls.Resolved? = null
    ): ApkAnalysis {
        val r = resolved ?: CallFilterApkUrls.resolve(context)
        val mainUrl = r.mainUrl
        val deltaUrl = r.deltaUrl
        if (mainUrl == null) {
            return ApkAnalysis(null, null, false, false, false, false)
        }
        val mainExists = CallFilterApkUrls.exists(mainUrl)
        val deltaExists = deltaUrl?.let { CallFilterApkUrls.exists(it) } ?: false
        return ApkAnalysis(mainUrl, deltaUrl, mainExists, deltaExists, false, false)
    }

    /** Scarica completo e delta dagli URL già verificati. */
    fun downloadFromUrls(
        context: Context,
        mainUrl: String,
        deltaUrl: String?,
        deltaExists: Boolean,
        onProgress: (String, Long, Long) -> Unit = { _, _, _ -> },
        onFinished: (String, UpdateResult) -> Unit = { _, _ -> }
    ): ApkAnalysis = updatePair(context, mainUrl, deltaUrl.takeIf { deltaExists }, onProgress, onFinished)

    fun isDeltaReady(context: Context): Boolean =
        deltaFile(context).let { it.isFile && it.length() >= MIN_DELTA_BYTES }

    fun isReady(context: Context): Boolean =
        file(context).let { it.isFile && it.length() >= MIN_ZIP_BYTES }

    fun updatedAt(context: Context): Long =
        file(context).takeIf { it.isFile }?.lastModified() ?: 0L

    /**
     * Conta le voci dell'archivio locale (somma dei conteggi nei file zdata).
     * Il risultato viene memorizzato e ricalcolato solo se il file cambia.
     */
    fun recordCount(context: Context): Int {
        if (!isReady(context)) return 0
        val f = file(context)
        val prefs = Prefs(context)
        val updated = f.lastModified()
        if (prefs.callfilterOfflineCount > 0 && prefs.callfilterOfflineCountAt == updated) {
            return prefs.callfilterOfflineCount
        }
        val total = try {
            ZipFile(f).use { zip ->
                var sum = 0L
                val head = ByteArray(7)
                for (entry in zip.entries()) {
                    val name = entry.name
                    if (!name.startsWith("db") || !name.endsWith(".zdata")) continue
                    val n = zip.getInputStream(entry).use { input ->
                        var got = 0
                        while (got < 7) {
                            val r = input.read(head, got, 7 - got)
                            if (r < 0) break
                            got += r
                        }
                        got
                    }
                    if (n < 7) continue
                    if (head[0] != 'Z'.code.toByte() || head[1] != 'I'.code.toByte()) continue
                    if ((head[6].toInt() and 0xff) < 4) continue
                    sum += le32(head, 2)
                }
                sum.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
        } catch (_: Throwable) {
            0
        }
        if (total > 0) {
            prefs.callfilterOfflineCount = total
            prefs.callfilterOfflineCountAt = updated
        }
        return total
    }

    /** Cerca il numero nel database locale. Non usa la rete. */
    fun lookup(context: Context, e164: String): Lookup = synchronized(publicationLock) {
        lookupCurrent(context, e164)
    }

    private fun lookupCurrent(context: Context, e164: String): Lookup {
        val digits = Rules.digits(e164)
        if (digits.length < 6) return Lookup.NotFound
        val f = file(context)
        if (!f.isFile || f.length() < MIN_ZIP_BYTES) return Lookup.NotReady
        // Prima il delta (aggiornamenti recenti): se contiene il numero, vince.
        val df = deltaFile(context)
        if (df.isFile && df.length() >= MIN_DELTA_BYTES) {
            val fromDelta = try {
                ZipFile(df).use { zip -> lookupDelta(zip, digits) }
            } catch (_: Throwable) {
                null
            }
            if (fromDelta is Lookup.Found) return fromDelta
        }
        return try {
            ZipFile(f).use { zip -> lookup(zip, digits) }
        } catch (_: Throwable) {
            Lookup.NotReady
        }
    }

    /** Cerca il numero nel delta: il file ha il prefisso di 3 cifre (es. db390.zdata). */
    fun lookupDelta(zip: ZipFile, digits: String): Lookup {
        if (digits.length < 10) return Lookup.NotFound
        val entry = zip.getEntry("db${digits.take(3)}.zdata") ?: return Lookup.NotFound
        val bytes = readZdata(zip, entry) ?: return Lookup.NotReady
        val hit = findInZdata(bytes, digits) ?: return Lookup.NotFound
        return Lookup.Found(hit.blocked, hit.category)
    }

    /** Cerca il numero nello zip aperto, partendo dal prefisso più lungo (6..3 cifre). */
    fun lookup(zip: ZipFile, digits: String): Lookup {
        if (digits.length < 6) return Lookup.NotFound
        for (len in 6 downTo 3) {
            if (digits.length <= len) continue
            val prefix = digits.substring(0, len)
            if (!prefix.all { it.isDigit() }) continue
            val entry = zip.getEntry("db$prefix.zdata") ?: continue
            val bytes = readZdata(zip, entry) ?: return Lookup.NotReady
            val hit = findInZdata(bytes, digits) ?: continue
            return Lookup.Found(hit.blocked, hit.category)
        }
        return Lookup.NotFound
    }

    /** Interpreta il valore di un record: bloccato e categoria 1..8. */
    fun decodeValue(value: Int): DbEntry {
        val v = value and 0xff
        val blocked = v >= 100
        val digit = if (blocked) (v / 10) % 10 else v / 10
        return DbEntry(blocked, digit.takeIf { it in 1..8 })
    }

    /** Cerca il numero nei byte di un file zdata. Restituisce null se assente o non valido. */
    fun findInZdata(bytes: ByteArray, digits: String): DbEntry? {
        if (bytes.size < 7) return null
        if (bytes[0] != 'Z'.code.toByte() || bytes[1] != 'I'.code.toByte()) return null
        val version = bytes[6].toInt() and 0xff
        if (version < 4) return null
        val count = le32(bytes, 2)
        val available = ((bytes.size - 7) / 6).toLong()
        val n = minOf(count, available)
        if (n <= 0) return null

        val sub = if (digits.length < 10) digits else digits.substring(3)
        val key = sub.take(9)
        if (key.isEmpty() || !key.all { it.isDigit() }) return null
        val target = key.toLongOrNull() ?: return null
        if (target > 0xffffffffL) return null
        val region = regionCode(sub)

        var lo = 0L
        var hi = n
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (le32(bytes, 7 + (mid * 6).toInt()) < target) lo = mid + 1 else hi = mid
        }
        var i = lo
        while (i < n) {
            val off = 7 + (i * 6).toInt()
            if (le32(bytes, off) != target) break
            if ((bytes[off + 4].toInt() and 0xff) == region) {
                return decodeValue(bytes[off + 5].toInt() and 0xff)
            }
            i++
        }
        return null
    }

    /** Stesso calcolo del codice area usato dal formato zdata. */
    private fun regionCode(sub: String): Int = when (sub.length) {
        10 -> if (sub[0] == '0') 100 else sub.take(1).toIntOrNull() ?: 0
        11 -> {
            val last2 = sub.takeLast(2)
            when {
                last2 == "00" -> 200
                last2[0] == '0' -> 100 + (Character.digit(last2[1], 10).coerceAtLeast(0))
                else -> last2.toIntOrNull() ?: 0
            }
        }
        else -> 0
    }

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xff) or
            ((b[off + 1].toLong() and 0xff) shl 8) or
            ((b[off + 2].toLong() and 0xff) shl 16) or
            ((b[off + 3].toLong() and 0xff) shl 24)

    private val updateLock = Any()
    private val publicationLock = Any()
    private const val MAX_ZDATA_BYTES = 16 * 1024 * 1024

    private fun readZdata(zip: ZipFile, entry: java.util.zip.ZipEntry): ByteArray? {
        if (entry.size > MAX_ZDATA_BYTES) return null
        return zip.getInputStream(entry).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var size = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                size += n
                if (size > MAX_ZDATA_BYTES) return null
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun download(url: String, tmp: File, delta: Boolean, onVerify: () -> Unit = {}, progress: (Long, Long) -> Unit): UpdateResult {
        return try {
            require(URL(url).protocol.equals("https", true)) { "Solo HTTPS" }
            val min = if (delta) MIN_DELTA_BYTES else MIN_ZIP_BYTES
            val max = if (delta) MAX_DELTA_BYTES else MAX_ZIP_BYTES
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "SpamFilter/1.0")
                setRequestProperty("Accept", "application/zip")
            }
            try {
                val code = conn.responseCode
                if (code != 200) return UpdateResult(false, "HTTP $code")
                val length = conn.contentLengthLong
                if (length > max) return UpdateResult(false, "File troppo grande")
                var total = 0L
                progress(0, length)
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buffer = ByteArray(32 * 1024)
                        var last = 0L
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw InterruptedException()
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > max) throw IOException("File troppo grande")
                            out.write(buffer, 0, n)
                            if (total - last >= 64 * 1024) {
                                last = total
                                progress(total, length)
                            }
                        }
                        out.fd.sync()
                    }
                }
                progress(total, length)
                if (total < min || (length >= 0 && length != total)) return UpdateResult(false, "File incompleto")
                onVerify()
                val valid = validateArchive(tmp, delta)
                if (!valid) UpdateResult(false, "Archivio non valido") else UpdateResult(true)
            } finally { conn.disconnect() }
        } catch (e: Exception) {
            UpdateResult(false, e.message?.take(100) ?: e.javaClass.simpleName)
        }
    }

    fun validateArchive(tmp: File, delta: Boolean): Boolean = try {
        val min = if (delta) MIN_DELTA_BYTES else MIN_ZIP_BYTES
        val max = if (delta) MAX_DELTA_BYTES else MAX_ZIP_BYTES
        if (tmp.length() !in min..max) false else
        ZipFile(tmp).use { zip ->
            if (!delta && zip.getEntry("index.dat") == null) return@use false
            val entries = zip.entries().asSequence().filter { it.name.matches(Regex("db[0-9]+[.]zdata")) }.take(200_001).toList()
            if (entries.isEmpty() || entries.size > 200_000 || entries.map { it.name }.toSet().size != entries.size) return@use false
            var expanded = 0L
            val buffer = ByteArray(32 * 1024)
            for (entry in entries) {
                if (Thread.currentThread().isInterrupted || entry.size !in 7..MAX_ZDATA_BYTES.toLong()) return@use false
                expanded += entry.size
                if (expanded > 768L * 1024 * 1024) return@use false
                val crc = java.util.zip.CRC32()
                zip.getInputStream(entry).use inner@{ stream ->
                    val head = ByteArray(7)
                    java.io.DataInputStream(stream).readFully(head)
                    if (head[0] != 90.toByte() || head[1] != 73.toByte() ||
                        (head[6].toInt() and 255) < 4 || le32(head, 2) > (entry.size - 7) / 6L) return@inner false
                    crc.update(head)
                    var size = 7L
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > entry.size || Thread.currentThread().isInterrupted) return@inner false
                        crc.update(buffer, 0, n)
                    }
                    if (size != entry.size || crc.value != entry.crc) return@inner false
                    true
                }.let { if (!it) return@use false }
            }
            true
        }
    } catch (_: Exception) { false }

    data class Snapshot(val stream: java.io.FileInputStream, val size: Long, val modified: Long)
    /** Open both inodes under the publication lock; streaming does not stall call screening. */
    fun snapshot(context: Context): List<Snapshot?> = synchronized(publicationLock) {
        fun open(file: File): Snapshot? = if (file.isFile)
            Snapshot(file.inputStream(), file.length(), file.lastModified()) else null
        val full = open(file(context))
        try { listOf(full, if (full != null) open(deltaFile(context)) else null) }
        catch (e: Exception) { full?.stream?.close(); throw e }
    }

    /** Staged files have already been authenticated and validated before reaching publication. */
    fun restoreSnapshot(context: Context, full: File?, delta: File?): String? = synchronized(updateLock) {
        synchronized(publicationLock) publication@{
            if (full == null) return@publication null
            val result = publish(full, file(context))
            if (!result.ok) return@publication result.error ?: "Archivio completo non ripristinato"
            deltaFile(context).delete()
            if (delta != null) {
                val d = publish(delta, deltaFile(context))
                if (!d.ok) return@publication d.error ?: "Archivio delta non ripristinato"
            }
            Prefs(context).callfilterOfflineCountAt = 0
            null
        }
    }

    private fun publish(tmp: File, target: File): UpdateResult = try {
        java.nio.file.Files.move(tmp.toPath(), target.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        UpdateResult(true)
    } catch (e: Exception) {
        UpdateResult(false, "Salvataggio non riuscito: ${e.javaClass.simpleName}")
    }

    /** Download separati in parallelo; il delta viene pubblicato solo dopo il completo. */
    fun updatePair(
        context: Context,
        mainUrl: String = sourceUrl(context),
        deltaUrl: String? = deltaUrl(context),
        onProgress: (String, Long, Long) -> Unit = { _, _, _ -> },
        onFinished: (String, UpdateResult) -> Unit = { _, _ -> }
    ): ApkAnalysis = synchronized(updateLock) {
        DownloadMonitor.queue("cf_full", "iidata6-ww.zip")
        if (deltaUrl != null) DownloadMonitor.queue("cf_delta", "dddata-ww.zip")
        val mainTmp = File.createTempFile("callfilter-full-", ".tmp", context.filesDir)
        val deltaTmp = File.createTempFile("callfilter-delta-", ".tmp", context.filesDir)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val mainJob = pool.submit<UpdateResult> { download(mainUrl, mainTmp, false, { DownloadMonitor.verifying("cf_full") }) { a, b -> DownloadMonitor.progress("cf_full", a, b); onProgress("full", a, b) } }
            val deltaJob = deltaUrl?.let { url ->
                pool.submit<UpdateResult> { download(url, deltaTmp, true, { DownloadMonitor.verifying("cf_delta") }) { a, b -> DownloadMonitor.progress("cf_delta", a, b); onProgress("delta", a, b) } }
            }
            val mainDownloaded = mainJob.get()
            val deltaDownloaded = deltaJob?.get()
            val (mainResult, deltaResult) = synchronized(publicationLock) {
                val main = if (mainDownloaded.ok) publish(mainTmp, file(context)) else mainDownloaded
                val delta = if (main.ok) {
                    // Invalida il delta precedente prima di pubblicare quello scaricato insieme al nuovo completo.
                    deltaFile(context).delete()
                    if (deltaDownloaded?.ok == true) publish(deltaTmp, deltaFile(context)) else deltaDownloaded
                } else deltaDownloaded?.let { UpdateResult(false, "Completo non aggiornato; delta non applicato") }
                main to delta
            }
            DownloadMonitor.finish("cf_full", mainResult.ok, mainResult.error)
            deltaResult?.let { DownloadMonitor.finish("cf_delta", it.ok, it.error) }
            onFinished("full", mainResult)
            deltaResult?.let { onFinished("delta", it) }
            ApkAnalysis(mainUrl, deltaUrl, true, deltaUrl != null, mainResult.ok,
                deltaResult?.ok == true, mainResult.error, deltaResult?.error)
        } catch (e: Exception) {
            val error = if (e is InterruptedException) "Annullato" else "Aggiornamento interrotto: ${e.javaClass.simpleName}"
            DownloadMonitor.failPending(listOf("cf_full", "cf_delta"), error)
            ApkAnalysis(mainUrl, deltaUrl, true, deltaUrl != null, false, false, error, error)
        } finally {
            pool.shutdownNow()
            mainTmp.delete()
            deltaTmp.delete()
        }
    }

    fun update(context: Context, urlOverride: String? = null,
        onProgress: ((Long, Long) -> Unit)? = null): UpdateResult = synchronized(updateLock) {
        val tmp = File.createTempFile("callfilter-full-", ".tmp", context.filesDir)
        try {
            DownloadMonitor.queue("cf_full", "iidata6-ww.zip")
            val fetched = download(urlOverride ?: sourceUrl(context), tmp, false, { DownloadMonitor.verifying("cf_full") }) { a, b -> DownloadMonitor.progress("cf_full", a,b); onProgress?.invoke(a,b) }
            if (!fetched.ok) { DownloadMonitor.finish("cf_full", false, fetched.error); return@synchronized fetched }
            synchronized(publicationLock) {
                publish(tmp, file(context)).also { if (it.ok) deltaFile(context).delete(); DownloadMonitor.finish("cf_full", it.ok, it.error) }
            }
        } finally { tmp.delete() }
    }

    fun updateDelta(context: Context, urlOverride: String? = null,
        onProgress: ((Long, Long) -> Unit)? = null): UpdateResult = synchronized(updateLock) {
        if (!isReady(context)) return@synchronized UpdateResult(false, "Database completo mancante")
        val url = urlOverride ?: deltaUrl(context) ?: return@synchronized UpdateResult(false, "URL delta non disponibile")
        val tmp = File.createTempFile("callfilter-delta-", ".tmp", context.filesDir)
        try {
            DownloadMonitor.queue("cf_delta", "dddata-ww.zip")
            val fetched = download(url, tmp, true, { DownloadMonitor.verifying("cf_delta") }) { a, b -> DownloadMonitor.progress("cf_delta", a,b); onProgress?.invoke(a,b) }
            if (!fetched.ok) { DownloadMonitor.finish("cf_delta", false, fetched.error); return@synchronized fetched }
            synchronized(publicationLock) { publish(tmp, deltaFile(context)).also { DownloadMonitor.finish("cf_delta", it.ok, it.error) } }
        } finally { tmp.delete() }
    }
}
