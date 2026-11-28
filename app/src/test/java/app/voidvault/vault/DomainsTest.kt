package app.voidvault.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainsTest {
    @Test fun host() {
        assertEquals("github.com", Domains.host("https://www.github.com/login?x=1"))
        assertEquals("accounts.google.com", Domains.host("accounts.google.com/signin"))
        assertEquals("example.co.uk", Domains.host("  HTTP://Example.CO.UK:8080/path "))
        assertNull(Domains.host(""))
    }

    @Test fun registrable() {
        assertEquals("google.com", Domains.registrable("accounts.google.com"))
        assertEquals("google.com", Domains.registrable("google.com"))
        assertEquals("bbc.co.uk", Domains.registrable("www.news.bbc.co.uk"))
        assertEquals("example.com.au", Domains.registrable("shop.example.com.au"))
        assertEquals("localhost", Domains.registrable("localhost"))
    }

    @Test fun matches() {
        assertTrue(Domains.matches("https://accounts.google.com", "mail.google.com"))
        assertTrue(Domains.matches("bbc.co.uk", "www.bbc.co.uk"))
        assertTrue(Domains.matches("https://login.bbc.co.uk", "account.bbc.co.uk"))
        assertFalse(Domains.matches("https://bbc.co.uk", "itv.co.uk"))
        assertFalse(Domains.matches("https://google.com.evil.com", "google.com"))
        assertFalse(Domains.matches("", "google.com"))
    }
}
