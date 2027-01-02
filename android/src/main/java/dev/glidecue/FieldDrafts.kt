package dev.glidecue

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo as Node

/** The typed goal is the only source of targets and literal values. */
internal data class FieldDraft(val field:String, val value:String) {
    private fun editor(root:Node, node:Node): Boolean {
        val checks=DraftEditors(root.packageName?.toString() ?: return false,root.windowId)
        if (!checks.validEdit(node) || !checks.editNamed(node,field)) return false
        val labels=listOfNotNull(node.hintText,node.contentDescription,
            node.labeledBy?.takeUnless { it.isPassword }?.text)
        return labels.any { it.toString().trim()==field }
    }

    fun resolve(root:Node):Node? {
        val checks=DraftEditors(root.packageName?.toString() ?: return null,root.windowId)
        return checks.namedEditors(root,listOf(field))?.get(field)?.takeIf { editor(root,it) }
    }

    fun write(root:Node, expected:Node):Boolean {
        val live=resolve(root) ?: return false
        if (live!=expected || !live.refresh() || !editor(root,live) ||
            (!live.isShowingHintText && !live.text.isNullOrEmpty())) return false
        return live.performAction(Node.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
        })
    }

    fun verified(root:Node, expected:Node) = expected.refresh() && editor(root,expected) &&
        verifiedDraft(value,expected)
}

private val fieldFirst=Regex("""(?i)(?:please )?(?:fill|set) (?:the )?(?:field )?"([^"\\]{1,60})" (?:with|to) "([^"\\]{1,120})"[.!]?""")
private val valueFirst=Regex("""(?i)(?:please )?(?:put|type|enter|write) "([^"\\]{1,120})" (?:in|into) (?:the )?(?:field )?"([^"\\]{1,60})"[.!]?""")
// With no quotes, require explicit boundaries. Do not interpret trailing
// instructions as the user's field value, or infer missing text from a page.
private val plainField=Regex("""(?i)(?:(?:can|could|would) you )?(?:please )?fill (?:the )?([\p{L}\p{M}0-9 ]{1,60}?) field with ([\p{L}\p{M}0-9 -]{1,120})[.!?]?""")
private val plainValue=Regex("""(?i)(?:(?:can|could|would) you )?(?:please )?put ([\p{L}\p{M}0-9 -]{1,120}?) (?:in|into) (?:the )?([\p{L}\p{M}0-9 ]{1,60}) field[.!?]?""")
private val ambiguousDraft=Regex("""(?i)\b(and|or|if|unless|instead|except|without|not|never|from|click|tap|copy|paste|screen|this|that|there|it|into|in|with|field|stop|cancel)\b""")
private val fieldName=Regex("""[\p{L}\p{M}][\p{L}\p{M}\p{N} ._()-]*""")
private val protectedField=Regex("""(?i)\b(card|bank|key|pin|cvv|verification|token|account|login|payment|address|phone|secret|credentials|install|upload|submit|send|pay|delete)\b|://""")

// A swipe could move a slider or dismiss the form. A plain draft does
// not authorize gestures, and navigation ends once the first write occurs.
internal fun draftActionAllowed(goal:String, count:Int, written:Int, kind:String):Boolean {
    if (count==0 || kind=="type" || kind=="wait") return true
    return written==0 && goal.trim().split(Regex("""(?i)\s+(?:and\s+)?then\s+""")).size>count
}

internal fun pendingNavigation(goal:String, index:Int, drafts:Int):Boolean {
    val route=goal.trim().split(Regex("""(?i)\s+(?:and\s+)?then\s+""")).dropLast(drafts)
    return route.drop(index).any {
        Regex("""(?i)^(?:(?:can|could|would) you )?(?:please )?(?:click|open|tap|select|choose|visit|navigate to|go to)\s""").containsMatchIn(it)
    }
}

internal fun fieldDrafts(typed:String):List<FieldDraft> {
    if (typed.isBlank() || typed.length>500) return emptyList()
    val assignments=mutableListOf<FieldDraft>()
    for (part in typed.trim().split(Regex("""(?i)\s+(?:and\s+)?then\s+"""))) {
        val direct=fieldFirst.matchEntire(part) ?: plainField.matchEntire(part)
        val reverse=valueFirst.matchEntire(part) ?: plainValue.matchEntire(part)
        if (direct==null && reverse==null) {
            if (assignments.isNotEmpty()) throw AccountFailure("Keep the draft at the end of this task.")
            continue
        }
        val groups=(direct ?: requireNotNull(reverse)).groupValues
        val field=groups[if (direct!=null) 1 else 2]
        val value=groups[if (direct!=null) 2 else 1]
        if ('"' !in part && ambiguousDraft.containsMatchIn("$field $value"))
            throw AccountFailure("Use quotes around the field and exact draft.")
        if (!fieldName.matches(field) || field.trim()!=field || value.trim()!=value || value.isBlank() ||
            privateText(part) || protectedField.containsMatchIn(part) || !safeToInvoke(part) ||
            Risk.entries.any { it.matches(part) } || assignments.any { it.field.equals(field,true) } ||
            part.any { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
            throw AccountFailure("Use unique public fields and non-private values.")
        assignments.add(FieldDraft(field,value))
    }
    return assignments
}
