package ru.campus.lostfound.identity.runtime

import ru.campus.lostfound.identity.PasswordHasher
import ru.campus.lostfound.identity.SessionTokens
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class Pbkdf2Passwords : PasswordHasher {
    private val random = SecureRandom()

    override fun hash(password: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val digest = derive(password, salt, 600_000)
        return listOf("pbkdf2-sha256", "600000", encode(salt), encode(digest)).joinToString(":")
    }

    override fun verify(
        password: String,
        encoded: String,
    ): Boolean =
        runCatching {
            val parts = encoded.split(':')
            require(parts.size == 4 && parts[0] == "pbkdf2-sha256")
            val iterations = parts[1].toInt()
            require(iterations in 600_000..2_000_000)
            MessageDigest.isEqual(
                Base64.getDecoder().decode(parts[3]),
                derive(password, Base64.getDecoder().decode(parts[2]), iterations),
            )
        }.getOrDefault(false)

    private fun derive(
        password: String,
        salt: ByteArray,
        iterations: Int,
    ): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
}

class SecureSessionTokens : SessionTokens {
    private val random = SecureRandom()

    override fun generate(): String =
        Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(ByteArray(32).also(random::nextBytes))

    override fun digest(token: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
