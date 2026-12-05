package io.xenobox.android.data

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object BackupEncryption {
    private val header = "XENOENC1".encodeToByteArray()
    private const val SaltSize = 16
    private const val IvSize = 12
    private const val TagBytes = 16
    private const val Iterations = 600_000
    const val Overhead = 8 + SaltSize + IvSize + TagBytes

    fun recognizes(bytes: ByteArray): Boolean =
        bytes.size >= header.size && header.indices.all { bytes[it] == header[it] }

    fun encrypt(payload: ByteArray, password: CharArray): ByteArray {
        require(password.size >= 10)
        val random = SecureRandom()
        val salt = ByteArray(SaltSize).also(random::nextBytes)
        val iv = ByteArray(IvSize).also(random::nextBytes)
        val encrypted = cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(payload)
        return header + salt + iv + encrypted
    }

    fun decrypt(bytes: ByteArray, password: CharArray): ByteArray {
        require(recognizes(bytes) && bytes.size >= Overhead)
        val saltEnd = header.size + SaltSize
        val ivEnd = saltEnd + IvSize
        val salt = bytes.copyOfRange(header.size, saltEnd)
        val iv = bytes.copyOfRange(saltEnd, ivEnd)
        return cipher(Cipher.DECRYPT_MODE, password, salt, iv).doFinal(bytes, ivEnd, bytes.size - ivEnd)
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, Iterations, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TagBytes * 8, iv))
                updateAAD(header)
            }
        } finally {
            key.fill(0)
        }
    }
}
