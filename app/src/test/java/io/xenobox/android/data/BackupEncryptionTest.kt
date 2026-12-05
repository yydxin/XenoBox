package io.xenobox.android.data

import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEncryptionTest {
    @Test
    fun matchesFormatAndRoundTrips() {
        val password = "sample phrase with length".toCharArray()
        val backup = """{"version":1,"profiles":[]}""".encodeToByteArray()
        val first = BackupEncryption.encrypt(backup, password)
        val second = BackupEncryption.encrypt(backup, password)

        assertTrue(BackupEncryption.recognizes(first))
        assertFalse(first.contentEquals(second))
        assertTrue(first.size == backup.size + BackupEncryption.Overhead)
        assertArrayEquals(backup, BackupEncryption.decrypt(first, password))
    }

    @Test(expected = AEADBadTagException::class)
    fun rejectsAnAlteredPayload() {
        val password = "another long backup phrase".toCharArray()
        val bytes = BackupEncryption.encrypt(byteArrayOf(10, 20, 30), password)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()

        BackupEncryption.decrypt(bytes, password)
    }
}
