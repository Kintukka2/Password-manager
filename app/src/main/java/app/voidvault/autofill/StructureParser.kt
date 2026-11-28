package app.voidvault.autofill

import android.app.assist.AssistStructure
import android.app.assist.AssistStructure.ViewNode
import android.view.View
import android.view.autofill.AutofillId
import java.util.Locale

/** Result of walking one screen. */
data class ParsedScreen(
    val nodes: List<FieldNode<AutofillId>>,
    val groups: FieldGroups<AutofillId>,
    val requester: Requester,
)

/** Turns an [AssistStructure] into plain [FieldNode]s and classifies them with [FieldClassifier]. */
object StructureParser {
    private const val MAX_NODES = 2000

    fun parse(structure: AssistStructure, signers: PackageSigners): ParsedScreen {
        val out = ArrayList<FieldNode<AutofillId>>()
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i)?.rootViewNode ?: continue
            walk(root, null, null, out, 0)
        }
        val groups = FieldClassifier.assemble(out)
        val pkg = structure.activityComponent?.packageName
        val requester = Requester.of(groups.webDomain, groups.webScheme, pkg, signers)
        // Pin app links to the signer only for real apps (browsers are never linked).
        val withSigner = requester.appPackage?.let { requester.copy(appSigner = signers.currentDigest(it)) } ?: requester
        return ParsedScreen(out, groups, withSigner)
    }

    private fun walk(node: ViewNode, domain: String?, scheme: String?, out: MutableList<FieldNode<AutofillId>>, depth: Int) {
        if (out.size >= MAX_NODES || depth > 64) return
        val important = node.importantForAutofill
        if (important == View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS) return
        if (node.visibility != View.VISIBLE) return

        val d = node.webDomain?.takeIf { it.isNotBlank() } ?: domain
        val s = if (node.webDomain?.isNotBlank() == true) node.webScheme else scheme

        val skipSelf = important == View.IMPORTANT_FOR_AUTOFILL_NO
        val id = node.autofillId
        if (!skipSelf && id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && node.isEnabled) {
            out += toFieldNode(node, id, d, s)
        }
        if (important == View.IMPORTANT_FOR_AUTOFILL_YES_EXCLUDE_DESCENDANTS) return
        for (c in 0 until node.childCount) {
            node.getChildAt(c)?.let { walk(it, d, s, out, depth + 1) }
        }
    }

    private fun toFieldNode(node: ViewNode, id: AutofillId, domain: String?, scheme: String?): FieldNode<AutofillId> {
        val html = node.htmlInfo
        val attrs = html?.attributes?.mapNotNull { p ->
            val k = p.first?.lowercase(Locale.ROOT) ?: return@mapNotNull null
            k to (p.second ?: "")
        }?.toMap().orEmpty()
        val value = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
        return FieldNode(
            id = id,
            autofillHints = node.autofillHints?.filterNotNull().orEmpty(),
            htmlTag = html?.tag,
            htmlAttributes = attrs,
            inputType = node.inputType,
            idEntry = node.idEntry,
            hint = node.hint,
            contentDescription = node.contentDescription?.toString(),
            className = node.className,
            maxLength = attrs["maxlength"]?.toIntOrNull() ?: node.maxTextLength,
            isText = true,
            value = value,
            webDomain = domain,
            webScheme = scheme,
            focused = node.isFocused,
        )
    }
}
