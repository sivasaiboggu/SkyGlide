package dev.glidecue

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test

/** A real disposable Android widget. No third-party app or microphone. */
class NotesDeviceTest {
    @Test fun aRealSearchEditorIsUniqueAndCannotBeOverwritten() {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        ActivityScenario.launch(Main::class.java).use { scenario ->
            lateinit var box: EditText
            lateinit var other: EditText
            scenario.onActivity { activity ->
                val layout = android.widget.LinearLayout(activity).apply { orientation = android.widget.LinearLayout.VERTICAL }
                fun search() = EditText(activity).apply {
                    hint = "Search bar"
                    isSaveEnabled = false
                    showSoftInputOnFocus = false
                    layout.addView(this)
                }
                box = search()
                other = search()
                activity.setContentView(layout)
            }
            fun root(expected: Int): AccessibilityNodeInfo {
                // The accessibility service can still hold the previous tree
                // after waitForIdle. Wait for the fixture, never retry a write.
                fun count(node: AccessibilityNodeInfo): Int {
                    var total = if (node.isVisibleToUser && node.isEditable) 1 else 0
                    for (i in 0 until node.childCount) node.getChild(i)?.let { total += count(it) }
                    return total
                }
                instrumentation.waitForIdleSync()
                automation.waitForIdle(200, 5000)
                val deadline = android.os.SystemClock.uptimeMillis() + 4000
                do {
                    val tree = automation.rootInActiveWindow
                    if (tree != null && tree.refresh() && tree.packageName == instrumentation.targetContext.packageName &&
                        count(tree) == expected) return tree
                    android.os.SystemClock.sleep(80)
                } while (android.os.SystemClock.uptimeMillis() < deadline)
                error("The test window did not expose $expected visible editors")
            }
            val initial = root(2)
            val editors = DraftEditors(instrumentation.targetContext.packageName, initial.windowId)
            val draft = requireNotNull(phoneStages(scopedCommand("In this app search for Red and Blue"))).single().actions.single()
            assertEquals("search", draft.field)
            val names = listOf(draft.field)
            assertNull(editors.namedEditors(initial, names))
            assertNull(FieldDraft("Search bar","North").resolve(initial))
            scenario.onActivity { other.visibility = android.view.View.GONE }
            val field = requireNotNull(editors.namedEditors(root(1), names)).getValue("search")
            assertTrue(field.refresh() && editors.validEdit(field) && editors.editNamed(field, "search"))
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, draft.label)
            }))
            val updated = root(1)
            assertTrue(field.refresh() && verifiedDraft("Red and Blue", field))
            assertNull(editors.namedEditors(updated, names))
            scenario.onActivity {
                assertEquals("Red and Blue", box.text.toString())
                assertEquals("", other.text.toString())
            }
            val label="Section "+List(6){ ('a'..'z').random() }.joinToString("")
            scenario.onActivity {
                other.hint=label
                other.visibility=android.view.View.VISIBLE
                box.requestFocus()
            }
            val assignment=fieldDrafts("find project then fill \"$label\" with \"North Trail\"").single()
            val intended=requireNotNull(assignment.resolve(root(2)))
            assertFalse(assignment.write(root(2),field))
            assertTrue(assignment.write(root(2),intended))
            val after=root(2)
            assertTrue(assignment.verified(after,intended))
            assertNull(assignment.resolve(after))
            scenario.onActivity {
                assertEquals("Red and Blue", box.text.toString())
                assertEquals("North Trail", other.text.toString())
            }
        }
    }

    @Test fun fiveTypedAndFiveRecognizedDrafts() {
        ActivityScenario.launch(Main::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val field = EditText(activity).apply {
                    hint = "Note"
                    isSaveEnabled = false
                    showSoftInputOnFocus = false
                }
                activity.setContentView(field)
                for (spoken in listOf(false, true)) repeat(5) {
                    val raw = "Open the notes app and type hello"
                    val text = if (spoken) englishVoiceTurn(raw) else raw
                    val plan = requireNotNull(phoneStages(scopedCommand(text))).single()
                    val draft = plan.actions.single()
                    assertTrue(draft.planStep())
                    assertTrue(noteBodyLabel(listOf(field.hint.toString())))
                    assertEquals("note body",draft.field)
                    field.setText("")
                    val arguments = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, draft.label)
                    }
                    assertTrue(field.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arguments))
                    assertEquals("hello",field.text.toString())
                    val snapshot = field.createAccessibilityNodeInfo()
                    assertTrue(verifiedDraft("hello", snapshot))
                    assertFalse(verifiedDraft("wrong", snapshot))
                }
            }
        }
    }
}
