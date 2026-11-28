package app.voidvault.io

import app.voidvault.vault.CardData
import app.voidvault.vault.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BitwardenJsonImportTest {
    private val sample = """
    {
      "encrypted": false,
      "folders": [{"id": "f1", "name": "Work"}],
      "items": [
        {"id": "1", "organizationId": null, "folderId": "f1", "type": 1, "reprompt": 0, "name": "GitHub",
         "notes": "dev account", "favorite": true,
         "fields": [{"name": "Recovery", "value": "abcd-efgh", "type": 1, "linkedId": null}],
         "login": {"uris": [{"match": null, "uri": "https://github.com"}, {"match": null, "uri": "https://gist.github.com"}],
                   "username": "octo", "password": "gh-secret", "totp": "otpauth://totp/GitHub:octo?secret=JBSWY3DPEHPK3PXP",
                   "passwordRevisionDate": "2023-05-01T10:00:00.000Z"},
         "passwordHistory": [{"lastUsedDate": "2022-01-01T00:00:00.000Z", "password": "old-pass"}],
         "revisionDate": "2024-01-02T03:04:05.000Z", "creationDate": "2020-01-01T00:00:00.000Z", "collectionIds": null},
        {"id": "2", "folderId": null, "type": 2, "name": "Wifi", "notes": "pw: 1234", "favorite": false, "secureNote": {"type": 0}},
        {"id": "3", "folderId": null, "type": 3, "name": "Visa", "notes": null, "favorite": false,
         "card": {"cardholderName": "Jane Doe", "brand": "Visa", "number": "4111111111111111", "expMonth": "7", "expYear": "2029", "code": "123"}},
        {"id": "4", "type": 4, "name": "Me", "identity": {"firstName": "Jane"}},
        {"id": "5", "type": 1, "name": "", "login": {"uris": [{"uri": "https://www.example.com/login"}], "username": "x", "password": "y", "totp": null}}
      ]
    }
    """.trimIndent()

    @Test fun parsesAllSupportedTypes() {
        val r = BitwardenJsonImport.parse(sample)
        assertEquals("Bitwarden", r.source)
        assertEquals(4, r.items.size); assertEquals(1, r.skipped)

        val gh = r.items[0]
        assertEquals(ItemType.LOGIN, gh.type)
        assertEquals("GitHub", gh.title); assertEquals("octo", gh.username); assertEquals("gh-secret", gh.password)
        assertEquals(listOf("https://github.com", "https://gist.github.com"), gh.urls)
        assertTrue(gh.totp.startsWith("otpauth://")); assertTrue(gh.favorite); assertEquals(listOf("Work"), gh.tags)
        assertEquals("dev account\n\nRecovery: abcd-efgh", gh.notes)
        assertEquals(listOf("old-pass"), gh.history.map { it.password })
        assertEquals(java.time.Instant.parse("2023-05-01T10:00:00Z").toEpochMilli(), gh.passwordUpdatedAt)
        assertEquals(java.time.Instant.parse("2020-01-01T00:00:00Z").toEpochMilli(), gh.createdAt)

        assertEquals(ItemType.NOTE, r.items[1].type); assertEquals("pw: 1234", r.items[1].notes)
        assertEquals(ItemType.CARD, r.items[2].type)
        assertEquals(CardData("Jane Doe", "4111111111111111", "07/29", "123"), r.items[2].card)
        assertEquals("example.com", r.items[3].title)
        assertEquals("", r.items[3].totp)
    }

    @Test fun rejectsEncryptedAndGarbage() {
        assertThrows(IllegalArgumentException::class.java) { BitwardenJsonImport.parse("""{"encrypted": true, "encKeyValidation_DO_NOT_EDIT": "x", "data": "y"}""") }
        assertThrows(IllegalArgumentException::class.java) { BitwardenJsonImport.parse("not json") }
        assertThrows(IllegalArgumentException::class.java) { BitwardenJsonImport.parse("""{"foo": 1}""") }
    }
}
