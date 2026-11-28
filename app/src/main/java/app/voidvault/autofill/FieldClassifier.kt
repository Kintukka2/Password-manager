package app.voidvault.autofill

import android.text.InputType
import android.view.View
import java.util.Locale

/** What an input field is for, as far as Void is concerned. */
enum class FieldKind { USERNAME, PASSWORD, NEW_PASSWORD, OTP, NONE }

/**
 * A plain snapshot of one autofillable view, decoupled from [android.app.assist.AssistStructure] so
 * classification can be unit tested on the JVM. [T] is the field identifier (AutofillId on device).
 */
data class FieldNode<T>(
    val id: T,
    val autofillHints: List<String> = emptyList(),
    /** HTML tag from ViewNode.htmlInfo (e.g. "input"), null for native views. */
    val htmlTag: String? = null,
    /** HTML attributes, keys lower-cased. */
    val htmlAttributes: Map<String, String> = emptyMap(),
    val inputType: Int = 0,
    val idEntry: String? = null,
    val hint: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val maxLength: Int = -1,
    /** True when the view accepts text autofill values (AUTOFILL_TYPE_TEXT). */
    val isText: Boolean = true,
    val value: String? = null,
    /** Web domain of the nearest ancestor that declares one. */
    val webDomain: String? = null,
    val webScheme: String? = null,
    val focused: Boolean = false,
)

/** Field groups for one screen. */
data class FieldGroups<T>(
    val username: T? = null,
    val passwords: List<T> = emptyList(),
    val newPasswords: List<T> = emptyList(),
    val otps: List<T> = emptyList(),
    /** Web domain of the login fields (not of some unrelated iframe), when any. */
    val webDomain: String? = null,
    val webScheme: String? = null,
) {
    /**
     * Password fields to fill. A lone `new-password` field with no current-password field is almost
     * always a mislabelled login form, so it is filled too; password + confirm (sign-up) is not.
     */
    val fillPasswords: List<T> get() = passwords.ifEmpty { if (newPasswords.size == 1) newPasswords else emptyList() }

    val hasPassword: Boolean get() = passwords.isNotEmpty() || newPasswords.isNotEmpty()
    val hasLogin: Boolean get() = username != null || hasPassword
    val isEmpty: Boolean get() = !hasLogin && otps.isEmpty()

    /** Every field a dataset may touch. */
    val fillIds: List<T> get() = (listOfNotNull(username) + fillPasswords + otps).distinct()

    /** Every field relevant to saving. */
    val saveIds: List<T> get() = (listOfNotNull(username) + passwords + newPasswords).distinct()
}

/** Pure heuristics: decides a [FieldKind] from plain view metadata. */
object FieldClassifier {

    private val passwordHints = setOf("password", "current-password", "currentpassword")
    private val newPasswordHints = setOf("newpassword", "new-password")
    private val usernameHints = setOf(
        "username", "emailaddress", "email", "newusername", "new-username", "user", "login",
    )
    private val otpHints = setOf("smsotpcode", "2faappotpcode", "one-time-code", "otp", "onetimecode")

    /** Hints that positively say "this is not a login field". */
    private val foreignHintPrefixes = listOf(
        "creditcard", "cc-", "postal", "street", "address-", "birthdate", "birth", "gift", "upi",
        "personname", "person-name", "name", "given-name", "family-name", "organization", "promo",
    )

    private val ignoredHtmlTypes = setOf(
        "hidden", "submit", "button", "checkbox", "radio", "file", "image", "reset", "search",
        "date", "datetime-local", "month", "week", "time", "color", "range", "number-spinner",
    )

    // Keywords are matched against normalized text (lower-case letters and digits only).
    private val passwordWords = listOf(
        "password", "passwd", "passwort", "pass", "pwd", "pswd", "contrasena", "contraseña",
        "motdepasse", "senha", "parola", "wachtwoord", "passord", "losenord", "lösenord", "salasana",
        "adgangskode", "haslo", "hasło", "heslo", "jelszo", "jelszó", "sifre", "şifre", "пароль",
        "密码", "密碼", "パスワード", "비밀번호", "كلمةالمرور", "סיסמה",
    )
    private val passwordFalsePositives = listOf(
        "passport", "passenger", "bypass", "compass", "passage", "passive", "passthrough", "trespass",
    )
    private val newPasswordWords = listOf(
        "new", "confirm", "repeat", "retype", "reenter", "again", "verify", "neues", "neu", "nouveau",
        "nuevo", "nueva", "nuovo", "novo", "nova", "bestatig", "wiederhol",
    )
    private val usernameWords = listOf(
        "username", "user", "login", "email", "mail", "account", "userid", "loginid", "signin",
        "benutzer", "anmeld", "usuario", "utilisateur", "identifiant", "courriel", "correo", "utente",
        "gebruiker", "brukernavn", "anvandarnamn", "användarnamn", "kayttajatunnus", "käyttäjätunnus",
        "логин", "почта", "пользовател", "用户", "帳號", "账号", "ユーザー", "メール", "아이디", "사용자",
    )
    private val otpWords = listOf(
        "otp", "onetime", "2fa", "twofactor", "totp", "mfa", "verificationcode", "verifycode",
        "authcode", "authenticationcode", "securitycode", "logincode", "smscode", "2stepcode",
        "authenticator", "tokencode", "bestatigungscode", "codigodeverificacion", "codedeverification",
    )
    private val nonOtpCodes = listOf("zip", "postal", "post", "country", "area", "phone", "promo", "plz")
    private val excludedWords = listOf("search", "captcha", "promo", "coupon", "voucher", "query", "filter")

    fun normalize(s: String?): String =
        s.orEmpty().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun classify(node: FieldNode<*>): FieldKind {
        if (!node.isText) return FieldKind.NONE

        // 1. Explicit autofill hints.
        classifyHints(node.autofillHints)?.let { return it }

        // 2. HTML metadata (browsers, WebViews).
        if (node.htmlTag != null) classifyHtml(node)?.let { return it }

        // 3. inputType.
        classifyInputType(node)?.let { return it }

        // 4. Text heuristics on ids, hints and labels.
        classifyText(node)?.let { return it }

        // 5. A short numeric input of exactly six digits is almost always a one-time code.
        if (isNumeric(node.inputType) && node.maxLength == 6) return FieldKind.OTP
        return FieldKind.NONE
    }

    /** Null means "no decision"; NONE means "the hints say this is something else". */
    internal fun classifyHints(hints: List<String>): FieldKind? {
        if (hints.isEmpty()) return null
        val lower = hints.map { it.lowercase(Locale.ROOT).trim() }.filter { it.isNotEmpty() }
        for (h in lower) {
            when {
                h in newPasswordHints -> return FieldKind.NEW_PASSWORD
                h in otpHints || h.startsWith("smsotpcode") || h.startsWith("2faappotpcode") -> return FieldKind.OTP
            }
        }
        for (h in lower) {
            when (h) {
                in passwordHints, View.AUTOFILL_HINT_PASSWORD.lowercase(Locale.ROOT) -> return FieldKind.PASSWORD
                in usernameHints, View.AUTOFILL_HINT_USERNAME.lowercase(Locale.ROOT),
                View.AUTOFILL_HINT_EMAIL_ADDRESS.lowercase(Locale.ROOT) -> return FieldKind.USERNAME
            }
        }
        if (lower.any { h -> foreignHintPrefixes.any { h.startsWith(it) } }) return FieldKind.NONE
        return null
    }

    private fun classifyHtml(node: FieldNode<*>): FieldKind? {
        val attrs = node.htmlAttributes
        val tag = node.htmlTag?.lowercase(Locale.ROOT)
        if (tag != null && tag != "input" && tag != "textarea") return null
        val type = attrs["type"]?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (type in ignoredHtmlTypes) return FieldKind.NONE

        val autocomplete = attrs["autocomplete"]?.lowercase(Locale.ROOT)?.split(' ', '\t')?.filter { it.isNotBlank() }.orEmpty()
        for (token in autocomplete) {
            when (token) {
                "new-password" -> return FieldKind.NEW_PASSWORD
                "current-password" -> return FieldKind.PASSWORD
                "one-time-code" -> return FieldKind.OTP
                "username", "email" -> return FieldKind.USERNAME
                "cc-number", "cc-csc", "cc-exp", "cc-name", "postal-code", "tel", "name", "street-address" -> return FieldKind.NONE
            }
        }
        if (type == "password") return if (looksNew(textOf(node))) FieldKind.NEW_PASSWORD else FieldKind.PASSWORD
        if (type == "email") return FieldKind.USERNAME
        return null
    }

    private fun classifyInputType(node: FieldNode<*>): FieldKind? {
        val t = node.inputType
        val cls = t and InputType.TYPE_MASK_CLASS
        val variation = t and InputType.TYPE_MASK_VARIATION
        when (cls) {
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ->
                    return if (looksNew(textOf(node))) FieldKind.NEW_PASSWORD else FieldKind.PASSWORD
                // Keyboards and apps abuse VISIBLE_PASSWORD to disable suggestions; trust text first.
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> return classifyText(node) ?: FieldKind.PASSWORD
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> return FieldKind.USERNAME
            }
            InputType.TYPE_CLASS_NUMBER ->
                if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
                    val text = classifyText(node)
                    if (text == FieldKind.OTP) return FieldKind.OTP
                    return if (looksNew(textOf(node))) FieldKind.NEW_PASSWORD else FieldKind.PASSWORD
                }
        }
        return null
    }

    private fun classifyText(node: FieldNode<*>): FieldKind? {
        val text = textOf(node)
        if (text.isEmpty()) return null
        if (excludedWords.any { it in text }) return FieldKind.NONE
        if (otpWords.any { it in text }) return FieldKind.OTP
        if (isNumeric(node.inputType) && "code" in text && nonOtpCodes.none { it in text }) return FieldKind.OTP
        if (looksPassword(text)) return if (looksNew(text)) FieldKind.NEW_PASSWORD else FieldKind.PASSWORD
        if (usernameWords.any { it in text }) return FieldKind.USERNAME
        return null
    }

    private fun looksPassword(text: String): Boolean {
        if (passwordWords.none { it in text }) return false
        // "passport_number" is not a password; "passport_password" still is.
        val stripped = passwordFalsePositives.fold(text) { acc, fp -> acc.replace(fp, "") }
        return passwordWords.any { it in stripped }
    }

    private fun looksNew(text: String): Boolean = newPasswordWords.any { it in text }

    /** Concatenated normalized identifiers and labels of a node. */
    internal fun textOf(node: FieldNode<*>): String = buildString {
        append(normalize(node.idEntry)); append(' ')
        append(normalize(node.hint)); append(' ')
        append(normalize(node.contentDescription)); append(' ')
        for (k in listOf("name", "id", "placeholder", "aria-label", "label", "title")) {
            append(normalize(node.htmlAttributes[k])); append(' ')
        }
    }.trim()

    private fun isNumeric(inputType: Int) = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER

    /** Could this unclassified field be the username for a following password field? */
    fun isUsernameCandidate(node: FieldNode<*>): Boolean {
        if (!node.isText) return false
        if (node.htmlTag != null) {
            val type = node.htmlAttributes["type"]?.lowercase(Locale.ROOT)?.trim().orEmpty()
            if (type !in setOf("", "text", "email", "tel")) return false
            if (node.htmlTag.lowercase(Locale.ROOT) == "textarea") return false
        }
        val cls = node.inputType and InputType.TYPE_MASK_CLASS
        if (node.inputType != 0 && cls != InputType.TYPE_CLASS_TEXT && cls != InputType.TYPE_CLASS_PHONE) return false
        if (node.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) return false
        val text = textOf(node)
        if (excludedWords.any { it in text }) return false
        return true
    }

    /** Groups an ordered (traversal order) list of nodes into login fields. */
    fun <T> assemble(all: List<FieldNode<T>>): FieldGroups<T> {
        val allKinds = all.map { classify(it) }

        // Anchor: the focused login field, else the first password, username or OTP field.
        fun firstOf(vararg k: FieldKind) = allKinds.indexOfFirst { it in k }.takeIf { it >= 0 }
        val anchorIdx = all.indices.firstOrNull { all[it].focused && allKinds[it] != FieldKind.NONE }
            ?: firstOf(FieldKind.PASSWORD, FieldKind.NEW_PASSWORD)
            ?: firstOf(FieldKind.USERNAME)
            ?: firstOf(FieldKind.OTP)
            ?: return FieldGroups()
        val anchor = all[anchorIdx]

        // Only fields from the anchor's frame: a login form must never pull in a field from another
        // origin (an ad or tracker iframe would otherwise receive the username or password).
        val domain = anchor.webDomain?.lowercase(Locale.ROOT)
        val keep = all.indices.filter { all[it].webDomain?.lowercase(Locale.ROOT) == domain }
        val nodes = keep.map { all[it] }
        val kinds = keep.map { allKinds[it] }

        val passwords = nodes.filterIndexed { i, _ -> kinds[i] == FieldKind.PASSWORD }.map { it.id }
        val newPasswords = nodes.filterIndexed { i, _ -> kinds[i] == FieldKind.NEW_PASSWORD }.map { it.id }
        val otps = nodes.filterIndexed { i, _ -> kinds[i] == FieldKind.OTP }.map { it.id }

        val firstPwd = kinds.indexOfFirst { it == FieldKind.PASSWORD || it == FieldKind.NEW_PASSWORD }
        val userIdx = kinds.indices.filter { kinds[it] == FieldKind.USERNAME }
        val usernameIndex: Int? = when {
            userIdx.isNotEmpty() && firstPwd >= 0 -> userIdx.lastOrNull { it < firstPwd } ?: userIdx.first()
            userIdx.isNotEmpty() -> userIdx.first()
            firstPwd > 0 -> (firstPwd - 1 downTo 0).firstOrNull { kinds[it] == FieldKind.NONE && isUsernameCandidate(nodes[it]) }
            else -> null
        }

        return FieldGroups(
            username = usernameIndex?.let { nodes[it].id },
            passwords = passwords,
            newPasswords = newPasswords,
            otps = otps,
            webDomain = anchor.webDomain,
            webScheme = anchor.webScheme,
        )
    }

    /** Values typed into a form, for saving. Prefers the new password on change-password forms. */
    fun <T> extractCredentials(nodes: List<FieldNode<T>>, groups: FieldGroups<T>): Pair<String?, String?> {
        val byId = nodes.associateBy { it.id }
        fun v(id: T?) = id?.let { byId[it]?.value }?.takeIf { it.isNotEmpty() }
        val username = v(groups.username)?.trim()
        val password = groups.newPasswords.firstNotNullOfOrNull { v(it) } ?: groups.passwords.firstNotNullOfOrNull { v(it) }
        return username to password
    }
}
