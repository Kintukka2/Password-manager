package app.voidvault

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.voidvault.util.SecureClipboard
import app.voidvault.vault.Settings
import app.voidvault.vault.VaultManager

class VoidApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var vault: VaultManager
        private set
    lateinit var clipboard: SecureClipboard
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        vault = VaultManager(this, settings)
        clipboard = SecureClipboard(this)
        app.voidvault.generator.Strength.init(this)
        vault.onLocked = { clipboard.clearPending() }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = vault.onAppForegrounded()
            override fun onStop(owner: LifecycleOwner) = vault.onAppBackgrounded()
        })

        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = vault.onScreenOff()
        }, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    companion object {
        lateinit var instance: VoidApp
            private set
    }
}

val Context.voidApp: VoidApp get() = applicationContext as VoidApp
