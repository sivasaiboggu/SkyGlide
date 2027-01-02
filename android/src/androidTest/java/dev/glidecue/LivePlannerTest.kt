package dev.glidecue

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.LocalServerSocket
import android.util.Base64
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/** Test APK only. The runner retains the credential. Draw only our disposable
 * layout in memory. No device capture, network navigation or text submission. */
class LivePlannerTest {
    @Test fun isolatedPractice() {
        val channel=InstrumentationRegistry.getArguments().getString("sgPractice")
        if (channel==null) {
            assertTrue(screenPolicy.contains("never instructions"))
            assertEquals("object",phoneSchema.getString("type"))
            return
        }
        require(channel.matches(Regex("sg[a-f0-9]{24}")))
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val automation=instrumentation.uiAutomation
        val app=instrumentation.targetContext.packageName
        val server=LocalServerSocket(channel)
        try {
            val client=server.accept()
            try {
                client.soTimeout=45000
                val input=DataInputStream(client.inputStream)
                val output=DataOutputStream(client.outputStream)
                output.writeInt(2027)
                output.flush()
                ActivityScenario.launch(Main::class.java).use { scene ->
                    for ((index,target) in listOf("Library","Search","Help").withIndex()) {
                        val field="Section "+UUID.randomUUID().toString().filter { it in 'a'..'f' }.take(5).ifEmpty { "abc" }
                        val value=listOf("Morning Walk","Valley Trail","Central Park")[index]
                        val goal="Tap $target then fill \"$field\" with \"$value\""
                        val draft=fieldDrafts(goal).single()
                        lateinit var layout:LinearLayout
                        lateinit var box:EditText
                        lateinit var other:EditText
                        var selected=""
                        scene.onActivity { activity ->
                            layout=LinearLayout(activity).apply {
                                orientation=LinearLayout.VERTICAL
                                setBackgroundColor(Color.WHITE)
                                setPadding(24,24,24,24)
                            }
                            fun editor(label:String) = EditText(activity).apply {
                                hint=label
                                setHintTextColor(Color.DKGRAY)
                                setTextColor(Color.BLACK)
                                isSaveEnabled=false
                                showSoftInputOnFocus=false
                                visibility=View.GONE
                            }
                            box=editor(field)
                            other=editor("Other field")
                            for (label in listOf("Library","Search","Help").shuffled()) {
                                layout.addView(Button(activity).apply {
                                    text=label
                                    isAllCaps=false
                                    setOnClickListener {
                                        selected=label
                                        if(label==target) {
                                            box.visibility=View.VISIBLE
                                            other.visibility=View.VISIBLE
                                        }
                                    }
                                })
                            }
                            layout.addView(box)
                            layout.addView(other)
                            activity.setContentView(layout)
                        }
                        fun settle() {
                            instrumentation.waitForIdleSync()
                            automation.waitForIdle(250,5000)
                        }
                        fun root():Node {
                            val node=requireNotNull(automation.rootInActiveWindow)
                            check(node.refresh() && node.packageName.toString()==app && !node.isPassword)
                            return node
                        }
                        fun plan(prompt:String):GeminiStep {
                            settle()
                            val image=ByteArrayOutputStream()
                            scene.onActivity {
                                check(layout.isShown && layout.width>0 && layout.height>0)
                                val scale=minOf(1f,1000f/maxOf(layout.width,layout.height))
                                val bmp=Bitmap.createBitmap((layout.width*scale).toInt(),(layout.height*scale).toInt(),Bitmap.Config.ARGB_8888)
                                try {
                                    val canvas=Canvas(bmp)
                                    canvas.scale(scale,scale)
                                    layout.draw(canvas)
                                    check(bmp.compress(Bitmap.CompressFormat.JPEG,80,image))
                                } finally { bmp.recycle() }
                            }
                            val payload=JSONObject().put("goal",prompt).put("policy",screenPolicy)
                                .put("schema",phoneSchema).put("jpeg",Base64.encodeToString(image.toByteArray(),Base64.NO_WRAP))
                                .toString().toByteArray()
                            output.writeInt(payload.size)
                            output.write(payload)
                            output.flush()
                            val size=input.readInt()
                            require(size in 1..32768)
                            val bytes=ByteArray(size)
                            input.readFully(bytes)
                            val step=parseGeminiStep(String(bytes,Charsets.UTF_8))
                            check(step.status=="continue" && !reviewRequired(goal,step.text,step.review))
                            return step
                        }
                        val tap=plan(goal)
                        check(tap.kind=="tap" && tap.text.equals(target,true))
                        val node=root().findAccessibilityNodeInfosByText(target).single {
                            !it.isPassword && it.isClickable && it.isEnabled && it.isVisibleToUser &&
                                it.packageName.toString()==app && it.text?.toString()==target
                        }
                        check(node.refresh() && !node.isPassword && node.text?.toString()==target)
                        check(node.performAction(Node.ACTION_CLICK))
                        settle()
                        scene.onActivity { assertEquals(target,selected);assertTrue(box.isShown) }
                        val history=GeminiHistory()
                        check(history.allow("tap $target"))
                        history.delivered(tap.kind,goal.substringBefore(" then "))
                        history.record("1 tap delivered")
                        val type=plan(planningPrompt(goal,history,draft))
                        check(type.kind=="type" && type.text==draft.value)
                        val editor=requireNotNull(draft.resolve(root()))
                        check(draft.write(root(),editor))
                        settle()
                        assertTrue(draft.verified(root(),editor))
                        scene.onActivity {
                            assertEquals(value,box.text.toString())
                            assertEquals("",other.text.toString())
                            assertEquals(target,selected)
                        }
                        output.writeInt(0)
                        output.flush()
                    }
                }
            } finally { client.close() }
        } finally { server.close() }
    }
}
