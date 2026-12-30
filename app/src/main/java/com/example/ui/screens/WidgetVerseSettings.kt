package com.example.ui.screens

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.SelahPreferences
import com.example.ui.SelahViewModel
import com.example.widget.WidgetVerses

@Composable
fun WidgetVerseSettings(prefs: SelahPreferences) {
    val viewModel: SelahViewModel = viewModel()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var batteryAllowed by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryAllowed = isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var custom by remember(prefs.rotationMinutes) { mutableStateOf(prefs.rotationMinutes.toString()) }
    var words by remember(prefs.widgetWords) { mutableStateOf(prefs.widgetWords) }
    val preview by produceState("", prefs.widgetFullBible, prefs.widgetWords, prefs.widgetWordShare, prefs.translation, prefs.rotationMinutes) {
        val verse = WidgetVerses.pick(context, prefs)
        value = verse.textFor(prefs.translation) + "\n— " + verse.referenceFor(prefs.translation)
    }
    fun save(full: Boolean = prefs.widgetFullBible, share: Int = prefs.widgetWordShare) =
        viewModel.setWidgetVerseRule(full, words.trim(), share)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (batteryAllowed) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(if (batteryAllowed) R.string.battery_status_allowed else R.string.battery_status_limited),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        stringResource(if (batteryAllowed) R.string.battery_status_allowed_body else R.string.battery_status_limited_body),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!batteryAllowed) {
                        Button(onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }) { Text(stringResource(R.string.battery_allow_button)) }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!prefs.widgetFullBible, { save(full = false) }, { Text(stringResource(R.string.widget_source_library)) })
            FilterChip(prefs.widgetFullBible, { save(full = true) }, { Text(stringResource(R.string.widget_source_bible)) })
        }
        OutlinedTextField(
            words, { words = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.widget_words)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() })
        )
        Text(stringResource(R.string.widget_share), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(50, 75, 100).forEach { share ->
                FilterChip(prefs.widgetWordShare == share, { save(share = share) }, { Text("$share%") })
            }
        }
        Text(stringResource(R.string.widget_rotation), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 5, 15, 30, 60, 180, 360, 720, 1440).forEach { minutes ->
                FilterChip(
                    prefs.rotationMinutes == minutes,
                    { viewModel.setRotation(minutes, prefs.syncToday) },
                    { Text(periodLabel(minutes)) }
                )
            }
        }
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= 31 && prefs.rotationMinutes < 60 && !alarms.canScheduleExactAlarms()) {
            TextButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }) { Text(stringResource(R.string.widget_exact_alarm)) }
        }
        fun applyCustom() {
            val minutes = custom.toIntOrNull() ?: return
            if (minutes != prefs.rotationMinutes) viewModel.setRotation(minutes, prefs.syncToday)
        }
        OutlinedTextField(
            custom, { custom = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.widget_rotation_custom)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { applyCustom() })
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.widget_sync_today), Modifier.weight(1f))
            Switch(prefs.syncToday, { viewModel.setRotation(prefs.rotationMinutes, it) })
        }
        Button(onClick = { save(); applyCustom() }) { Text(stringResource(R.string.widget_apply)) }
        Text(preview, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun isBatteryOptimizationIgnored(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

@Composable
fun periodLabel(minutes: Int): String = when {
    minutes % 1440 == 0 -> stringResource(R.string.unit_days, minutes / 1440)
    minutes % 60 == 0 -> stringResource(R.string.unit_hours, minutes / 60)
    else -> stringResource(R.string.unit_minutes, minutes)
}

/** «Стих дня» или, при синхронизации с виджетом, «Слово на 30 мин». */
@Composable
fun todayBadgeText(): String {
    val viewModel: SelahViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    return if (prefs.syncToday && prefs.rotationMinutes != 1440) {
        stringResource(R.string.verse_for, periodLabel(prefs.rotationMinutes))
    } else {
        stringResource(R.string.today_badge)
    }
}