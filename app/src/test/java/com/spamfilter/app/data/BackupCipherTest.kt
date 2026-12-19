package com.spamfilter.app.data

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BackupCipherTest {
    private val password = "a-long-test-password".toCharArray()
    private val payload = ByteArray(150_000) { (it % 251).toByte() }
    private fun encrypted(): ByteArray = ByteArrayOutputStream().also {
        BackupCipher.encrypt(it, password) { out -> out.writeInt(payload.size); out.write(payload) }
    }.toByteArray()
    private fun decoded(bytes: ByteArray, pwd: CharArray = password): ByteArray =
        BackupCipher.decrypt(ByteArrayInputStream(bytes), pwd) { input ->
            val n = input.readInt()
            require(n == payload.size)
            ByteArray(n).also(input::readFully)
        }

    @Test fun roundTripAcrossFrames() {
        val bytes = encrypted()
        assertArrayEquals(payload, decoded(bytes))
        assertFalse(bytes.contentEquals(encrypted()))
    }

    @Test fun wrongPasswordIsRejected() {
        assertTrue(runCatching { decoded(encrypted(), "another-password".toCharArray()) }.isFailure)
    }

    @Test fun modifiedCiphertextIsRejected() {
        val bytes = encrypted()
        bytes[80] = (bytes[80].toInt() xor 1).toByte()
        assertTrue(runCatching { decoded(bytes) }.isFailure)
    }

    @Test fun truncatedOrAppendedStreamIsRejected() {
        val bytes = encrypted()
        assertTrue(runCatching { decoded(bytes.copyOf(bytes.size - 1)) }.isFailure)
        assertTrue(runCatching { decoded(bytes + byteArrayOf(1)) }.isFailure)
    }
}
