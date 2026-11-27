package com.pocketai.app.ui

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PocketAiUiValidationTest {

    private lateinit var device: UiDevice
    private lateinit var screenshotDir: File

    @Before
    fun setup() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        screenshotDir = File(instrumentation.targetContext.filesDir, "ui-screenshots").apply {
            mkdirs()
        }
    }

    private fun getResumedActivity(): Activity {
        var resumed: Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            resumed = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
                .firstOrNull()
        }
        return requireNotNull(resumed) { "No RESUMED activity found" }
    }

    private fun tapNode(node: UiObject2) {
        val bounds = node.visibleBounds
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val activity = getResumedActivity()
        val loc = IntArray(2)
        val downTime = SystemClock.uptimeMillis()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity.window.decorView.getLocationOnScreen(loc)
            val localX = x - loc[0]
            val localY = y - loc[1]
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, localX, localY, 0)
            activity.window.decorView.dispatchTouchEvent(down)
            down.recycle()
        }
        Thread.sleep(50)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val localX = x - loc[0]
            val localY = y - loc[1]
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, localX, localY, 0)
            activity.window.decorView.dispatchTouchEvent(up)
            up.recycle()
        }
        Thread.sleep(450)
    }

    private fun capture(name: String) {
        Thread.sleep(500)
        val outFile = File(screenshotDir, name)
        val ok = device.takeScreenshot(outFile)
        Log.i("PocketAiUiTest", "capture($name) -> ok=$ok size=${outFile.length()}")
    }

    @Test
    fun fullUiInspectionAndInteractionSuite() {
        device.executeShellCommand("am start -W --activity-clear-top -n com.pocketai.app.debug/com.pocketai.app.MainActivity")
        Thread.sleep(1500)

        // 1. Verify Chat screen & static AEGIS Core header (no model selector) & capture 01-chat.png
        val chatTab = device.wait(Until.findObject(By.text("Chat")), 10000)
        assertNotNull("Chat tab not found", chatTab)
        tapNode(chatTab)
        assertNotNull("Models tab not found", device.findObject(By.text("Models")))
        assertNotNull("Memory tab not found", device.findObject(By.text("Memory")))
        assertNotNull("Settings tab not found", device.findObject(By.text("Settings")))
        assertNotNull("AEGIS Core header not found", device.findObject(By.text("AEGIS Core")))
        assertNotNull("Engine subtitle not found", device.findObject(By.text("Your personal intelligence engine")))
        assertNull("Model selector should be removed", device.findObject(By.desc("Select model")))
        val surfaceBtn = device.findObject(By.text("SURFACE"))
        val analyticalBtn = device.findObject(By.text("ANALYTICAL"))
        val criticalBtn = device.findObject(By.text("CRITICAL"))
        assertNotNull("SURFACE profile option not found on Chat", surfaceBtn)
        assertNotNull("ANALYTICAL profile option not found on Chat", analyticalBtn)
        assertNotNull("CRITICAL profile option not found on Chat", criticalBtn)
        capture("01-chat.png")

        // 2. Navigate to Models & capture 02-models.png
        tapNode(device.findObject(By.text("Models")))
        assertNotNull("Intelligence Engine header not found", device.wait(Until.findObject(By.text("Intelligence Engine")), 5000))
        assertNotNull("Hardware Memory Budget not found", device.findObject(By.text("Hardware Memory Budget")))
        assertNotNull("Select .gguf Model not found", device.findObject(By.text("Select .gguf Model")))
        capture("02-models.png")

        // Ensure a local GGUF model is loaded before testing Chat inference
        device.findObject(By.text("Load Model"))?.let { loadBtn ->
            tapNode(loadBtn)
            assertNotNull("Model did not finish loading", device.wait(Until.findObject(By.text("Unload Model")), 25000))
        }

        // 3. Navigate to Memory & capture 03-memory.png
        tapNode(device.findObject(By.text("Memory")))
        assertNotNull("Memory & History not found", device.wait(Until.findObject(By.text("Memory & History")), 5000))
        capture("03-memory.png")

        // Switch to Conversations tab briefly
        device.findObject(By.textStartsWith("Conversations"))?.let { tapNode(it) }
        Thread.sleep(300)

        // 4. Navigate to Settings & capture 04-settings.png
        tapNode(device.findObject(By.text("Settings")))
        assertNotNull("System & Settings not found", device.wait(Until.findObject(By.text("System & Settings")), 5000))
        assertNotNull("Output Profile not found", device.findObject(By.text("Output Profile")))
        capture("04-settings.png")

        // 5. Return to Chat, verify Chat output profile selection & persistence, then run real inference
        tapNode(device.findObject(By.text("Chat")))
        tapNode(device.wait(Until.findObject(By.text("SURFACE")), 5000))
        tapNode(device.findObject(By.text("Settings")))
        assertNotNull("SURFACE (96) persistence failed in Settings", device.wait(Until.findObject(By.text("SURFACE (96)")), 5000))

        tapNode(device.findObject(By.text("Chat")))
        tapNode(device.wait(Until.findObject(By.text("CRITICAL")), 5000))
        tapNode(device.findObject(By.text("Settings")))
        assertNotNull("CRITICAL (256) persistence failed in Settings", device.wait(Until.findObject(By.text("CRITICAL (256)")), 5000))

        // Restore default ANALYTICAL (160)
        tapNode(device.findObject(By.text("Chat")))
        tapNode(device.wait(Until.findObject(By.text("ANALYTICAL")), 5000))
        val placeholderNode = device.wait(Until.findObject(By.text("Ask AEGIS anything...")), 5000)
        assertNotNull("Chat input field not found", placeholderNode)
        val editNode = device.findObject(By.clazz("android.widget.EditText")) ?: placeholderNode
        tapNode(editNode)
        editNode.text = "Define AI in one sentence."
        Thread.sleep(400)
        val sendBtn = device.findObject(By.desc("Send"))
        assertNotNull("Send button not found", sendBtn)
        Log.i("PocketAiUiTest", "Prompt 1 editClass=${editNode.className} sendEnabled=${sendBtn.isEnabled}")
        tapNode(sendBtn)

        // Wait for streaming state & capture 05-chat-generating.png
        assertNotNull("Stop generation button did not appear", device.wait(Until.findObject(By.desc("Stop generation")), 20000))
        Thread.sleep(800)
        capture("05-chat-generating.png")

        // Wait for completion
        device.wait(Until.gone(By.desc("Stop generation")), 65000)
        Thread.sleep(600)

        // 6. Test Stop button on a longer prompt
        val editNode2 = device.findObject(By.clazz("android.widget.EditText"))
            ?: device.wait(Until.findObject(By.text("Ask AEGIS anything...")), 5000)
        assertNotNull("Chat input field 2 not found", editNode2)
        tapNode(editNode2)
        editNode2.text = "Explain binary search with an example."
        Thread.sleep(400)
        val sendBtn2 = device.findObject(By.desc("Send"))
        assertNotNull("Send button 2 not found", sendBtn2)
        tapNode(sendBtn2)

        val stopBtn = device.wait(Until.findObject(By.desc("Stop generation")), 15000)
        assertNotNull("Stop button 2 not found", stopBtn)
        Thread.sleep(1500)
        tapNode(stopBtn)
        Thread.sleep(800)
        capture("06-chat-stop.png")

        // 7. Return to Models & open SAF picker -> capture 07-model-import-picker.png
        tapNode(device.findObject(By.text("Models")))
        val importBtn = device.wait(Until.findObject(By.text("Select .gguf Model")), 5000)
        assertNotNull("Select .gguf Model not found on final step", importBtn)
        tapNode(importBtn)
        Thread.sleep(1500)
        capture("07-model-import-picker.png")
    }
}
