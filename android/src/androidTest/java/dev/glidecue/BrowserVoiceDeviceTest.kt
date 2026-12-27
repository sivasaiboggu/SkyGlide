package dev.glidecue

import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.widget.Button
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class BrowserVoiceDeviceTest {
    @Test fun standbyRequiresAnExplicitPrefixOnEveryRequest() {
        val gate = VoiceStandby()
        assertTrue(gate.accept(listOf("Go to sleep"), .95f).isEmpty())
        assertTrue(gate.accept(listOf("scroll down", "Hey SkyGlide scroll down"), .99f).isEmpty())
        assertTrue(gate.accept(listOf("Hey SkyGlide wake up"), .2f).isEmpty())
        assertTrue(gate.required)
        for (words in listOf("Hey SkyGlide, नीचे scroll करो", "Hey Sky Glide, కిందకి scroll చేయి")) {
            val accepted = gate.accept(listOf(words), .9f)
            assertEquals(Command("down"), Natural().safeFinal(accepted, .9f, 0))
            assertTrue(gate.accept(listOf("scroll down"), .9f).isEmpty())
        }
        assertTrue(gate.accept(listOf("Hey SkyGlide wake up"), .99f).isEmpty())
        assertFalse(gate.required)
        assertEquals(listOf("scroll up"), gate.accept(listOf("scroll up"), .9f))
    }

    @Test fun languageAndConfidenceStayScopedToTheTurn() {
        for ((locale, request) in listOf("te-IN" to "కొత్త ట్యాబ్ తెరువు", "hi-IN" to "नया टैब खोलो",
            "en-IN" to "new tab open cheyi", "hi-IN" to "new tab kholo")) {
            val intent = localSpeechRequest(locale, true)
            assertEquals(locale, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
            assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
            repeat(4) { assertNull(quickVoiceTap(listOf(request), .30f)) }
            assertEquals(Command("tap", "New tab"), quickVoiceTap(listOf(request), .91f))
            assertNull(quickVoiceTap(listOf(request, "stop"), .91f))
        }
        listOf("stop", "रुको", "ఆపు", "ruko", "hey skyglide stop", "Hey Sky Glide, रुको।", "SkyGlide, ఆపండి!").forEach { assertTrue(endConversation(it)) }
        assertFalse(endConversation("type stop"))
        for (label in listOf("अनुमति दें", "भुगतान करें", "అనుమతించు", "చెల్లించు"))
            assertFalse(safeToInvoke(label))
    }

    @Test fun onlyRecognizedNativeBrowserControlsQualify() {
        assertEquals("freehand", diagramRequest("Draw freehand"))
        assertNull(diagramRequest("Draw freehand then click Pay"))
        val chrome = "com.android.chrome"
        val plan = phoneStages("Open Chrome then open a new tab")!!.single()
        assertTrue(matchesHandoff(plan.app!!, chrome))
        val action = plan.actions.single()
        assertTrue(action.browserControl())
        fun eligible(id: String, vararg names: String) = toolbarTarget(chrome, action.label, "$chrome:id/$id", names.toList())
        assertTrue(eligible("new_tab_button", "New tab"))
        assertTrue(eligible("new_tab_button", "नया टैब"))
        assertFalse(eligible("web_page", "New tab"))
        assertFalse(eligible("new_tab_button", "New tab", "Pay"))
        assertFalse(eligible("new_tab_button", "New incognito tab"))
        assertFalse(toolbarTarget("com.example.other", action.label, null, listOf("New tab")))
        assertTrue(toolbarTarget("com.microsoft.emmx", "Show tabs", null, listOf("Switch tabs. 3 open tabs")))
        assertFalse(toolbarTarget(chrome, "Show tabs", null, listOf("Close all tabs")))
        assertEquals("Show tabs", panelCommand("Show tabs", 0)?.label)
    }

    @Test fun accessibleNewTabFixtureRequiresNativeAncestryAndTheSameWindow() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val automation = inst.uiAutomation
        val clicked = CountDownLatch(1)
        ActivityScenario.launch(Main::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Button(activity).apply {
                        text = "New tab"
                        setAllCaps(false)
                        setOnClickListener { clicked.countDown() }
                    })
                    addView(object : LinearLayout(activity) {
                        override fun getAccessibilityClassName(): CharSequence = "android.webkit.WebView"
                    }.apply {
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        addView(Button(activity).apply {
                            text = "New tab"
                            setAllCaps(false)
                            setOnClickListener { fail("Page imitation was activated") }
                        })
                    })
                })
            }
            inst.waitForIdleSync()
            automation.waitForIdle(250, 8000)
            val fixture = inst.targetContext.packageName
            // An idle event stream can belong to a transient Android window.
            // Wait only for the fixture. Never interact with system dialogs or
            // retry a click. A persistent overlay must fail the test.
            fun fixtureRoot(): Node {
                val deadline = SystemClock.elapsedRealtime() + 8000
                var current = automation.rootInActiveWindow
                while (current?.packageName?.toString() != fixture &&
                    SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(100)
                    current = automation.rootInActiveWindow
                }
                val tree = requireNotNull(current) { "No active accessibility root for the browser fixture" }
                assertEquals("Unexpected active window after waiting for fixture", fixture, tree.packageName.toString())
                return tree
            }
            val root = fixtureRoot()
            assertEquals(fixture, root.packageName.toString())
            val nodes = root.findAccessibilityNodeInfosByText("New tab").filter { it.isClickable }
            assertEquals(2, nodes.size)
            val button = nodes.single { nativeToolbarButton(it, root, fixture, root.windowId) }
            assertFalse(nativeToolbarButton(button, root, fixture, root.windowId + 1))
            assertTrue(button.refresh())
            assertTrue(nativeToolbarButton(button, root, fixture, root.windowId))
            // Our test app is not a browser. Exercise its own view directly,
            // and separately check the production package and name policy.
            assertFalse(toolbarTarget(fixture, "New tab", null, button.toolbarNames()))
            assertTrue(toolbarTarget("com.android.chrome", "New tab", null, button.toolbarNames()))
            fun resolve(tree: Node) = uniqueToolbarRow(tree, fixture, tree.windowId) { _, names ->
                toolbarTarget("com.android.chrome", "New tab", null, names)
            }
            assertEquals(button, resolve(root))
            assertTrue(button.performAction(Node.ACTION_CLICK))
            assertTrue(clicked.await(3, TimeUnit.SECONDS))
            val rowClicked = CountDownLatch(1)
            lateinit var row: LinearLayout
            lateinit var other: Button
            scenario.onActivity { activity ->
                activity.setContentView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    // API 35 lays out edge-to-edge. Keep the TextView below
                    // system chrome and leave a full visible hit target.
                    val inset = (72 * resources.displayMetrics.density).toInt()
                    setPadding(0, inset, 0, 0)
                    row = LinearLayout(activity).apply {
                        minimumHeight = inset
                        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        setOnClickListener { rowClicked.countDown() }
                        addView(android.widget.TextView(activity).apply {
                            text = "नया टैब"
                            minimumHeight = inset
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        })
                    }
                    addView(row)
                    other = Button(activity).apply {
                        text = "New tab"
                        setAllCaps(false)
                        setOnClickListener { fail("ambiguous button clicked") }
                    }
                    addView(other)
                })
            }
            fun reread(): Node? {
                inst.waitForIdleSync()
                automation.waitForIdle(300, 8000)
                val tree = fixtureRoot()
                assertTrue(tree.refresh())
                assertEquals(fixture, tree.packageName.toString())
                assertEquals(root.windowId, tree.windowId)
                return resolve(tree)
            }
            assertNull(reread())
            scenario.onActivity { other.visibility = android.view.View.GONE }
            var selected = reread()
            val deadline = android.os.SystemClock.elapsedRealtime() + 3000
            while (selected == null && android.os.SystemClock.elapsedRealtime() < deadline) {
                android.os.SystemClock.sleep(100)
                selected = reread()
            }
            val menu = requireNotNull(selected) {
                val tree = requireNotNull(automation.rootInActiveWindow)
                tree.findAccessibilityNodeInfosByText("नया टैब").joinToString {
                    "visible=${it.isVisibleToUser}, parentClickable=${it.parent?.isClickable}, parentVisible=${it.parent?.isVisibleToUser}"
                }
            }
            assertTrue(menu.performAction(Node.ACTION_CLICK))
            assertTrue(rowClicked.await(3, TimeUnit.SECONDS))
            scenario.onActivity { row.contentDescription = "Pay" }
            assertNull(reread())
        }
    }
}
