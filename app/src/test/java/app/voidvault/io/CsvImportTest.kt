package app.voidvault.io

import app.voidvault.vault.CardData
import app.voidvault.vault.ItemType
import app.voidvault.vault.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportTest {
    @Test fun rfc4180Parsing() {
        val rows = Csv.parse("\uFEFFa,\"b,c\",\"d \"\"q\"\" e\"\r\n\"multi\nline\",,x\r\nlast,row,\"\"")
        assertEquals(listOf(listOf("a", "b,c", "d \"q\" e"), listOf("multi\nline", "", "x"), listOf("last", "row", "")), rows)
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), Csv.parse("a,b\nc,d\n"))
    }

    @Test fun bitwarden() {
        val csv = """
            folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
            Social,1,login,Twitter,"line1
            line2",,0,"https://twitter.com,https://x.com",me@x.com,"p,a""ss",otpauth://totp/X?secret=JBSWY3DPEHPK3PXP
            ,,note,My Note,secret text,,0,,,,
            ,,login,,,,0,,,,
        """.trimIndent()
        val r = CsvImport.parse(csv)
        assertEquals("Bitwarden", r.source)
        assertEquals(2, r.items.size); assertEquals(1, r.skipped)
        val t = r.items[0]
        assertEquals("Twitter", t.title); assertEquals("me@x.com", t.username); assertEquals("p,a\"ss", t.password)
        assertEquals(listOf("https://twitter.com", "https://x.com"), t.urls)
        assertEquals("line1\nline2", t.notes); assertTrue(t.favorite); assertEquals(listOf("Social"), t.tags)
        assertTrue(t.totp.startsWith("otpauth://"))
        assertEquals(ItemType.NOTE, r.items[1].type); assertEquals("secret text", r.items[1].notes)
    }

    @Test fun chrome() {
        val r = CsvImport.parse("name,url,username,password,note\r\naccounts.google.com,https://accounts.google.com/,bob,hunter2,\r\n,https://www.reddit.com/login,red,pw,hi\r\n")
        assertEquals("Chrome / Edge", r.source)
        assertEquals(2, r.items.size)
        assertEquals("accounts.google.com", r.items[0].title)
        assertEquals("reddit.com", r.items[1].title) // falls back to host
        assertEquals("hi", r.items[1].notes)
    }

    @Test fun lastPass() {
        val csv = "url,username,password,totp,extra,name,grouping,fav\n" +
            "https://github.com/login,octo,gh-pass,JBSWY3DPEHPK3PXP,some notes,GitHub,Dev,1\n" +
            "http://sn,,,,\"just a secure note\",Wifi,,0\n" +
            "http://sn,,,,\"NoteType:Credit Card\nLanguage:en-US\nName on Card:Jane Doe\nType:Visa\nNumber:4111111111111111\nSecurity Code:123\nStart Date:,\nExpiration Date:March,2028\nNotes:my card\",Visa,,0\n"
        val r = CsvImport.parse(csv)
        assertEquals("LastPass", r.source)
        assertEquals(3, r.items.size)
        val gh = r.items[0]
        assertEquals("GitHub", gh.title); assertEquals("octo", gh.username); assertEquals("JBSWY3DPEHPK3PXP", gh.totp)
        assertEquals(listOf("Dev"), gh.tags); assertTrue(gh.favorite)
        assertEquals(ItemType.NOTE, r.items[1].type); assertTrue(r.items[1].urls.isEmpty())
        val card = r.items[2]
        assertEquals(ItemType.CARD, card.type)
        assertEquals(CardData("Jane Doe", "4111111111111111", "03/28", "123", ""), card.card)
        assertEquals("my card", card.notes)
    }

    @Test fun onePassword() {
        val csv = "\"Title\",\"Url\",\"Username\",\"Password\",\"OTPAuth\",\"Favorite\",\"Archived\",\"Tags\",\"Notes\"\n" +
            "\"Amazon\",\"https://amazon.com\",\"jeff\",\"pw1\",\"otpauth://totp/A?secret=JBSWY3DPEHPK3PXP\",\"true\",\"false\",\"shopping,personal\",\"n\"\n"
        val r = CsvImport.parse(csv)
        assertEquals("1Password", r.source)
        val a = r.items.single()
        assertEquals("Amazon", a.title); assertTrue(a.favorite); assertEquals(listOf("shopping", "personal"), a.tags)
        assertTrue(a.totp.startsWith("otpauth"))
    }

    @Test fun apple() {
        val csv = "Title,URL,Username,Password,Notes,OTPAuth\n" +
            "example.com (alice),https://example.com/,alice,pa\$\$,,otpauth://totp/example.com:alice?secret=JBSWY3DPEHPK3PXP&issuer=example.com\n"
        val r = CsvImport.parse(csv)
        assertEquals("Apple Passwords", r.source)
        assertEquals("pa\$\$", r.items.single().password)
        assertEquals(listOf("https://example.com/"), r.items.single().urls)
    }

    @Test fun protonPass() {
        val csv = "type,name,url,email,username,password,note,totp,createTime,modifyTime,vault\n" +
            "login,Proton,https://proton.me,me@proton.me,,pp,,,1700000000,1700000000,Personal\n" +
            "note,Diary,,,,,dear diary,,1700000000,1700000000,Personal\n" +
            "identity,Me,,,,,,,1700000000,1700000000,Personal\n"
        val r = CsvImport.parse(csv)
        assertEquals("Proton Pass", r.source)
        assertEquals(2, r.items.size); assertEquals(1, r.skipped)
        assertEquals("me@proton.me", r.items[0].username) // email fallback
        assertEquals(listOf("Personal"), r.items[0].tags)
        assertEquals(ItemType.NOTE, r.items[1].type)
    }

    @Test fun firefoxAndDashlaneAndNordPassAndKeePassXC() {
        val ff = CsvImport.parse("\"url\",\"username\",\"password\",\"httpRealm\",\"formActionOrigin\",\"guid\",\"timeCreated\",\"timeLastUsed\",\"timePasswordChanged\"\n" +
            "\"https://www.mozilla.org\",\"moz\",\"fx\",,\"https://www.mozilla.org\",\"{x}\",\"1\",\"1\",\"1\"\n")
        assertEquals("Firefox", ff.source); assertEquals("mozilla.org", ff.items.single().title)

        val dl = CsvImport.parse("username,username2,username3,title,password,note,url,category,otpSecret\nbob,,,Site,pw,,https://site.com,Work,\n")
        assertEquals("Dashlane", dl.source); assertEquals(listOf("Work"), dl.items.single().tags)

        val np = CsvImport.parse("name,url,additional_urls,username,password,note,cardholdername,cardnumber,cvc,pin,expirydate,zipcode,folder,full_name,phone_number,email,address1,address2,city,country,state,type\n" +
            "Bank,https://bank.com,\"[\"\"https://login.bank.com\"\"]\",u,p,,,,,,,,Money,,,,,,,,,password\n" +
            "Visa,,,,,,Jane,4111111111111111,999,1234,12/29,,,,,,,,,,,credit_card\n")
        assertEquals("NordPass", np.source)
        assertEquals(listOf("https://bank.com", "https://login.bank.com"), np.items[0].urls)
        assertEquals(CardData("Jane", "4111111111111111", "12/29", "999", "1234"), np.items[1].card)

        val kp = CsvImport.parse("\"Group\",\"Title\",\"Username\",\"Password\",\"URL\",\"Notes\",\"TOTP\",\"Icon\",\"Last Modified\",\"Created\"\n" +
            "\"Root/Email\",\"Mail\",\"m\",\"pw\",\"https://mail.com\",\"\",\"\",\"0\",\"2024-01-01\",\"2024-01-01\"\n")
        assertEquals("KeePassXC", kp.source); assertEquals(listOf("Email"), kp.items.single().tags)
    }

    @Test fun headerlessKeeper() {
        val r = CsvImport.parse("Work,Jira,jdoe,pw123,https://jira.example.com,some notes,,TFC:Keeper,otpauth://totp/x?secret=JBSWY3DPEHPK3PXP\n")
        assertEquals("Keeper", r.source)
        val i = r.items.single()
        assertEquals("Jira", i.title); assertEquals("jdoe", i.username); assertEquals(listOf("Work"), i.tags)
        assertTrue(i.totp.startsWith("otpauth"))
    }

    @Test fun enpass() {
        val r = CsvImport.parse("\"Gmail\",\"Username\",\"me\",\"Password\",\"pw\",\"Website\",\"https://mail.google.com\",\"a note\"\n")
        assertEquals("Enpass", r.source)
        val i = r.items.single()
        assertEquals("me", i.username); assertEquals("pw", i.password); assertEquals("a note", i.notes)
    }

    @Test fun genericFallbackAndSemicolons() {
        val r = CsvImport.parse("Account;Login Name;Password;Web Site;Comments\nForum;neo;matrix;forum.example;\"a;b\"\n")
        assertEquals("CSV", r.source)
        val i = r.items.single()
        assertEquals("Forum", i.title); assertEquals("neo", i.username); assertEquals("matrix", i.password)
        assertEquals(listOf("forum.example"), i.urls); assertEquals("a;b", i.notes)
        assertTrue(CsvImport.parse("").items.isEmpty())
    }

    @Test fun exportRoundtrip() {
        val items = listOf(
            VaultItem(title = "Site, Inc", username = "u", password = "=p\"w,\n", urls = listOf("https://a.com", "https://b.com"),
                totp = "JBSWY3DPEHPK3PXP", notes = "multi\nline", tags = listOf("Work"), favorite = true),
            VaultItem(type = ItemType.NOTE, title = "N", notes = "note body"),
            VaultItem(type = ItemType.CARD, title = "Visa", card = CardData("J", "4111", "01/30", "123")),
        )
        val csv = CsvExport.export(items)
        assertTrue(csv.startsWith(CsvExport.HEADER.joinToString(",")))
        val back = CsvImport.parse(csv)
        assertEquals("Bitwarden", back.source)
        assertEquals(3, back.items.size)
        val a = back.items[0]
        assertEquals(items[0].title, a.title); assertEquals(items[0].password, a.password); assertEquals(items[0].urls, a.urls)
        assertEquals(items[0].notes, a.notes); assertEquals(items[0].tags, a.tags); assertTrue(a.favorite); assertEquals(items[0].totp, a.totp)
        assertEquals(ItemType.NOTE, back.items[1].type)
        assertTrue(back.items[2].notes.contains("Number: 4111"))
        assertFalse(back.items[1].favorite)
    }
}
