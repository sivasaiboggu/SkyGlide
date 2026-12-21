package dev.glidecue

import android.content.Context
import org.json.JSONArray

internal data class Entry(val kind: String, val name: String, val value: String)
internal data class NoteReply(val text: String, val update: List<Entry>? = null)
internal fun repeatAnswer(text: String) = Regex("""(?i)(repeat (?:that|answer)|say that again)[.!?]*""").matches(text.trim())

// Never treat saved words as executable steps or as context for a provider.
internal fun notebook(raw: String, saved: List<Entry>): NoteReply? {
    val q = raw.trim().trimEnd('.', '!', '?').replace(Regex(" +"), " ")
    if (!Regex("""(?i)^(?:remember (?!routine\b)|recall\b|forget (?!routine\b)|(?:list|show) (?:my )?(?:memories|tasks)\b|(?:add|finish|reopen) task\b|next task\b|what(?:'s| is) my )""").containsMatchIn(q)) return null
    fun safe(s: String) = s.length in 1..100 && !privateText(s) &&
        !Regex("""(?i)[\x00-\x1f\u202a-\u202e\u2066-\u2069:/\\]|\b(card|cvv|ssn|recovery phrase)\b""").containsMatchIn(s)
    val rows = saved.filter { it.kind in setOf("fact","todo","done") && safe(it.name) && safe(it.value) }.take(20)
    val task = Regex("""(?i)^(?:add|finish|reopen|next|forget) task\b|^(?:list|show) (?:my )?tasks\b""").containsMatchIn(q)
    val group = rows.filter { (it.kind != "fact") == task }
    if (Regex("(?i)(list|show) (my )?(memories|tasks)").matches(q))
        return NoteReply(group.joinToString("\n") {
            (when(it.kind) { "done" -> "✓ "; "todo" -> "○ "; else -> "" }) + it.name
        }.ifEmpty { "Nothing saved yet." })
    if (q.equals("next task", true)) return NoteReply(group.firstOrNull { it.kind == "todo" }?.name ?: "No open tasks.")
    val fact = Regex("""(?i)remember (?:that )?(?:my )?(.{1,36}?) is (.+)""").matchEntire(q)?.groupValues
    val match = Regex("""(?i)(recall|what(?:'s| is) my|forget task|forget|add task|finish task|reopen task) (.+)""").matchEntire(q)?.groupValues
    val op = if (fact != null) "remember" else match?.get(1)?.lowercase()
    val key = (fact?.get(1) ?: match?.get(2).orEmpty()).trim().lowercase().removePrefix("my ")
    val value = fact?.get(2) ?: key
    if (op == null || !safe(key) || !safe(value))
        return NoteReply("Use short, non-private text. Try “Remember my project is Maple” or “Add task review slides”.")
    val row = group.find { it.name == key }
    if (op == "recall" || op.startsWith("what"))
        return NoteReply(if (row != null) "$key · " + row.value else "No saved memory for $key.")
    if (op == "remember" || op == "add task") {
        if (row != null) return NoteReply("Already saved. Forget this entry first to replace it.")
        if (rows.size >= 20) return NoteReply("Notebook full. Forget an entry first.")
        return NoteReply(if (task) "Task added." else "Remembered on this phone.",
            rows + Entry(if (task) "todo" else "fact", key, value))
    }
    if (row == null) return NoteReply("No matching entry.")
    if (op.startsWith("forget")) return NoteReply("Entry removed.", rows - row)
    val finish = op == "finish task"
    return NoteReply(if (finish) "Task completed." else "Task reopened.",
        rows.map { if (it == row) it.copy(kind = if (finish) "done" else "todo") else it })
}

internal fun Context.localNote(raw: String): String? {
    if (notebook(raw, emptyList()) == null) return null
    val prefs = getSharedPreferences("localNotebook", Context.MODE_PRIVATE)
    return runCatching {
        val data = JSONArray(prefs.getString("rows","[]") ?: "[]")
        val items = (0 until minOf(data.length(),20)).map {
            val row = data.getJSONArray(it)
            Entry(row.getString(0),row.getString(1),row.getString(2))
        }
        val reply = notebook(raw,items) ?: return null
        reply.update?.let { updated ->
            val result = JSONArray()
            updated.forEach { result.put(JSONArray().put(it.kind).put(it.name).put(it.value)) }
            prefs.edit().putString("rows",result.toString()).apply()
        }
        reply.text
    }.getOrElse { "Could not open the local notebook." }
}
