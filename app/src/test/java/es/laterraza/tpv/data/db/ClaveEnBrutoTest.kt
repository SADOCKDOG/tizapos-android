package es.laterraza.tpv.data.db

import org.junit.Assert.assertEquals
import org.junit.Test

class ClaveEnBrutoTest {

    @Test
    fun `los 32 bytes van como x'HEX' para que SQLCipher no aplique PBKDF2`() {
        val passphrase = ByteArray(32) { it.toByte() } // 00 01 02 … 1F
        val esperada = "x'000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F'"
        assertEquals(esperada, String(PassphraseManager.claveEnBruto(passphrase), Charsets.US_ASCII))
    }

    @Test
    fun `los bytes altos no salen con signo`() {
        val passphrase = ByteArray(32) { 0xFF.toByte() }
        assertEquals("x'" + "FF".repeat(32) + "'", String(PassphraseManager.claveEnBruto(passphrase), Charsets.US_ASCII))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `una passphrase que no es de 32 bytes no se acepta`() {
        PassphraseManager.claveEnBruto(ByteArray(16))
    }
}
