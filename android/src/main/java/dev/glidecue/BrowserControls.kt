package dev.glidecue

import android.view.accessibility.AccessibilityNodeInfo as Node

// A phone browser exposes toolbar actions, not a stable desktop tab strip.
// Use the native picker for choosing a tab. Never infer its position from page text.
internal fun browserCommand(raw: String): String? = when (
    raw.trim().lowercase().trimEnd('.', '!', '?', '।')
) {
    "new tab", "open new tab", "open a new tab", "new tab kholo", "naya tab kholo",
    "new tab open cheyi", "नया टैब खोलो", "नई टैब खोलो", "nayi tab kholo", "नया टैब", "కొత్త ట్యాబ్ తెరువు", "కొత్త ట్యాబ్" -> "New tab"
    "show tabs", "show open tabs", "switch tabs", "open tab switcher",
    "tabs dikhao", "tabs chupinchu", "टैब दिखाओ", "ట్యాబ్‌లు చూపించు" -> "Show tabs"
    else -> null
}

internal fun Command.browserControl() = verb == "tap" &&
    (label.equals("New tab", true) || label.equals("Show tabs", true))

private val tabCount = Regex("""(?:show|switch) tabs(?:[.,]? +[0-9]{1,3} open tabs?)?""")
internal fun browserLabel(wanted: String, raw: String): Boolean {
    val name = raw.trim().lowercase().removeSuffix(" button")
    return when (wanted.lowercase()) {
        "new tab" -> name in setOf("new tab", "open new tab", "open a new tab", "नया टैब", "नया टैब खोलें", "కొత్త ట్యాబ్", "కొత్త ట్యాబ్ తెరవండి")
        "show tabs" -> tabCount.matches(name) || name in setOf("tab switcher", "टैब दिखाएं", "टैब दिखाएँ", "ట్యాబ్‌లను చూపు")
        else -> false
    }
}

internal fun toolbarTarget(pkg: String, wanted: String, viewId: String?, labels: List<String>): Boolean {
    if (listOf("chrome", "edge", "brave", "firefox").none { matchesHandoff(it, pkg) }) return false
    if (labels.isEmpty() || !labels.all { browserLabel(wanted, it) }) return false
    if (viewId.isNullOrEmpty()) return true // Some native icon buttons have no ID.
    if (!viewId.startsWith("$pkg:id/")) return false
    val id = viewId.substringAfter(":id/")
    return when (wanted.lowercase()) {
        "new tab" -> id in setOf("new_tab_button", "new_tab_view", "new_tab_menu_id", "new_tab", "menu_item_text", "menu_item", "button_new_tab")
        "show tabs" -> id in setOf("tab_switcher_button", "tab_switcher_mode_tab_switcher_button", "tabs_button", "toolbar_tab_counter", "tab_counter")
        else -> false
    }
}

internal fun Node.isWebContent() = className?.toString()?.endsWith("WebView") == true
internal fun Node.toolbarNames() = listOfNotNull(text, contentDescription)
    .map { it.toString() }.filter { it.isNotBlank() }

// Check provenance on the refreshed object too. The label and resource ID
// alone cannot distinguish a native toolbar from a page imitation.
internal fun nativeToolbarButton(node: Node, root: Node, app: String, windowId: Int): Boolean {
    if (!node.isVisibleToUser || !node.isEnabled || !node.isClickable || node.isEditable ||
        node.actionList.none { it.id == Node.ACTION_CLICK }) return false
    var ancestor = node
    repeat(33) {
        if (ancestor.isWebContent() || ancestor.isPassword || ancestor.packageName?.toString() != app ||
            ancestor.windowId != windowId) return false
        if (ancestor == root) return true
        ancestor = ancestor.parent ?: return false
    }
    return false
}

// Some overflow menus expose ACTION_CLICK on the row and the accessible
// name on its TextView. Don't climb out of a web page or borrow a sibling's
// name. A conflicting description or another actionable child disqualifies it.
internal fun toolbarRowNames(row: Node, root: Node, app: String, windowId: Int): List<String> {
    if (!nativeToolbarButton(row, root, app, windowId)) return emptyList()
    val names = row.toolbarNames().toMutableList()
    if (row.childCount !in 0..6) return emptyList()
    for (i in 0 until row.childCount) {
        val child = row.getChild(i) ?: return emptyList()
        if (child.isWebContent() || child.isPassword || child.isEditable || child.isClickable ||
            child.windowId != windowId || child.packageName?.toString() != app ||
            child.childCount != 0 || !child.isVisibleToUser || !child.isEnabled) return emptyList()
        names.addAll(child.toolbarNames())
    }
    return names
}

internal fun uniqueToolbarRow(root: Node, app: String, windowId: Int, accepts: (Node, List<String>) -> Boolean): Node? {
    var found: Node? = null
    var budget = 2000
    fun walk(node: Node, depth: Int): Boolean {
        if (--budget < 0 || depth > 32) return false
        if (node.isWebContent() || node.isPassword || node.packageName?.toString() != app ||
            node.windowId != windowId) return true
        if (node.isClickable) {
            // An active root can still return cached descendants after the
            // toolbar changes. A stale sibling could hide a second match.
            if (!node.refresh() || node.windowId != windowId ||
                node.packageName?.toString() != app || !node.isClickable ||
                node.isWebContent() || node.isPassword) return false
            val names = toolbarRowNames(node, root, app, windowId)
            if (names.isNotEmpty() && accepts(node, names)) {
                if (found != null) return false
                found = node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: return false
            if (!walk(child, depth + 1)) return false
        }
        return true
    }
    return if (walk(root, 0)) found else null
}

// Compare the full encoded request. A title, matching text in the page,
// duplicate parameters or an edited address are never proof of navigation.
internal fun searchAddressMatches(request: PhoneResult.Preview, address: String): Boolean {
    val expected = siteIntent(request)?.dataString ?: return false
    if (request.browser !in browserPackages || !address.startsWith("https://")) return false
    if (address.length > 4096 || '#' in address) return false
    if (expected == address) return true
    if ('?' !in expected || '?' !in address || expected.substringBefore('?') != address.substringBefore('?')) return false
    fun params(source: String): Map<String, String>? {
        val values = mutableMapOf<String, String>()
        for (pair in source.substringAfter('?').split('&')) {
            val key = pair.substringBefore('=')
            if (values.size >= 16 || '=' !in pair || !Regex("[a-zA-Z0-9_]+").matches(key) || key in values) return null
            values[key] = pair.substringAfter('=').replace("%20", "+")
        }
        return values
    }
    val wanted = params(expected) ?: return false
    val seen = params(address) ?: return false
    val metadata = setOf("source", "sourceid", "ie", "oq", "gs_lcrp", "ved", "ei", "sca_esv", "client")
    return seen.filterKeys { it !in metadata || it in wanted } == wanted
}

// Inspect browser chrome only. Never read text in a web subtree or a
// password field. Both the address and the visible document must be unique.
internal fun searchDocument(root: Node, pkg: String, task: PhoneResult.Preview): Node? {
    if (browserPackages[task.browser] != pkg || root.packageName?.toString() != pkg) return null
    var budget = 500
    var found = false
    var document: Node? = null
    fun visit(node: Node, depth: Int): Boolean {
        if (--budget < 0 || depth > 30 || node.windowId != root.windowId ||
            node.packageName?.toString() != pkg || node.isPassword) return false
        if (node.isWebContent()) {
            if (!node.isVisibleToUser) return true
            if (document != null) return false
            document = node
            return true
        }
        if (node.isVisibleToUser && node.viewIdResourceName in setOf(
                "$pkg:id/url_bar", "$pkg:id/mozac_browser_toolbar_url_view", "$pkg:id/toolbar_url_view")) {
            if (found || node.isFocused || node.isShowingHintText || !node.isEnabled ||
                !searchAddressMatches(task, node.text?.toString().orEmpty())) return false
            found = true
        }
        for (i in 0 until node.childCount) if (!visit(node.getChild(i) ?: return false, depth + 1)) return false
        return true
    }
    return if (visit(root, 0) && found) document else null
}
