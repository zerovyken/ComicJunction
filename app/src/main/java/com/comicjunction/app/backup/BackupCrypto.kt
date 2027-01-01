package com.comicjunction.app.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based AES-256-GCM encryption for portable Private Hub backups.
 *
 * Binary layout:
 * [magic "CJP1" (4 bytes)]
 * [PBKDF2 iterations Int32 BE (4 bytes)]
 * [salt (16 bytes)]
 * [GCM IV (12 bytes)]
 * [ciphertext + 16-byte authentication tag]
 */
object BackupCrypto {

    private val MAGIC = byteArrayOf('C'.code.toByte(), 'J'.code.toByte(), 'P'.code.toByte(), '1'.code.toByte())
    private const val ITERATIONS = 120_000
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 1_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 4 + 4 + SALT_BYTES + IV_BYTES

    private val secureRandom = SecureRandom()

    fun encrypt(plainBytes: ByteArray, password: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val keySpec = deriveKey(password, salt, ITERATIONS)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainBytes)

        return ByteBuffer.allocate(HEADER_BYTES + ciphertext.size)
            .put(MAGIC)
            .putInt(ITERATIONS)
            .put(salt)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    fun decrypt(blob: ByteArray, password: String): ByteArray {
        if (blob.size <= HEADER_BYTES + 16) {
            throw InvalidBackupException("Protected backup data is damaged or incomplete.")
        }
        val buffer = ByteBuffer.wrap(blob)
        val magic = ByteArray(4)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw InvalidBackupException("Unsupported protected backup format.")
        }
        val iterations = buffer.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw InvalidBackupException("Unsupported backup encryption settings.")
        }
        val salt = ByteArray(SALT_BYTES)
        val iv = ByteArray(IV_BYTES)
        buffer.get(salt)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)

        val keySpec = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, iv))
        return try {
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        } catch (_: Exception) {
            throw WrongPasswordException()
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            try {
                SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
