package app.multidrive.lock

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class LockMethod(val label: String) {
    None("Off"),
    Pin("PIN"),
    Password("Password"),
    Pattern("Pattern"),
    Device("Phone screen lock");

    /** Methods whose secret the app checks itself. */
    val ownSecret get() = this == Pin || this == Password || this == Pattern

    /** Why [secret] can't be used with this method, or null if it can. */
    fun problem(secret: String): String? = when (this) {
        Pin -> "Use 4 to 12 digits".takeUnless { secret.length in 4..12 && secret.all { it in '0'..'9' } }
        Password -> "Use at least 6 characters".takeUnless { secret.length >= 6 }
        Pattern -> "Join at least 4 dots".takeUnless { secret.length >= 4 }
        None, Device -> null
    }
}

/** A salted, slow hash, so the secret itself is never stored. */
data class Hashed(val salt: String, val hash: String) {
    fun matches(secret: String) = MessageDigest.isEqual(
        Base64.getDecoder().decode(hash),
        derive(secret, Base64.getDecoder().decode(salt)),
    )

    companion object {
        fun of(secret: String): Hashed {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val encoder = Base64.getEncoder()
            return Hashed(encoder.encodeToString(salt), encoder.encodeToString(derive(secret, salt)))
        }

        private fun derive(secret: String, salt: ByteArray): ByteArray =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(secret.toCharArray(), salt, 120_000, 256))
                .encoded
    }
}

const val FREE_ATTEMPTS = 5
const val MAX_WAIT_MS = 15 * 60_000L

/** How long to refuse further attempts after [failures] wrong ones in a row. */
fun waitAfter(failures: Int): Long =
    if (failures < FREE_ATTEMPTS) 0
    else (30_000L shl (failures - FREE_ATTEMPTS).coerceAtMost(10)).coerceAtMost(MAX_WAIT_MS)

/**
 * Adds a dot (0..8, row by row) to a pattern. As on Android's own lock, a straight line over an
 * unused dot picks that dot up too.
 */
fun extendPattern(path: List<Int>, dot: Int): List<Int> {
    if (dot in path) return path
    val last = path.lastOrNull() ?: return listOf(dot)
    val rows = last / 3 + dot / 3
    val columns = last % 3 + dot % 3
    if (rows % 2 != 0 || columns % 2 != 0) return path + dot
    val middle = rows / 2 * 3 + columns / 2
    return if (middle in path) path + dot else path + middle + dot
}
