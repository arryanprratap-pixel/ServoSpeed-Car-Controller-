package com.example.data

import android.content.Context
import com.example.model.AppLanguage
import com.example.model.CommandConfig
import com.example.model.ControllerMode
import com.example.model.SpeedScaleMode

data class SavedSettings(
    val mode: ControllerMode,
    val vibrationEnabled: Boolean,
    val hapticsEnabled: Boolean,
    val darkMode: Boolean,
    val language: AppLanguage,
    val steerSensitivity: Float,
    val autoStopOnRelease: Boolean,
    val keepScreenOn: Boolean,
    val autoReconnect: Boolean,
    val lastDeviceName: String?,
    val lastDeviceAddress: String?,
    val speedScaleMode: SpeedScaleMode,
    val speedPwm: Int,
    val commandConfig: CommandConfig,
)

class PreferencesManager(context: Context) {
    private val prefs = context.getSharedPreferences("apex_rc_prefs", Context.MODE_PRIVATE)

    fun load(): SavedSettings {
        val mode = runCatching {
            ControllerMode.valueOf(prefs.getString("mode", ControllerMode.BASIC.name)!!)
        }.getOrDefault(ControllerMode.BASIC)
        val language = runCatching {
            AppLanguage.valueOf(prefs.getString("language", AppLanguage.ENGLISH.name)!!)
        }.getOrDefault(AppLanguage.ENGLISH)
        val speedMode = runCatching {
            SpeedScaleMode.valueOf(prefs.getString("speed_mode", SpeedScaleMode.PWM_0_255.name)!!)
        }.getOrDefault(SpeedScaleMode.PWM_0_255)

        return SavedSettings(
            mode = mode,
            vibrationEnabled = prefs.getBoolean("vibration", false),
            hapticsEnabled = prefs.getBoolean("haptics", true),
            darkMode = prefs.getBoolean("dark_mode", true),
            language = language,
            steerSensitivity = prefs.getFloat("steer_sensitivity", 0.55f),
            autoStopOnRelease = prefs.getBoolean("auto_stop", true),
            keepScreenOn = prefs.getBoolean("keep_screen_on", true),
            autoReconnect = prefs.getBoolean("auto_reconnect", true),
            lastDeviceName = prefs.getString("last_bt_name", null),
            lastDeviceAddress = prefs.getString("last_bt_addr", null),
            speedScaleMode = speedMode,
            speedPwm = prefs.getInt("speed_pwm", 180).coerceIn(0, 255),
            commandConfig = CommandConfig(
                forward = prefs.getString("cmd_f", "F") ?: "F",
                backward = prefs.getString("cmd_b", "B") ?: "B",
                left = prefs.getString("cmd_l", "L") ?: "L",
                right = prefs.getString("cmd_r", "R") ?: "R",
                forwardLeft = prefs.getString("cmd_fl", "G") ?: "G",
                forwardRight = prefs.getString("cmd_fr", "I") ?: "I",
                backwardLeft = prefs.getString("cmd_bl", "H") ?: "H",
                backwardRight = prefs.getString("cmd_br", "J") ?: "J",
                stop = prefs.getString("cmd_s", "S") ?: "S",
                pwmPrefix = prefs.getString("pwm_prefix", "M") ?: "M",
                appendNewlineForPwm = prefs.getBoolean("pwm_nl", true),
                useClassicScale10Chars = prefs.getBoolean("classic_10", true),
            ),
        )
    }

    fun saveLastDevice(name: String, address: String) {
        prefs.edit()
            .putString("last_bt_name", name)
            .putString("last_bt_addr", address)
            .apply()
    }

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun saveInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun saveFloat(key: String, value: Float) {
        prefs.edit().putFloat(key, value).apply()
    }

    fun saveString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun saveCommandConfig(cfg: CommandConfig) {
        prefs.edit()
            .putString("cmd_f", cfg.forward)
            .putString("cmd_b", cfg.backward)
            .putString("cmd_l", cfg.left)
            .putString("cmd_r", cfg.right)
            .putString("cmd_fl", cfg.forwardLeft)
            .putString("cmd_fr", cfg.forwardRight)
            .putString("cmd_bl", cfg.backwardLeft)
            .putString("cmd_br", cfg.backwardRight)
            .putString("cmd_s", cfg.stop)
            .putString("pwm_prefix", cfg.pwmPrefix)
            .putBoolean("pwm_nl", cfg.appendNewlineForPwm)
            .putBoolean("classic_10", cfg.useClassicScale10Chars)
            .apply()
    }
}
