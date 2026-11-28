package app.voidvault.totp

import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class TotpSpec(
    val secret: ByteArray,
    val digits: Int = 6,
    val period: Int = 30,
    val algorithm: String = "SHA1",
    val issuer: String = "",
    val account: String = "",
) {
    override fun equals(other: Any?) = other is TotpSpec && secret.contentEquals(other.secret) &&
        digits == other.digits && period == other.period && algorithm == other.algorithm
    override fun hashCode() = secret.contentHashCode()
}

/** RFC 6238 time-based one-time passwords. */
object Totp {
    fun parse(input: String): TotpSpec? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (!s.startsWith("otpauth://", ignoreCase = true)) {
            return Base32.decode(s)?.takeIf { it.isNotEmpty() }?.let { TotpSpec(it) }
        }
        return runCatching {
            val uri = java.net.URI(s)
            if (!uri.host.equals("totp", true)) return null
            val label = URLDecoder.decode(uri.rawPath.trimStart('/'), "UTF-8")
            val params = (uri.rawQuery ?: "").split('&').filter { '=' in it }.associate {
                val (k, v) = it.split('=', limit = 2)
                k.lowercase() to URLDecoder.decode(v, "UTF-8")
            }
            val secret = Base32.decode(params["secret"] ?: return null) ?: return null
            val issuer = params["issuer"] ?: label.substringBefore(':', "")
            TotpSpec(
                secret = secret,
                digits = params["digits"]?.toIntOrNull()?.coerceIn(6, 8) ?: 6,
                period = params["period"]?.toIntOrNull()?.coerceIn(10, 120) ?: 30,
                algorithm = when (params["algorithm"]?.uppercase()) { "SHA256" -> "SHA256"; "SHA512" -> "SHA512"; else -> "SHA1" },
                issuer = issuer,
                account = label.substringAfter(':').trim(),
            )
        }.getOrNull()
    }

    fun code(spec: TotpSpec, timeMillis: Long = System.currentTimeMillis()): String {
        val counter = timeMillis / 1000 / spec.period
        return hotp(spec.secret, counter, spec.digits, spec.algorithm)
    }

    fun secondsRemaining(spec: TotpSpec, timeMillis: Long = System.currentTimeMillis()): Float {
        val periodMs = spec.period * 1000L
        return (periodMs - (timeMillis % periodMs)) / 1000f
    }

    fun hotp(key: ByteArray, counter: Long, digits: Int, algorithm: String = "SHA1"): String {
        val mac = Mac.getInstance("Hmac$algorithm")
        mac.init(SecretKeySpec(key, "RAW"))
        val h = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val o = h[h.size - 1].toInt() and 0x0f
        val bin = ((h[o].toInt() and 0x7f) shl 24) or ((h[o + 1].toInt() and 0xff) shl 16) or
            ((h[o + 2].toInt() and 0xff) shl 8) or (h[o + 3].toInt() and 0xff)
        var mod = 1
        repeat(digits) { mod *= 10 }
        return (bin % mod).toString().padStart(digits, '0')
    }
}

object Base32 {
    private const val ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decode(input: String): ByteArray? {
        val s = input.uppercase().filterNot { it == ' ' || it == '-' || it == '=' }
        if (s.isEmpty() || s.any { it !in ALPHA }) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in s) {
            buffer = (buffer shl 5) or ALPHA.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xff)
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHA[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHA[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }
}
