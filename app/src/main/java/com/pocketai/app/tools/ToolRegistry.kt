package com.pocketai.app.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceBatteryTool : PocketTool {
    override val name: String = "get_battery_status"
    override val displayName: String = "Battery Diagnostics"
    override val description: String = "Retrieves battery percentage, health, charging state and temperature."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = false

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val statusIntent = context.registerReceiver(null, filter)
            ?: return ToolResult.Error("Unable to read battery sensor")

        val level = statusIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = statusIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (scale > 0) (level * 100) / scale else -1

        val tempTenths = statusIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val tempCelsius = tempTenths / 10.0

        val plugged = statusIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        val isPlugged = plugged == BatteryManager.BATTERY_PLUGGED_AC ||
                plugged == BatteryManager.BATTERY_PLUGGED_USB ||
                plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = powerManager?.isPowerSaveMode ?: false

        return ToolResult.Success(
            "Battery: $pct% | Temperature: ${tempCelsius}°C | Charging: $isPlugged | Battery Saver: $isPowerSave"
        )
    }
}

class DeviceStorageTool : PocketTool {
    override val name: String = "get_storage_status"
    override val displayName: String = "Storage Diagnostics"
    override val description: String = "Reads internal flash memory available for GGUF models and system caches."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = false

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong

        val availGb = availableBytes / (1024 * 1024 * 1024.0)
        val totalGb = totalBytes / (1024 * 1024 * 1024.0)

        return ToolResult.Success(
            "Internal Storage: %.2f GB free out of %.2f GB total.".format(availGb, totalGb)
        )
    }
}

class SystemTimeTool : PocketTool {
    override val name: String = "get_system_time"
    override val displayName: String = "Device Clock"
    override val description: String = "Returns current local device time, date, and timezone."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = false

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val sdf = SimpleDateFormat("EEEE, MMMM dd, yyyy HH:mm:ss z", Locale.getDefault())
        return ToolResult.Success("Local Device Time: " + sdf.format(Date()))
    }
}

class VibrationTool : PocketTool {
    override val name: String = "trigger_haptic"
    override val displayName: String = "Haptic Vibration"
    override val description: String = "Triggers an on-device tactile alert pulse."
    override val requiredPermissions: List<String> = listOf(android.Manifest.permission.VIBRATE)
    override val isSensitiveAction: Boolean = false

    override val parameters: List<ToolParameter> = listOf(
        ToolParameter(
            name = "duration_ms",
            type = "number",
            description = "Pulse duration in milliseconds (default 120ms)",
            required = false,
            defaultVal = "120"
        )
    )

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        for (perm in requiredPermissions) {
            if (ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.NeedsPermission(requiredPermissions)
            }
        }

        val duration = params["duration_ms"]?.toLongOrNull()?.coerceIn(50, 1000) ?: 120L
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                vibrator?.vibrate(duration)
            }
            return ToolResult.Success("Haptic pulse (${duration}ms) delivered.")
        } catch (e: Exception) {
            return ToolResult.Error("Vibration failed: ${e.message}")
        }
    }
}

class DeviceVolumeTool : PocketTool {
    override val name: String = "adjust_volume"
    override val displayName: String = "Volume Control"
    override val description: String = "Adjusts device media volume up or down."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = true

    override val parameters: List<ToolParameter> = listOf(
        ToolParameter(
            name = "direction",
            type = "string",
            description = "Direction to adjust: 'up' or 'down'",
            required = true,
            defaultVal = "up"
        )
    )

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val confirmed = params["confirmed"] == "true"
        if (!confirmed) {
            return ToolResult.NeedsConfirmation(
                toolName = displayName,
                explanation = "PocketAI is requesting to modify your device media volume.",
                params = params
            )
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = params["direction"] ?: "up"
        val adjustDir = if (direction.equals("down", ignoreCase = true)) AudioManager.ADJUST_LOWER else AudioManager.ADJUST_RAISE

        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjustDir, AudioManager.FLAG_SHOW_UI)
        return ToolResult.Success("Media volume adjusted $direction.")
    }
}

class NetworkStatusTool : PocketTool {
    override val name: String = "get_network_status"
    override val displayName: String = "Local Network Diagnostics"
    override val description: String = "Inspects local radio state (WiFi, Airplane Mode) purely on-device without data transfer."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = false

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(activeNetwork)

        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ?: false
        val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ?: false
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false

        return ToolResult.Success(
            "Local Interface State: WiFi Active: $isWifi | Cellular Active: $isCellular | External Link: $hasInternet (PocketAI uses zero internet bandwidth)."
        )
    }
}

class ScreenBrightnessTool : PocketTool {
    override val name: String = "get_screen_brightness"
    override val displayName: String = "Display Brightness"
    override val description: String = "Reads current screen brightness level (0-255)."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = false

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        return try {
            val brightness = Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            val pct = ((brightness * 100) / 255)
            ToolResult.Success("Current Screen Brightness: $pct% ($brightness / 255)")
        } catch (e: Exception) {
            ToolResult.Error("Unable to read screen brightness: ${e.message}")
        }
    }
}

class DeviceTimerTool : PocketTool {
    override val name: String = "set_timer"
    override val displayName: String = "Countdown Timer"
    override val description: String = "Sets an on-device local countdown timer."
    override val requiredPermissions: List<String> = emptyList()
    override val isSensitiveAction: Boolean = true

    override val parameters: List<ToolParameter> = listOf(
        ToolParameter(
            name = "seconds",
            type = "number",
            description = "Timer duration in seconds",
            required = true,
            defaultVal = "60"
        ),
        ToolParameter(
            name = "message",
            type = "string",
            description = "Timer label / reason",
            required = false,
            defaultVal = "PocketAI Timer"
        )
    )

    override suspend fun execute(context: Context, params: Map<String, String>): ToolResult {
        val seconds = params["seconds"]?.toIntOrNull() ?: 60
        val label = params["message"] ?: "PocketAI Timer"

        val confirmed = params["confirmed"] == "true"
        if (!confirmed) {
            return ToolResult.NeedsConfirmation(
                toolName = displayName,
                explanation = "PocketAI is requesting to start a $seconds-second timer labeled '$label'.",
                params = params
            )
        }

        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                ToolResult.Success("Timer set for $seconds seconds: '$label'")
            } else {
                ToolResult.Success("Simulated timer scheduled for $seconds seconds (No default clock app found on device).")
            }
        } catch (e: Exception) {
            ToolResult.Error("Could not set timer: ${e.message}")
        }
    }
}

class ToolRegistry(private val context: Context) {
    val availableTools: List<PocketTool> = listOf(
        DeviceBatteryTool(),
        DeviceStorageTool(),
        SystemTimeTool(),
        VibrationTool(),
        DeviceVolumeTool(),
        NetworkStatusTool(),
        ScreenBrightnessTool(),
        DeviceTimerTool()
    )

    fun findTool(name: String): PocketTool? = availableTools.firstOrNull { it.name == name }

    fun validateParameters(tool: PocketTool, params: Map<String, String>): Result<Map<String, String>> {
        val validated = mutableMapOf<String, String>()
        val allowedKeys = tool.parameters.map { it.name }.toSet() + "confirmed"

        // Check for unrecognized / arbitrary parameter injections
        val unknownKeys = params.keys - allowedKeys
        if (unknownKeys.isNotEmpty()) {
            return Result.failure(
                IllegalArgumentException("Security error: unexpected argument(s) ${unknownKeys.joinToString()} for tool '${tool.name}'")
            )
        }

        for (param in tool.parameters) {
            val value = params[param.name] ?: param.defaultVal
            if (value == null) {
                if (param.required) {
                    return Result.failure(
                        IllegalArgumentException("Validation error: missing required parameter '${param.name}' for tool '${tool.name}'")
                    )
                }
            } else {
                when (param.type) {
                    "number" -> {
                        if (value.toDoubleOrNull() == null) {
                            return Result.failure(
                                IllegalArgumentException("Validation error: parameter '${param.name}' must be a valid number, got '$value'")
                            )
                        }
                    }
                    "boolean" -> {
                        if (!value.equals("true", ignoreCase = true) && !value.equals("false", ignoreCase = true)) {
                            return Result.failure(
                                IllegalArgumentException("Validation error: parameter '${param.name}' must be a boolean ('true' or 'false'), got '$value'")
                            )
                        }
                    }
                }
                validated[param.name] = value
            }
        }

        if (params.containsKey("confirmed")) {
            validated["confirmed"] = params["confirmed"]!!
        }

        return Result.success(validated)
    }

    suspend fun executeTool(name: String, params: Map<String, String>): ToolResult {
        val tool = findTool(name) ?: return ToolResult.Error("Security violation: tool '$name' is not registered.")

        val validationResult = validateParameters(tool, params)
        if (validationResult.isFailure) {
            return ToolResult.Error(validationResult.exceptionOrNull()?.message ?: "Parameter validation failed")
        }

        val sanitizedParams = validationResult.getOrThrow()
        return tool.execute(context, sanitizedParams)
    }
}
