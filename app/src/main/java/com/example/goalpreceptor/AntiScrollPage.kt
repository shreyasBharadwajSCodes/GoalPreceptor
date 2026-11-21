package com.example.goalpreceptor

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

class AntiScrollDeviceAdmin : DeviceAdminReceiver()

internal object AntiScrollSettings {
    const val ENABLED = "enabled"
    const val LIMIT = "limit_minutes"
    const val DEFAULT_LIMIT = 15
    const val MAX_LIMIT = 180

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("anti_scroll_monkey", Context.MODE_PRIVATE)

    fun admin(context: Context) = ComponentName(context, AntiScrollDeviceAdmin::class.java)

    fun canLock(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(admin(context)) == true
}

@Composable
internal fun AntiScrollPage() {
    val context = LocalContext.current
    val prefs = remember(context) { AntiScrollSettings.prefs(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(AntiScrollSettings.ENABLED, false)) }
    var minutes by rememberSaveable { mutableStateOf(prefs.getInt(AntiScrollSettings.LIMIT, AntiScrollSettings.DEFAULT_LIMIT).toString()) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var screenLock by remember { mutableStateOf(AntiScrollSettings.canLock(context)) }
    var failed by remember { mutableStateOf(false) }

    fun sync() {
        val service = Intent(context, AntiScrollService::class.java)
        failed = try {
            if (enabled && overlay) context.startForegroundService(service) else context.stopService(service)
            false
        } catch (_: IllegalStateException) {
            true
        } catch (_: SecurityException) {
            true
        }
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == AntiScrollSettings.ENABLED) enabled = prefs.getBoolean(key, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        overlay = Settings.canDrawOverlays(context)
        screenLock = AntiScrollSettings.canLock(context)
        sync()
    }

    fun launchSettings(intent: Intent) {
        try {
            settings.launch(intent)
        } catch (_: ActivityNotFoundException) {
            failed = true
        } catch (_: SecurityException) {
            failed = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.widgets_page), style = MaterialTheme.typography.headlineSmall)
        val title = stringResource(R.string.anti_scroll_widget)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    overlay = Settings.canDrawOverlays(context)
                    screenLock = AntiScrollSettings.canLock(context)
                    prefs.edit().putBoolean(AntiScrollSettings.ENABLED, it).apply()
                    sync()
                },
                modifier = Modifier.semantics { contentDescription = title },
            )
        }
        Text(stringResource(R.string.anti_scroll_description), style = MaterialTheme.typography.bodyMedium)
        if (enabled) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { value ->
                    if (value.length <= 3 && value.all { it.isDigit() }) {
                        minutes = value
                        value.toIntOrNull()?.takeIf { it in 1..AntiScrollSettings.MAX_LIMIT }?.let {
                            prefs.edit().putInt(AntiScrollSettings.LIMIT, it).apply()
                        }
                    }
                },
                label = { Text(stringResource(R.string.anti_scroll_limit)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text(stringResource(R.string.anti_scroll_range, AntiScrollSettings.MAX_LIMIT)) },
                isError = minutes.toIntOrNull()?.let { it !in 1..AntiScrollSettings.MAX_LIMIT } ?: true,
                singleLine = true,
            )
            if (!overlay) {
                TextButton(onClick = {
                    launchSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                }) { Text(stringResource(R.string.anti_scroll_allow_overlay)) }
            }
            if (!screenLock) {
                TextButton(onClick = {
                    launchSettings(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AntiScrollSettings.admin(context))
                        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.anti_scroll_admin_reason)))
                }) { Text(stringResource(R.string.anti_scroll_allow_lock)) }
            }
        }
        if (screenLock) {
            TextButton(onClick = {
                try {
                    context.getSystemService(DevicePolicyManager::class.java)
                        ?.removeActiveAdmin(AntiScrollSettings.admin(context))
                    screenLock = false
                } catch (_: SecurityException) {
                    failed = true
                }
            }) { Text(stringResource(R.string.anti_scroll_remove_lock)) }
        }
        if (failed) Text(stringResource(R.string.anti_scroll_start_failed), color = MaterialTheme.colorScheme.error)
    }
}
