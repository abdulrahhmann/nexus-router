package com.nexus.router.core.router.crypto

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic primitives matching the ZTE ZXHN F670L (V9.x ThinkLua) web administration interface:
 *
 * 1. Login password hash: lowercase hex SHA-256(password + login_token)
 * 2. Request integrity header ("Check"): Base64(RSA-PKCS1v1.5(hex(SHA-256(exactPostBody))))
 * 3. Secret field transport (Wi-Fi KeyPassphrase, Admin Password/NewPassword):
 *    - Outbound: AES-256-CBC with zero padding using key=SHA256(rand16), iv=SHA256(rand16b)[0..16],
 *      plus "encode" form parameter = Base64(RSA-PKCS1v1.5("$rand16+$rand16b")).
 *    - Inbound: AES-256-CBC with zero padding using key=SHA256(sessionTmpToken),
 *      iv=SHA256(sessionTmpToken.reversed())[0..16].
 */
object ZteCrypto {

    /**
     * Standard ZTE ZXHN F670L / F6600P V9 ThinkLua RSA-2048 public key embedded in the router's
     * JavaScript (`asyEncode`). Used as fallback if the router HTML/JS does not expose an override.
     */
    const val DEFAULT_F670L_PUBLIC_KEY_PEM = """-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAodPTerkUVCYmv28SOfRV
7UKHVujx/HjCUTAWy9l0L5H0JV0LfDudTdMNPEKloZsNam3YrtEnq6jqMLJV4ASb
1d6axmIgJ636wyTUS99gj4BKs6bQSTUSE8h/QkUYv4gEIt3saMS0pZpd90y6+B/9
hZxZE/RKU8e+zgRqp1/762TB7vcjtjOwXRDEL0w71Jk9i8VUQ59MR1Uj5E8X3WIc
fYSK5RWBkMhfaTRM6ozS9Bqhi40xlSOb3GBxCmliCifOJNLoO9kFoWgAIw5hkSIb
GH+4Csop9Uy8VvmmB+B3ubFLN35qIa5OG5+SDXn4L7FeAA5lRiGxRi8tsWrtew8w
nwIDAQAB
-----END PUBLIC KEY-----"""

    private val secureRandom = SecureRandom()
    private val hexEscapeRegex = Regex("""\\x([0-9a-fA-F]{2})""")
    private val pemRegex = Regex(
        """-----BEGIN PUBLIC KEY-----[\s\S]*?-----END PUBLIC KEY-----""",
        RegexOption.MULTILINE
    )
    private val sessionTmpTokenRegex = Regex("""_sessionTmpToken\s*=\s*["']([^"']+)["']""")

    fun sha256Bytes(input: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input)

    fun sha256Hex(input: String): String =
        sha256Bytes(input.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun loginPasswordHash(password: String, loginToken: String): String =
        sha256Hex(password + loginToken)

    fun randomDigits(length: Int = 16): String = buildString(length) {
        repeat(length) {
            append(('0'.code + secureRandom.nextInt(10)).toChar())
        }
    }

    /**
     * Decodes ZTE's hex-escaped `_sessionTmpToken` string literal, e.g. `\x31\x32\x33` -> `123`.
     */
    fun decodeJsHexString(raw: String): String {
        if (!raw.contains("\\x")) return raw
        return hexEscapeRegex.replace(raw) { match ->
            match.groupValues[1].toInt(16).toChar().toString()
        }
    }

    fun extractSessionTmpToken(html: String): String? {
        val match = sessionTmpTokenRegex.find(html) ?: return null
        return decodeJsHexString(match.groupValues[1]).takeIf { it.isNotBlank() }
    }

    fun extractPublicKeyPem(source: String): String? {
        val raw = pemRegex.find(source)?.value ?: return null
        return raw.replace("\\n", "\n").replace("\\r", "")
    }

    fun parsePublicKey(pem: String = DEFAULT_F670L_PUBLIC_KEY_PEM): PublicKey {
        val clean = pem
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s+".toRegex(), "")
        val decoded = Base64.getDecoder().decode(clean)
        val keySpec = X509EncodedKeySpec(decoded)
        return KeyFactory.getInstance("RSA").generatePublic(keySpec)
    }

    fun rsaEncryptBase64(plaintext: String, pem: String? = null): String {
        val publicKey = parsePublicKey(pem ?: DEFAULT_F670L_PUBLIC_KEY_PEM)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    /**
     * Computes the `Check` HTTP header required by ZTE ThinkLua POST endpoints:
     * `Base64(RSA_PKCS1v15(SHA256_hex(exactBody)))`
     */
    fun computeCheckHeader(exactBody: String, pem: String? = null): String =
        rsaEncryptBase64(sha256Hex(exactBody), pem)

    /**
     * Encrypts a secret parameter value (e.g., Wi-Fi KeyPassphrase or Admin Password)
     * with AES-256-CBC and zero padding, matching ZTE's `encodeParaValue`.
     */
    fun aesEncryptSecret(plaintext: String, keySeed: String, ivSeed: String): String {
        val keyBytes = sha256Bytes(keySeed.toByteArray(StandardCharsets.UTF_8))
        val ivBytes = sha256Bytes(ivSeed.toByteArray(StandardCharsets.UTF_8)).copyOf(16)
        val raw = plaintext.toByteArray(StandardCharsets.UTF_8)
        val remainder = raw.size % 16
        val padded = if (remainder == 0 && raw.isNotEmpty()) {
            raw
        } else {
            val padLen = if (raw.isEmpty()) 16 else (16 - remainder)
            raw + ByteArray(padLen)
        }
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        return Base64.getEncoder().encodeToString(cipher.doFinal(padded))
    }

    /**
     * Decrypts a secret parameter value returned by the router (e.g., Wi-Fi `KeyPassphrase`)
     * using `keySeed = sessionTmpToken` and `ivSeed = sessionTmpToken.reversed()`.
     */
    fun aesDecryptSecret(base64Cipher: String, keySeed: String, ivSeed: String): String {
        if (base64Cipher.isBlank()) return ""
        val keyBytes = sha256Bytes(keySeed.toByteArray(StandardCharsets.UTF_8))
        val ivBytes = sha256Bytes(ivSeed.toByteArray(StandardCharsets.UTF_8)).copyOf(16)
        val encrypted = Base64.getDecoder().decode(base64Cipher.trim())
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        val decrypted = cipher.doFinal(encrypted)
        var end = decrypted.size
        while (end > 0 && decrypted[end - 1] == 0.toByte()) {
            end--
        }
        return String(decrypted, 0, end, StandardCharsets.UTF_8)
    }

    /**
     * Exact JavaScript `encodeURIComponent` behavior so the POST body matches the `Check` header hash.
     */
    fun encodeUriComponent(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%21", "!")
            .replace("%27", "'")
            .replace("%28", "(")
            .replace("%29", ")")
            .replace("%7E", "~")
    }

    fun buildFormBody(fields: List<Pair<String, String>>, sessionToken: String): String {
        val encoded = fields.joinToString("&") { (k, v) ->
            "$k=${encodeUriComponent(v)}"
        }
        return if (encoded.isEmpty()) {
            "_sessionTOKEN=$sessionToken"
        } else {
            "$encoded&_sessionTOKEN=$sessionToken"
        }
    }
}
