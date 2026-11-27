package com.pocketai.app.ui

import android.app.Activity
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.pocketai.app.PocketAIApplication
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.inference.InferenceStatus
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingFreshInstallTest {

    private lateinit var device: UiDevice
    private lateinit var screenshotDir: File

    @Before
    fun setup() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        screenshotDir = File(instrumentation.targetContext.filesDir, "onboarding-screenshots").apply {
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
        val x = bounds.exactCenterX().toFloat()
        val y = bounds.exactCenterY().toFloat()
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
            val up = MotionEvent.obtain(downTime, downTime + 45, MotionEvent.ACTION_UP, localX, localY, 0)
            activity.window.decorView.dispatchTouchEvent(up)
            up.recycle()
        }
        device.waitForIdle()
    }

    private fun waitAndTapText(text: String, timeoutMs: Long = 10_000L) {
        SystemClock.sleep(350)
        val node = device.wait(Until.findObject(By.text(text)), timeoutMs)
            ?: device.wait(Until.findObject(By.textContains(text)), 3_000L)
        if (node == null) {
            snap("debug_missing_${text.replace(" ", "_")}")
        }
        assertNotNull("Expected UI node with text '$text'", node)
        tapNode(node!!)
    }

    private fun snap(name: String) {
        val out = File(screenshotDir, "$name.png")
        device.takeScreenshot(out)
    }

    @Test
    fun builtInAutomaticOnboardingAndCorruptedRecovery() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val app = targetContext.applicationContext as PocketAIApplication
        val pkg = targetContext.packageName

        // Verify bundled asset is packaged in APK
        assertTrue("Bundled aegis-core.gguf must exist in assets", app.modelRepository.hasBundledCoreAsset())

        // Verify corrupted file recovery in ModelRepository (corrupt file is replaced cleanly, no duplicates)
        val modelsDir = File(targetContext.filesDir, "models").apply { mkdirs() }
        val corruptFile = File(modelsDir, ModelRepository.AEGIS_CORE_FILE_NAME).apply {
            writeText("CORRUPT_HEADER")
        }
        assertFalse(ModelRepository.isValidCoreFile(corruptFile))
        app.modelRepository.refreshInstalledModels()
        assertFalse(app.modelRepository.getCoreModel().isInstalled)

        // Launch isolated app fresh
        device.wakeUp()
        instrumentation.uiAutomation.executeShellCommand("am start -W -n $pkg/com.pocketai.app.MainActivity").close()

        // 1. Welcome screen
        assertNotNull(device.wait(Until.findObject(By.textContains("Meet your personal AI")), 15_000))
        snap("builtin_01_welcome")

        // 2. Automatic Preparing AEGIS Core screen (extracts asset, checks compatibility, loads, runs first inference)
        waitAndTapText("Continue")
        assertNotNull(device.wait(Until.findObject(By.text("Preparing AEGIS Core")), 10_000))
        snap("builtin_02_preparing")

        val readyHeader = device.wait(Until.findObject(By.text("AEGIS is ready.")), 120_000)
        assertNotNull("Expected READY screen after automatic built-in initialization", readyHeader)
        assertTrue(app.inferenceEngine.status.value is InferenceStatus.Ready)

        // Verify single model file with no duplicate copies
        val installedFiles = modelsDir.listFiles()?.toList().orEmpty()
        assertTrue("Expected single aegis-core.gguf file", installedFiles.size == 1)
        assertTrue(installedFiles.first().name == ModelRepository.AEGIS_CORE_FILE_NAME)
        snap("builtin_03_ready")

        // 3. Enter Chat
        waitAndTapText("Start Chatting")
        assertNotNull(device.wait(Until.findObject(By.text("Ask AEGIS anything...")), 12_000))
        snap("builtin_04_chat")

        val prefs = runBlocking { app.preferences.userPreferencesFlow.first() }
        assertTrue("onboardingCompleted should be true", prefs.onboardingCompleted == true)
        assertTrue("modelImported should be true", prefs.modelImported)
    }
}
