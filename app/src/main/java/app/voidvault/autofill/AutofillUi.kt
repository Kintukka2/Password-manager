package app.voidvault.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.slice.Slice
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import app.voidvault.R
import app.voidvault.totp.Totp
import app.voidvault.vault.VaultItem
import java.util.concurrent.atomic.AtomicInteger

/** The fields a dataset fills, passed to [AutofillUnlockActivity] through intent extras. */
data class FillTargets(
    val username: AutofillId? = null,
    val passwords: List<AutofillId> = emptyList(),
    val otps: List<AutofillId> = emptyList(),
) {
    val all: List<AutofillId> get() = (listOfNotNull(username) + passwords + otps).distinct()
    val isEmpty: Boolean get() = all.isEmpty()

    companion object {
        fun of(groups: FieldGroups<AutofillId>) = FillTargets(groups.username, groups.fillPasswords, groups.otps)
    }
}

/** Intent contract between [VoidAutofillService] and [AutofillUnlockActivity]. */
object AutofillContract {
    const val MODE_PICK = "pick"          // unlock if needed, then choose any login
    const val MODE_FILL_ITEM = "fill"     // fill one trusted match (unlocking if needed)
    const val MODE_CONFIRM = "confirm"    // fill one match only after explicit confirmation (look-alike app, http page)
    const val MODE_SAVE = "save"          // unlock if needed, then save a captured login

    private const val EXTRA_MODE = "void.autofill.mode"
    private const val EXTRA_USERNAME_ID = "void.autofill.username_id"
    private const val EXTRA_PASSWORD_IDS = "void.autofill.password_ids"
    private const val EXTRA_OTP_IDS = "void.autofill.otp_ids"
    private const val EXTRA_WEB_DOMAIN = "void.autofill.web_domain"
    private const val EXTRA_WEB_SCHEME = "void.autofill.web_scheme"
    private const val EXTRA_PACKAGE = "void.autofill.package"
    private const val EXTRA_ITEM_ID = "void.autofill.item_id"
    private const val EXTRA_SAVE_TOKEN = "void.autofill.save_token"

    data class Request(
        val mode: String,
        val targets: FillTargets,
        val requester: Requester,
        val itemId: String?,
        val saveToken: String?,
    )

    private val requestCodes = AtomicInteger(1)

    fun intent(context: Context, mode: String, targets: FillTargets, requester: Requester, itemId: String? = null, saveToken: String? = null): Intent =
        Intent(context, AutofillUnlockActivity::class.java).apply {
            putExtra(EXTRA_MODE, mode)
            targets.username?.let { putExtra(EXTRA_USERNAME_ID, it) }
            putParcelableArrayListExtra(EXTRA_PASSWORD_IDS, ArrayList(targets.passwords))
            putParcelableArrayListExtra(EXTRA_OTP_IDS, ArrayList(targets.otps))
            putExtra(EXTRA_WEB_DOMAIN, requester.webDomain)
            putExtra(EXTRA_WEB_SCHEME, requester.webScheme)
            putExtra(EXTRA_PACKAGE, requester.packageName)
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_SAVE_TOKEN, saveToken)
        }

    /**
     * Autofill authentication needs a mutable PendingIntent: the framework adds the client state and
     * assist structure to it. The intent is explicit, so mutability cannot be abused to redirect it.
     */
    fun sender(context: Context, intent: Intent): IntentSender =
        PendingIntent.getActivity(
            context, requestCodes.getAndIncrement(), intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
        ).intentSender

    fun read(intent: Intent): Request? {
        val mode = intent.getStringExtra(EXTRA_MODE) ?: return null
        return Request(
            mode = mode,
            targets = FillTargets(
                username = intent.getParcelableExtra(EXTRA_USERNAME_ID, AutofillId::class.java),
                passwords = intent.getParcelableArrayListExtra(EXTRA_PASSWORD_IDS, AutofillId::class.java).orEmpty(),
                otps = intent.getParcelableArrayListExtra(EXTRA_OTP_IDS, AutofillId::class.java).orEmpty(),
            ),
            // Already vetted by the service; rebuild without re-trusting anything new.
            requester = Requester(
                webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN),
                webScheme = intent.getStringExtra(EXTRA_WEB_SCHEME),
                packageName = intent.getStringExtra(EXTRA_PACKAGE),
            ),
            itemId = intent.getStringExtra(EXTRA_ITEM_ID),
            saveToken = intent.getStringExtra(EXTRA_SAVE_TOKEN),
        )
    }
}

/** Builds dropdown (RemoteViews) and keyboard (inline) presentations in the Void style. */
class PresentationFactory(private val context: Context, inlineRequest: InlineSuggestionsRequest?) {
    private val specs: List<InlinePresentationSpec> = inlineRequest?.inlinePresentationSpecs.orEmpty()
    private val maxInline: Int = if (specs.isEmpty()) 0 else inlineRequest?.maxSuggestionCount ?: 0
    private var inlineUsed = 0

    /** Inline slots still available, keeping [reserve] for later entries. */
    fun inlineAvailable(reserve: Int = 0): Boolean = inlineUsed < maxInline - reserve

    fun build(title: String, subtitle: String?, description: String, inline: Boolean = true): Presentations {
        val builder = Presentations.Builder().setMenuPresentation(remoteViews(title, subtitle, description))
        if (inline && inlineUsed < maxInline) {
            inlinePresentation(title, subtitle, description, specs[minOf(inlineUsed, specs.lastIndex)])?.let {
                builder.setInlinePresentation(it)
                inlineUsed++
            }
        }
        return builder.build()
    }

    private fun remoteViews(title: String, subtitle: String?, description: String): RemoteViews {
        val text = SpannableStringBuilder(title)
        text.setSpan(ForegroundColorSpan(Color.WHITE), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!subtitle.isNullOrBlank()) {
            val start = text.length
            text.append('\n').append(subtitle)
            text.setSpan(ForegroundColorSpan(SECONDARY), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(0.8f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(TypefaceSpan(Typeface.MONOSPACE), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else {
            text.setSpan(StyleSpan(Typeface.NORMAL), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, text)
            setTextColor(android.R.id.text1, Color.WHITE)
            setInt(android.R.id.text1, "setBackgroundColor", Color.BLACK)
            setContentDescription(android.R.id.text1, description)
        }
    }

    @SuppressLint("RestrictedApi")
    private fun inlinePresentation(title: String, subtitle: String?, description: String, spec: InlinePresentationSpec): InlinePresentation? {
        val versions = UiVersions.getVersions(spec.style)
        if (!versions.contains(UiVersions.INLINE_UI_VERSION_1)) return null
        return runCatching {
            val builder = InlineSuggestionUi.newContentBuilder(attribution())
                .setTitle(title)
                .setContentDescription(description)
                .setStartIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            if (!subtitle.isNullOrBlank()) builder.setSubtitle(subtitle)
            val slice: Slice = builder.build().slice
            InlinePresentation(slice, spec, false)
        }.getOrNull()
    }

    /** Long-press target for inline chips: opens Void itself. */
    private fun attribution(): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent().setPackage(context.packageName)
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private val SECONDARY = Color.rgb(0x8C, 0x8C, 0x8C)
    }
}

/** Dataset construction shared by the service (unlocked) and the activity (auth results). */
object Datasets {

    /** Current TOTP code for an item, or null. */
    fun totpCode(item: VaultItem): String? =
        item.totp.takeIf { it.isNotBlank() }?.let { Totp.parse(it) }?.let { Totp.code(it) }

    /** Field values to fill for [item]. Computed fresh, so TOTP codes are current. */
    fun values(item: VaultItem, targets: FillTargets): List<Pair<AutofillId, String>> {
        val out = ArrayList<Pair<AutofillId, String>>()
        if (item.username.isNotEmpty()) targets.username?.let { out += it to item.username }
        if (item.password.isNotEmpty()) targets.passwords.forEach { out += it to item.password }
        if (targets.otps.isNotEmpty()) {
            totpCode(item)?.let { code ->
                if (targets.otps.size > 1 && targets.otps.size == code.length) {
                    // One box per digit.
                    targets.otps.forEachIndexed { i, id -> out += id to code[i].toString() }
                } else {
                    out += targets.otps.first() to code
                }
            }
        }
        return out
    }

    /**
     * A dataset carrying values. Password fields get no filter pattern so typing into them never
     * narrows the list (which would leak the stored password a character at a time).
     */
    fun filled(item: VaultItem, targets: FillTargets, presentations: Presentations?): Dataset? {
        val values = values(item, targets)
        if (values.isEmpty()) return null
        val builder = if (presentations != null) Dataset.Builder(presentations) else Dataset.Builder()
        builder.setId(item.id)
        for ((id, value) in values) {
            val field = Field.Builder().setValue(AutofillValue.forText(value))
            if (id in targets.passwords || id in targets.otps) field.setFilter(null)
            builder.setField(id, field.build())
        }
        return builder.build()
    }

    /** A dataset whose selection launches [AutofillUnlockActivity]; values arrive in its result. */
    fun authenticated(ids: List<AutofillId>, presentations: Presentations, sender: IntentSender, id: String? = null): Dataset {
        val builder = Dataset.Builder(presentations).setAuthentication(sender)
        id?.let { builder.setId(it) }
        for (autofillId in ids) builder.setField(autofillId, Field.Builder().setFilter(null).build())
        return builder.build()
    }
}
