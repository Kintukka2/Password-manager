package app.voidvault.review

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.voidvault.crypto.Crypto
import app.voidvault.crypto.HardwareWrapper
import app.voidvault.crypto.Sealed
import app.voidvault.vault.PIN_MAX_ATTEMPTS
import app.voidvault.vault.PinLockedOutException
import app.voidvault.vault.Settings
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import app.voidvault.vault.WrongPinException
import app.voidvault.vault.isWeakPin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Stand-in for the Keystore key: AES-GCM under an in-memory key that "lives in hardware". */
class FakeHardware : HardwareWrapper {
    var key: ByteArray? = Crypto.randomBytes(32)
    override fun wrap(plain: ByteArray): Sealed = Crypto.seal(key ?: Crypto.randomBytes(32).also { key = it }, plain, ByteArray(0))
    override fun unwrap(sealed: Sealed): ByteArray = Crypto.open(key ?: throw java.security.KeyException("gone"), sealed, ByteArray(0))
    override fun delete() { key = null }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PinUnlockTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val pw = "correct horse battery staple"

    private fun fresh(hw: FakeHardware = FakeHardware()): VaultManager = runBlocking {
        File(ctx.filesDir, "vault.void").delete(); File(ctx.filesDir, "vault.void.bak").delete()
        val vm = VaultManager(ctx, Settings(ctx).also { it.clearAll() })
        vm.pinWrapperFactory = { hw }
        vm.create(pw.toCharArray())
        vm.upsert(VaultItem(title = "Bank", password = "s3cret"))
        vm
    }

    @Test fun correctPinUnlocks() = runBlocking {
        val vm = fresh()
        vm.enablePin("482916".toCharArray())
        assertTrue(vm.pinEnabled)
        vm.lock()
        vm.unlockWithPin("482916".toCharArray())
        assertTrue(vm.state.value is VaultState.Unlocked)
        assertEquals("s3cret", vm.vault!!.items.single().password)
    }

    @Test fun wrongPinsCountDownThenEraseUnlock() = runBlocking {
        val vm = fresh()
        vm.enablePin("482916".toCharArray())
        vm.lock()
        for (left in PIN_MAX_ATTEMPTS - 1 downTo 1) {
            val e = runCatching { vm.unlockWithPin("000001".toCharArray()) }.exceptionOrNull()
            assertTrue(e is WrongPinException)
            assertEquals(left, (e as WrongPinException).attemptsLeft)
        }
        assertThrows(PinLockedOutException::class.java) { runBlocking { vm.unlockWithPin("000001".toCharArray()) } }
        assertFalse(vm.pinEnabled)
        // Even the right PIN no longer works; the master password still does.
        assertThrows(PinLockedOutException::class.java) { runBlocking { vm.unlockWithPin("482916".toCharArray()) } }
        vm.unlock(pw.toCharArray())
        assertTrue(vm.state.value is VaultState.Unlocked)
    }

    @Test fun successResetsFailureCounter() = runBlocking {
        val vm = fresh()
        vm.enablePin("482916".toCharArray())
        vm.lock()
        repeat(3) { runCatching { vm.unlockWithPin("111112".toCharArray()) } }
        vm.unlockWithPin("482916".toCharArray())
        vm.lock()
        val e = runCatching { vm.unlockWithPin("111112".toCharArray()) }.exceptionOrNull() as WrongPinException
        assertEquals(PIN_MAX_ATTEMPTS - 1, e.attemptsLeft)
    }

    @Test fun wrongLengthCountsAsWrongPin() = runBlocking {
        val vm = fresh()
        vm.enablePin("48291673".toCharArray())
        vm.lock()
        assertThrows(WrongPinException::class.java) { runBlocking { vm.unlockWithPin("482916".toCharArray()) } }
        Unit
    }

    @Test fun lostHardwareKeyErasesPinUnlock() = runBlocking {
        val hw = FakeHardware()
        val vm = fresh(hw)
        vm.enablePin("482916".toCharArray())
        vm.lock()
        hw.key = Crypto.randomBytes(32) // e.g. screen lock removed → Keystore key invalidated
        assertThrows(PinLockedOutException::class.java) { runBlocking { vm.unlockWithPin("482916".toCharArray()) } }
        assertFalse(vm.pinEnabled)
    }

    @Test fun masterPasswordChangeDisablesPin() = runBlocking {
        val vm = fresh()
        vm.enablePin("482916".toCharArray())
        vm.changeMasterPassword(pw.toCharArray(), "another long passphrase".toCharArray())
        assertFalse(vm.pinEnabled)
    }

    @Test fun pinBlobHoldsNoPlaintextKey() = runBlocking {
        val vm = fresh()
        vm.enablePin("482916".toCharArray())
        val blob = vm.settings.pinBlob!!
        assertEquals(6, blob.length)
        assertTrue(blob.m >= 19 * 1024 && blob.t >= 2)
        assertTrue(blob.outerCt.length > 40)
    }

    @Test fun weakPinsRejected() {
        listOf("000000", "111111", "123456", "654321", "121212", "123123", "112233", "12345678", "1212", "abcdef").forEach {
            assertTrue("$it should be weak", isWeakPin(it))
        }
        listOf("482916", "730594", "19374628").forEach { assertFalse("$it should be fine", isWeakPin(it)) }
    }
}
