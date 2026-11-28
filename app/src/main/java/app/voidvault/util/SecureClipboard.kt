package app.voidvault.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/**
 * Copies secrets flagged as sensitive (hidden from the Android 13+ clipboard preview and keyboard
 * suggestions) and wipes them after a timeout, but only if the clipboard still holds our value.
 */
class SecureClipboard(private val context: Context) {
    private val cm = context.getSystemService(ClipboardManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun copy(label: String, value: String, sensitive: Boolean = true, clearAfterSeconds: Int = 30) {
        val clip = ClipData.newPlainText(label, value)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
        pending?.let(handler::removeCallbacks)
        if (clearAfterSeconds > 0) {
            // Android 10+ hides the clipboard from background apps, so we can't check whether it
            // still holds our value. Clear unconditionally: losing a newer clip beats leaking a secret.
            val r = Runnable { cm.clearPrimaryClip(); pending = null }
            pending = r
            handler.postDelayed(r, clearAfterSeconds * 1000L)
        }
    }

    /** Clears immediately if a copied secret is still pending its timer (called on lock). */
    fun clearPending() {
        val r = pending ?: return
        handler.removeCallbacks(r)
        r.run()
    }
}
