package app.voidvault.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Ephemeral, in-memory session data. Cleared whenever the vault locks. */
object Session {
    /** itemId → number of times its password appears in known breaches (from the last scan). */
    var breachCounts by mutableStateOf<Map<String, Int>>(emptyMap())
    var lastScanAt by mutableStateOf(0L)
    /** Recently generated values (generator screen), newest first. */
    val generated = mutableStateListOf<String>()

    fun clear() {
        breachCounts = emptyMap()
        lastScanAt = 0L
        generated.clear()
    }
}
