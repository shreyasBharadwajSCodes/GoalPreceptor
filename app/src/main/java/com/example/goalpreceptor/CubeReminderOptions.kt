package com.example.goalpreceptor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.goalpreceptor.cube.CubeDetails
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.ReminderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CubeReminderOptions(
    details: CubeDetails,
    engine: CubeEngine,
    onChange: ((CubeDetails) -> CubeDetails) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var notificationPermission by remember { mutableStateOf(CubeReminderManager.notificationsAllowed(context)) }
    var alarmPermission by remember { mutableStateOf(CubeReminderManager.exactAlarmsAllowed(context)) }
    var fullScreenPermission by remember { mutableStateOf(CubeReminderManager.fullScreenAllowed(context)) }
    var requestFailed by remember { mutableStateOf(false) }

    fun refresh() {
        notificationPermission = CubeReminderManager.notificationsAllowed(context)
        alarmPermission = CubeReminderManager.exactAlarmsAllowed(context)
        fullScreenPermission = CubeReminderManager.fullScreenAllowed(context)
        scope.launch(Dispatchers.IO) { CubeReminderManager.refresh(context, engine) }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.query(
                            uri,
                            arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                            null, null, null,
                        )?.use { if (it.moveToFirst()) it.getString(0) else null }
                    } catch (_: SecurityException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
                requestFailed = name.isNullOrBlank()
                if (!name.isNullOrBlank()) onChange { it.copy(reminderContact = name) }
            }
        }
    }

    Column {
        Text(stringResource(R.string.reminder_type), style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { menu = true }) {
                Text(stringResource(details.reminderType.label))
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                ReminderType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(stringResource(type.label)) },
                        onClick = {
                            menu = false
                            onChange { it.copy(reminderType = type) }
                        },
                    )
                }
            }
        }
        if (details.reminderType == ReminderType.ContactCall) {
            TextButton(onClick = {
                try {
                    requestFailed = false
                    contactPicker.launch(null)
                } catch (_: ActivityNotFoundException) {
                    requestFailed = true
                }
            }) {
                Text(details.reminderContact ?: stringResource(R.string.choose_reminder_contact))
            }
            Text(stringResource(R.string.simulated_call_description), style = MaterialTheme.typography.bodySmall)
        }
        if (!notificationPermission) {
            TextButton(onClick = {
                if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                } else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text(stringResource(R.string.allow_reminder_notifications)) }
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                TextButton(onClick = {
                    settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text(stringResource(R.string.reminder_notification_settings)) }
            }
        }
        if (!alarmPermission) {
            TextButton(onClick = {
                try {
                    requestFailed = false
                    settings.launch(exactAlarmSettings(context))
                } catch (_: ActivityNotFoundException) {
                    requestFailed = true
                }
            }) { Text(stringResource(R.string.allow_exact_alarms)) }
        }
        if (details.reminderType == ReminderType.ContactCall && !fullScreenPermission) {
            TextButton(onClick = {
                try {
                    settings.launch(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
                } catch (_: ActivityNotFoundException) {
                    requestFailed = true
                }
            }) { Text(stringResource(R.string.allow_call_screen)) }
        }
        if (requestFailed) Text(stringResource(R.string.reminder_option_unavailable), color = MaterialTheme.colorScheme.error)
    }
}


internal fun exactAlarmSettings(context: android.content.Context): Intent =
    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
