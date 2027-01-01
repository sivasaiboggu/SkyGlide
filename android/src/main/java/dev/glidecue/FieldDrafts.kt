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
private val fieldName=Regex("""[\p{L}\p{M}][\p{L}\p{M}\p{N} ._()-]*""")
private val protectedField=Regex("""(?i)\b(card|bank|key|pin|cvv|verification|token|account|login|payment|address|phone|secret|credentials|install|upload|submit|send|pay|delete)\b|://""")

// A swipe could move a slider or dismiss the form. A plain draft does
// not authorize gestures, and navigation ends once the first write occurs.
internal fun draftActionAllowed(goal:String, count:Int, written:Int, kind:String):Boolean {
    if (count==0 || kind=="type" || kind=="wait") return true
    return written==0 && goal.trim().split(Regex("""(?i)\s+(?:and\s+)?then\s+""")).size>count
}

internal fun fieldDrafts(typed:String):List<FieldDraft> {
    if (typed.isBlank() || typed.length>500) return emptyList()
    val assignments=mutableListOf<FieldDraft>()
    for (part in typed.trim().split(Regex("""(?i)\s+(?:and\s+)?then\s+"""))) {
        val direct=fieldFirst.matchEntire(part)
        val reverse=valueFirst.matchEntire(part)
        if (direct==null && reverse==null) {
            if (assignments.isNotEmpty()) throw AccountFailure("Keep the draft at the end of this task.")
            continue
        }
        val groups=(direct ?: requireNotNull(reverse)).groupValues
        val field=groups[if (direct!=null) 1 else 2]
        val value=groups[if (direct!=null) 2 else 1]
        if (!fieldName.matches(field) || field.trim()!=field || value.trim()!=value || value.isBlank() ||
            privateText(part) || protectedField.containsMatchIn(part) || !safeToInvoke(part) ||
            Risk.entries.any { it.matches(part) } || assignments.any { it.field.equals(field,true) } ||
            part.any { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
            throw AccountFailure("Use unique public fields and non-private values.")
        assignments.add(FieldDraft(field,value))
    }
    return assignments
}
