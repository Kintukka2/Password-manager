package app.voidvault.review

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.voidvault.crypto.KdfParams
import app.voidvault.vault.CorruptVaultException
import app.voidvault.vault.Domains
import app.voidvault.vault.Settings
import app.voidvault.vault.VaultCodec
import app.voidvault.vault.VaultItem
import app.voidvault.vault.VaultLockedException
import app.voidvault.vault.VaultManager
import app.voidvault.vault.VaultState
import app.voidvault.vault.WrongPasswordException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Regression tests for the findings of the adversarial security review. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultHardeningTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val pw = "correct horse battery staple"

    private fun fresh(): VaultManager {
        File(ctx.filesDir, "vault.void").delete(); File(ctx.filesDir, "vault.void.bak").delete()
        return VaultManager(ctx, Settings(ctx).also { it.clearAll() })
    }

    // ---- #1 lock() racing a write must never corrupt the file or leave "Unlocked without a key"

    @Test fun lockDuringMutateNeverCorruptsVault() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        vm.importItems((1..1500).map { VaultItem(title = "t$it", password = "p$it", notes = "n".repeat(200)) })
        repeat(12) { i ->
            val t = Thread { Thread.sleep((i % 4 + 1).toLong()); vm.lock() }
            t.start()
            try { vm.touch(vm.vault?.items?.first()?.id ?: "") } catch (e: VaultLockedException) { }
            t.join()
            // After the race the state must be consistent: locked, and the file must still open.
            assertTrue(vm.state.value is VaultState.Locked)
            vm.unlock(pw.toCharArray())
            assertEquals(1500, vm.vault!!.items.size)
            assertFalse("opened backup instead of primary", vm.restoredFromBackup)
        }
    }

    @Test fun mutateWhenLockedThrowsCleanly() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        vm.lock()
        assertThrows(VaultLockedException::class.java) { runBlocking { vm.upsert(VaultItem(title = "x")) } }
        Unit
    }

    // ---- #5 password change rotates the vault key

    @Test fun changeMasterPasswordRotatesKeyAndRetiresOldEnvelope() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        vm.upsert(VaultItem(title = "Bank", password = "s3cret"))
        val oldBackup = vm.exportEncrypted()
        vm.changeMasterPassword(pw.toCharArray(), "a brand new long passphrase".toCharArray())

        val oldEnv = VaultCodec.decode(oldBackup)
        val oldKey = VaultCodec.unwrapKey(oldEnv, pw.toCharArray())
        val newEnv = VaultCodec.decode(File(ctx.filesDir, "vault.void").readText())
        // The old key must not decrypt the new vault.
        assertThrows(CorruptVaultException::class.java) { VaultCodec.decryptPayload(newEnv, oldKey) }
        // The last-known-good copy no longer holds the old-password envelope.
        val bak = VaultCodec.decode(File(ctx.filesDir, "vault.void.bak").readText())
        assertThrows(WrongPasswordException::class.java) { VaultCodec.unwrapKey(bak, pw.toCharArray()) }

        vm.lock()
        assertThrows(WrongPasswordException::class.java) { runBlocking { vm.unlock(pw.toCharArray()) } }
        vm.unlock("a brand new long passphrase".toCharArray())
        assertEquals("s3cret", vm.vault!!.items.single().password)
    }

    // ---- #14 corrupt primary falls back to the last-known-good copy

    @Test fun authFailureOnPrimaryFallsBackToBackup() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        vm.upsert(VaultItem(title = "One"))
        vm.upsert(VaultItem(title = "Two"))
        vm.lock()
        // Flip a byte inside the primary's payload ciphertext (still valid JSON).
        val f = File(ctx.filesDir, "vault.void")
        val env = VaultCodec.decode(f.readText())
        val ct = VaultCodec.unb64(env.payload.ct).also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        f.writeText(VaultCodec.encode(env.copy(payload = env.payload.copy(ct = VaultCodec.b64(ct)))))
        vm.unlock(pw.toCharArray())
        assertTrue(vm.restoredFromBackup)
        assertEquals(listOf("One"), vm.vault!!.items.map { it.title })
    }

    // ---- #6 restoring a backup never creates duplicate ids

    @Test fun backupRestoreYieldsUniqueIds() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        val item = VaultItem(title = "X", username = "u", password = "old")
        vm.upsert(item)
        val backup = vm.exportEncrypted()
        vm.upsert(item.withPassword("new"))
        vm.importItems(vm.readBackup(backup, pw.toCharArray()).items)
        val ids = vm.vault!!.items.map { it.id }
        assertEquals(2, ids.size)
        assertEquals(2, ids.distinct().size)
    }

    // ---- #9 hostile KDF parameters are refused before any allocation

    @Test fun hugeKdfParamsRejected() {
        assertThrows(IllegalArgumentException::class.java) { KdfParams(2_000_000_000, 3, 1, ByteArray(16)) }
        assertThrows(IllegalArgumentException::class.java) { KdfParams(65536, 10_000, 1, ByteArray(16)) }
    }

    // ---- #3 Public Suffix List domain matching

    @Test fun sharedHostingAndCcTldsDoNotCrossMatch() {
        assertFalse(Domains.matches("https://alice.github.io", "evil.github.io"))
        assertFalse(Domains.matches("https://mybank.co.kr", "attacker.co.kr"))
        assertFalse(Domains.matches("https://banco.com.ar", "phish.com.ar"))
        assertFalse(Domains.matches("https://myapp.herokuapp.com", "evil.herokuapp.com"))
        assertFalse(Domains.matches("http://192.168.1.1", "10.0.1.1"))
        assertFalse(Domains.matches("https://github.io", "evil.github.io"))
    }

    @Test fun legitimateSubdomainsStillMatch() {
        assertTrue(Domains.matches("https://accounts.google.com", "mail.google.com"))
        assertTrue(Domains.matches("https://www.bbc.co.uk", "account.bbc.co.uk"))
        assertTrue(Domains.matches("https://alice.github.io/blog", "alice.github.io"))
        assertTrue(Domains.matches("http://192.168.1.1", "192.168.1.1"))
        assertEquals("google.com", Domains.registrable("accounts.google.com"))
        assertEquals("bbc.co.uk", Domains.registrable("www.account.bbc.co.uk"))
        assertEquals("alice.github.io", Domains.registrable("alice.github.io"))
        assertNotEquals("1.1", Domains.registrable("192.168.1.1"))
    }

    // ---- breach results persist across lock/unlock and expire when the password changes

    @Test fun breachScanPersistsAndExpiresOnPasswordChange() = runBlocking {
        val vm = fresh()
        vm.create(pw.toCharArray())
        val leaked = VaultItem(title = "Old", password = "password123")
        val fine = VaultItem(title = "New", password = "Zq8!vT2#pL9@")
        vm.importItems(listOf(leaked, fine))
        val ids = vm.vault!!.items.associate { it.title to it.id }
        vm.recordBreachScan(mapOf(ids["Old"]!! to 3_861_401, ids["New"]!! to 0))

        vm.lock()
        vm.unlock(pw.toCharArray())
        val v = vm.vault!!
        assertTrue(v.lastBreachScanAt > 0)
        assertEquals(3_861_401, v.items.first { it.title == "Old" }.breachCount)
        assertEquals(0, v.items.first { it.title == "New" }.breachCount)

        // Changing the password (any code path) invalidates the stale result.
        val old = v.items.first { it.title == "Old" }
        vm.upsert(old.withPassword("a fresh long passphrase"))
        assertEquals(null, vm.vault!!.items.first { it.title == "Old" }.breachCount)
        vm.upsert(vm.vault!!.items.first { it.title == "New" }.copy(password = "changed-directly"))
        assertEquals(null, vm.vault!!.items.first { it.title == "New" }.breachCount)
    }

    @Suppress("unused") private fun never(): Nothing = fail("unreachable") as Nothing
}
