package com.spamfilter.app.data

import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Versioned authenticated stream. Every frame, including EOF, has its own nonce and tag. */
object BackupCipher {
    private val magic = "SPAMBAK1".toByteArray(Charsets.US_ASCII)
    private const val CHUNK = 64 * 1024
    private const val ITERATIONS = 600_000
    private const val MAX_FRAMES = 32768
    private fun key(password: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }
    private fun cipher(mode: Int, key: SecretKey, prefix: ByteArray, seq: Int, size: Int): Cipher {
        val nonce = ByteBuffer.allocate(12).put(prefix).putInt(seq).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, nonce))
            updateAAD(magic)
            updateAAD(ByteBuffer.allocate(8).putInt(seq).putInt(size).array())
        }
    }
    fun encrypt(target: OutputStream, password: CharArray, write: (DataOutputStream) -> Unit) {
        require(password.size >= 12) { "Password di almeno 12 caratteri" }
        val out = DataOutputStream(BufferedOutputStream(target))
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val key = key(password, salt)
        out.write(magic); out.write(salt); out.write(prefix)
        val frame = object : OutputStream() {
            val buffer = ByteArray(CHUNK)
            var used = 0
            var seq = 0
            fun emit() {
                require(seq < MAX_FRAMES) { "Backup troppo grande" }
                out.writeInt(used)
                out.write(cipher(Cipher.ENCRYPT_MODE, key, prefix, seq++, used).doFinal(buffer, 0, used))
                used = 0
            }
            override fun write(b: Int) { buffer[used++] = b.toByte(); if (used == CHUNK) emit() }
            override fun write(b: ByteArray, off: Int, len: Int) {
                var pos = off
                var left = len
                while (left > 0) {
                    val n = minOf(left, CHUNK - used)
                    b.copyInto(buffer, used, pos, pos + n); used += n; pos += n; left -= n
                    if (used == CHUNK) emit()
                }
            }
            fun finish() { if (used > 0) emit(); emit(); out.flush(); buffer.fill(0) }
        }
        write(DataOutputStream(frame))
        frame.finish()
    }

    fun <T> decrypt(source: InputStream, password: CharArray, read: (DataInputStream) -> T): T {
        val input = DataInputStream(BufferedInputStream(source))
        require(ByteArray(magic.size).also(input::readFully).contentEquals(magic)) { "Formato backup non valido" }
        val salt = ByteArray(16).also(input::readFully)
        val prefix = ByteArray(8).also(input::readFully)
        val key = key(password, salt)
        val frame = object : InputStream() {
            var buffer = ByteArray(0)
            var pos = 0
            var seq = 0
            var ended = false
            fun next(): Boolean {
                if (pos < buffer.size) return true
                if (ended) return false
                require(seq < MAX_FRAMES) { "Backup troppo grande" }
                val size = input.readInt()
                require(size in 0..CHUNK) { "Frame non valido" }
                val encrypted = ByteArray(size + 16).also(input::readFully)
                buffer = cipher(Cipher.DECRYPT_MODE, key, prefix, seq++, size).doFinal(encrypted)
                pos = 0
                if (size == 0) {
                    require(input.read() == -1) { "Dati aggiuntivi non validi" }
                    ended = true
                    return false
                }
                return true
            }
            override fun read(): Int = if (next()) buffer[pos++].toInt() and 255 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (!next()) return -1
                val count = minOf(len, buffer.size - pos)
                buffer.copyInto(b, off, pos, pos + count); pos += count
                return count
            }
        }
        val data = DataInputStream(frame)
        val result = read(data)
        require(data.read() == -1) { "Backup contiene dati inattesi" }
        return result
    }
}
