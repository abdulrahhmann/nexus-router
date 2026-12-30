package com.nexus.router.core.router.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ZteCryptoTest {

    @Test
    fun loginPasswordHashMatchesSha256OfPasswordPlusToken() {
        val expected = ZteCrypto.sha256Hex("MySecret12387654321")
        assertEquals(expected, ZteCrypto.loginPasswordHash("MySecret123", "87654321"))
        assertEquals(64, expected.length)
    }

    @Test
    fun decodeSessionTmpTokenHandlesZteHexEscapes() {
        val html = """<script>var _sessionTmpToken = "\x31\x30\x32\x34\x61\x62";</script>"""
        assertEquals("1024ab", ZteCrypto.extractSessionTmpToken(html))
    }

    @Test
    fun aesSecretEncryptDecryptRoundTripPreservesExactPassword() {
        val keySeed = "1234567890123456"
        val ivSeed = "6543210987654321"
        val samples = listOf("shortPass", "Exactly16Bytes!!", "Complex!@#\$%^&*()_+-=WiFiKey2026")
        for (plain in samples) {
            val cipher = ZteCrypto.aesEncryptSecret(plain, keySeed, ivSeed)
            val decrypted = ZteCrypto.aesDecryptSecret(cipher, keySeed, ivSeed)
            assertEquals(plain, decrypted)
        }
    }

    @Test
    fun computeCheckHeaderProducesValid2048BitRsaSignatureBlock() {
        val body = "IF_ACTION=Apply&_InstID=-1&MACAddress=AA%3ABB%3ACC%3ADD%3AEE%3AFF&_sessionTOKEN=tok123"
        val header = ZteCrypto.computeCheckHeader(body)
        val decoded = Base64.getDecoder().decode(header)
        assertEquals(256, decoded.size)
        assertNotNull(ZteCrypto.parsePublicKey())
    }

    @Test
    fun encodeUriComponentMatchesJavaScriptEncodingForMacAndSpaces() {
        assertEquals("AA%3ABB%3ACC%3ADD%3AEE%3AFF", ZteCrypto.encodeUriComponent("AA:BB:CC:DD:EE:FF"))
        assertEquals("Living%20Room%20TV", ZteCrypto.encodeUriComponent("Living Room TV"))
        assertTrue(ZteCrypto.buildFormBody(listOf("IF_ACTION" to "Apply"), "tok").endsWith("&_sessionTOKEN=tok"))
    }
}
