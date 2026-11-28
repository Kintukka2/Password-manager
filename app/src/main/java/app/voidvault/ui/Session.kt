package app.voidvault.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Ephemeral, in-memory session data. Cleared whenever the vault locks. */
object Session {
    /** Recently generated values (generator screen), newest first. */
    val generated = mutableStateListOf<String>()

    fun clear() {
        generated.clear()
    }
}
