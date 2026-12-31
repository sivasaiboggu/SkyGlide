package dev.glidecue

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test

/** A real disposable Android widget. No third-party app or microphone. */
class NotesDeviceTest {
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
