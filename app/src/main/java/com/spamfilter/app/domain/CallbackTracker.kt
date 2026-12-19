package com.spamfilter.app.domain

/**
 * Memoria temporanea delle chiamate in arrivo, con scadenza e dimensione massima.
 * Non cresce senza limite e non contiene dati persistenti.
 */
class CallbackTracker(
    private val windowMs: Long = 5 * 60 * 1000L,
    private val maxAgeMs: Long = 24 * 3600 * 1000L,
    private val maxEntries: Int = 200
) {
    private val entries = object : LinkedHashMap<String, ArrayDeque<Long>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArrayDeque<Long>>?): Boolean {
            return size > maxEntries
        }
    }

    /**
     * Registra una chiamata in arrivo.
     * Restituisce true se esiste già una chiamata dello stesso numero nella finestra.
     */
    @Synchronized
    fun noteIncoming(key: String, now: Long): Boolean {
        if (key.isBlank()) return false
        pruneInternal(now)
        val deque = entries.getOrPut(key) { ArrayDeque() }
        val repeat = deque.any { now - it <= windowMs }
        deque.addLast(now)
        while (deque.isNotEmpty() && now - deque.first() > maxAgeMs) deque.removeFirst()
        if (deque.isEmpty()) entries.remove(key)
        return repeat
    }

    @Synchronized
    fun isRepeat(key: String, now: Long): Boolean {
        if (key.isBlank()) return false
        val deque = entries[key] ?: return false
        return deque.any { now - it in 0..windowMs }
    }

    @Synchronized
    fun prune(now: Long) = pruneInternal(now)

    @Synchronized
    fun size(): Int = entries.size

    private fun pruneInternal(now: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val deque = iterator.next().value
            while (deque.isNotEmpty() && now - deque.first() > maxAgeMs) deque.removeFirst()
            if (deque.isEmpty()) iterator.remove()
        }
    }
}
