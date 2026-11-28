package app.voidvault.autofill

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

/**
 * Signing-certificate checks through PackageManager. Every failure (package not installed or not
 * visible to us, malformed digest) answers "no match" / null, so callers fail closed.
 */
class PackageSigners(context: Context) : SignerVerifier {
    private val pm = context.packageManager

    override fun matches(pkg: String, sha256Hex: String): Boolean {
        val hex = Hex.normalize(sha256Hex) ?: return false
        return try {
            pm.hasSigningCertificate(pkg, Hex.decode(hex), PackageManager.CERT_INPUT_SHA256)
        } catch (_: Exception) {
            false
        }
    }

    /** SHA-256 (hex) of the app's current signing certificate, or null if unavailable. */
    fun currentDigest(pkg: String): String? = try {
        val info = pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull()
        cert?.let { Hex.encode(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }
    } catch (_: Exception) {
        null
    }

    /** "ab12cd34…" style short form for display. */
    fun short(digest: String?): String = digest?.take(16)?.chunked(4)?.joinToString(":")?.uppercase() ?: "UNKNOWN SIGNER"
}
