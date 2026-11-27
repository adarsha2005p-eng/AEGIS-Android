package com.pocketai.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.pocketai.app.ui.PocketAIShell
import com.pocketai.app.ui.theme.PocketAITheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val inferenceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val prompt = intent?.getStringExtra("prompt") ?: return
            val app = application as? PocketAIApplication ?: return
            val nThreads = intent.getIntExtra("n_threads", -1).takeIf { it > 0 }
            val nThreadsBatch = intent.getIntExtra("n_threads_batch", -1).takeIf { it > 0 }
            val nBatch = intent.getIntExtra("n_batch", -1).takeIf { it > 0 }
            val maxTokens = intent.getIntExtra("max_tokens", -1).takeIf { it > 0 }
            val useAdpf = if (intent.hasExtra("use_adpf")) intent.getBooleanExtra("use_adpf", true) else null
            Log.i("PocketAI_Receiver", "Broadcast received prompt: $prompt")
            app.applicationScope.launch {
                app.agentOrchestrator.handleUserMessage(
                    promptText = prompt,
                    overrideThreads = nThreads,
                    overrideThreadsBatch = nThreadsBatch,
                    overrideBatch = nBatch,
                    overrideMaxTokens = maxTokens,
                    overrideUseAdpf = useAdpf
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PocketAITheme {
                PocketAIShell()
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(inferenceReceiver, IntentFilter("com.pocketai.app.RUN_INFERENCE"), RECEIVER_EXPORTED)
        } else {
            registerReceiver(inferenceReceiver, IntentFilter("com.pocketai.app.RUN_INFERENCE"))
        }

        handlePromptIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(inferenceReceiver)
        } catch (_: Exception) {}
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handlePromptIntent(intent)
    }

    private fun handlePromptIntent(intent: Intent?) {
        val prompt = intent?.getStringExtra("prompt") ?: return
        val app = application as? PocketAIApplication ?: return
        val nThreads = intent.getIntExtra("n_threads", -1).takeIf { it > 0 }
        val nThreadsBatch = intent.getIntExtra("n_threads_batch", -1).takeIf { it > 0 }
        val nBatch = intent.getIntExtra("n_batch", -1).takeIf { it > 0 }
        val maxTokens = intent.getIntExtra("max_tokens", -1).takeIf { it > 0 }
        val useAdpf = if (intent.hasExtra("use_adpf")) intent.getBooleanExtra("use_adpf", true) else null
        Log.i("MainActivity", "handlePromptIntent: received prompt: $prompt")
        app.applicationScope.launch {
            app.agentOrchestrator.handleUserMessage(
                promptText = prompt,
                overrideThreads = nThreads,
                overrideThreadsBatch = nThreadsBatch,
                overrideBatch = nBatch,
                overrideMaxTokens = maxTokens,
                overrideUseAdpf = useAdpf
            )
        }
    }
}
