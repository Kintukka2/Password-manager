package app.voidvault.autofill

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldClassifierTest {
    private val textPassword = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    private val textEmail = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
    private val plainText = InputType.TYPE_CLASS_TEXT
    private val number = InputType.TYPE_CLASS_NUMBER

    private fun n(id: Int, block: FieldNode<Int>.() -> FieldNode<Int> = { this }) = FieldNode(id).block()
    private fun kind(node: FieldNode<Int>) = FieldClassifier.classify(node)

    @Test fun hintsWin() {
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(autofillHints = listOf("password"), inputType = plainText) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(autofillHints = listOf("emailAddress")) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(autofillHints = listOf("username")) }))
        assertEquals(FieldKind.NEW_PASSWORD, kind(n(1) { copy(autofillHints = listOf("newPassword")) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(autofillHints = listOf("current-password")) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(autofillHints = listOf("smsOTPCode")) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(autofillHints = listOf("smsOTPCode3")) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(autofillHints = listOf("creditCardNumber"), idEntry = "password") }))
    }

    @Test fun htmlAttributes() {
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "password")) }))
        assertEquals(FieldKind.NEW_PASSWORD, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "password", "name" to "confirm_password")) }))
        assertEquals(FieldKind.NEW_PASSWORD, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "password", "autocomplete" to "new-password")) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "email")) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "text", "autocomplete" to "section-login username")) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("autocomplete" to "one-time-code")) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "text", "name" to "login_field")) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "hidden", "name" to "password")) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(htmlTag = "input", htmlAttributes = mapOf("type" to "search", "name" to "q")) }))
    }

    @Test fun inputTypes() {
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(inputType = textPassword) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(inputType = textEmail) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) }))
        // VISIBLE_PASSWORD abused to suppress suggestions on a username field.
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, idEntry = "username") }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) }))
    }

    @Test fun textHeuristics() {
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(idEntry = "et_pwd", inputType = plainText) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(hint = "Passwort", inputType = plainText) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(hint = "Mot de passe", inputType = plainText) }))
        assertEquals(FieldKind.PASSWORD, kind(n(1) { copy(hint = "Contraseña", inputType = plainText) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(idEntry = "login_email", inputType = plainText) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(hint = "E-Mail", inputType = plainText) }))
        assertEquals(FieldKind.USERNAME, kind(n(1) { copy(hint = "Benutzername", inputType = plainText) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(idEntry = "passport_number", inputType = plainText) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(idEntry = "search_user", inputType = plainText) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(idEntry = "first_name", inputType = plainText) }))
    }

    @Test fun otpDetection() {
        assertEquals(FieldKind.OTP, kind(n(1) { copy(idEntry = "otp_input", inputType = number) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(hint = "Verification code", inputType = plainText) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(hint = "Code", inputType = number) }))
        assertEquals(FieldKind.OTP, kind(n(1) { copy(inputType = number, maxLength = 6) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(hint = "ZIP code", inputType = number) }))
        assertEquals(FieldKind.NONE, kind(n(1) { copy(inputType = number, maxLength = 4) }))
    }

    @Test fun nonTextIgnored() {
        assertEquals(FieldKind.NONE, kind(n(1) { copy(isText = false, autofillHints = listOf("password")) }))
    }

    @Test fun assemblesNativeLogin() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(idEntry = "toolbar_search", inputType = plainText) },
                n(2) { copy(inputType = textEmail) },
                n(3) { copy(inputType = textPassword) },
            ),
        )
        assertEquals(2, g.username)
        assertEquals(listOf(3), g.passwords)
        assertEquals(listOf(2, 3), g.fillIds)
        assertTrue(g.hasPassword)
    }

    @Test fun passwordOnlyTakesPrecedingTextFieldAsUsername() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(inputType = plainText, hint = "Search", idEntry = "q") },
                n(2) { copy(inputType = plainText, idEntry = "field_a") },
                n(3) { copy(inputType = textPassword) },
            ),
        )
        assertEquals(2, g.username)
    }

    @Test fun usernameClosestBeforePasswordWins() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(inputType = textEmail, idEntry = "newsletter_email") },
                n(2) { copy(inputType = plainText, idEntry = "username") },
                n(3) { copy(inputType = textPassword) },
            ),
        )
        assertEquals(2, g.username)
    }

    @Test fun signupDoesNotFillPasswords() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(autofillHints = listOf("newUsername")) },
                n(2) { copy(autofillHints = listOf("newPassword")) },
                n(3) { copy(autofillHints = listOf("newPassword")) },
            ),
        )
        assertTrue(g.fillPasswords.isEmpty())
        assertEquals(listOf(2, 3), g.newPasswords)
        assertEquals(listOf(1, 2, 3), g.saveIds)
    }

    @Test fun loneNewPasswordIsFilled() {
        val g = FieldClassifier.assemble(listOf(n(1) { copy(inputType = textEmail) }, n(2) { copy(autofillHints = listOf("new-password")) }))
        assertEquals(listOf(2), g.fillPasswords)
    }

    @Test fun webDomainComesFromLoginFields() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(inputType = plainText, idEntry = "ad_box", webDomain = "ads.example.net") },
                n(2) { copy(inputType = textEmail, webDomain = "github.com", webScheme = "https") },
                n(3) { copy(inputType = textPassword, webDomain = "github.com", webScheme = "https") },
            ),
        )
        assertEquals("github.com", g.webDomain)
        assertEquals("https", g.webScheme)
    }

    @Test fun ignoresFieldsFromOtherFrames() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(inputType = textEmail, webDomain = "tracker.example") },
                n(2) { copy(inputType = plainText, idEntry = "field_a", webDomain = "tracker.example") },
                n(3) { copy(inputType = textPassword, webDomain = "bank.com") },
                n(4) { copy(inputType = textPassword, webDomain = "evil.example") },
            ),
        )
        assertNull(g.username)
        assertEquals(listOf(3), g.passwords)
        assertEquals("bank.com", g.webDomain)
    }

    @Test fun focusedFieldPicksTheFrame() {
        val g = FieldClassifier.assemble(
            listOf(
                n(1) { copy(inputType = textPassword, webDomain = "a.com") },
                n(2) { copy(inputType = textEmail, webDomain = "b.com", focused = true) },
                n(3) { copy(inputType = textPassword, webDomain = "b.com") },
            ),
        )
        assertEquals(2, g.username)
        assertEquals(listOf(3), g.passwords)
        assertEquals("b.com", g.webDomain)
    }

    @Test fun emptyScreen() {
        val g = FieldClassifier.assemble(listOf(n(1) { copy(inputType = plainText, idEntry = "comment") }))
        assertTrue(g.isEmpty)
        assertNull(g.username)
    }

    @Test fun extractPrefersNewPassword() {
        val nodes = listOf(
            n(1) { copy(inputType = textEmail, value = " me@x.com ") },
            n(2) { copy(autofillHints = listOf("current-password"), value = "old") },
            n(3) { copy(autofillHints = listOf("new-password"), value = "fresh") },
        )
        val g = FieldClassifier.assemble(nodes)
        assertEquals("me@x.com" to "fresh", FieldClassifier.extractCredentials(nodes, g))
    }

    @Test fun extractFallsBackToCurrentPassword() {
        val nodes = listOf(n(1) { copy(inputType = textEmail, value = "") }, n(2) { copy(inputType = textPassword, value = "pw") })
        val g = FieldClassifier.assemble(nodes)
        assertEquals(null to "pw", FieldClassifier.extractCredentials(nodes, g))
    }
}
