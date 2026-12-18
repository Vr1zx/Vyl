package com.vyl.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vyl.app.BuildConfig
import com.vyl.app.R
import com.vyl.app.core.SecureChannel
import com.vyl.app.core.VylEngine
import com.vyl.app.ui.Avatar
import com.vyl.app.ui.SectionLabel
import com.vyl.app.ui.SoftChip
import com.vyl.app.ui.ThemeMode
import com.vyl.app.update.UpdateChecker
import com.vyl.app.update.UpdateInfo
import kotlinx.coroutines.launch
import java.util.Locale

private enum class UpdateStatus { NONE, CHECKING, UP_TO_DATE, FAILED, NEEDS_PERMISSION }

@Composable
fun SettingsScreen(
    engine: VylEngine,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    missingPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(engine.displayName) }
    var phone by remember { mutableStateOf(engine.phoneNumber.value) }
    var editName by remember { mutableStateOf(false) }
    var editPhone by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf(UpdateStatus.NONE) }
    var availableInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var dialogDismissedFor by remember { mutableIntStateOf(-1) }
    var downloading by remember { mutableStateOf<Float?>(null) }
    val savedText = stringResource(R.string.saved)
    val failedText = stringResource(R.string.update_failed)
    val fingerprint = remember {
        runCatching {
            SecureChannel.fingerprint(SecureChannel.decodePublicKey(engine.identityPublicKey))
        }.getOrDefault("")
    }

    fun checkUpdates() {
        updateStatus = UpdateStatus.CHECKING
        scope.launch {
            try {
                val info = UpdateChecker.checkForUpdate()
                if (info == null) {
                    updateStatus = UpdateStatus.UP_TO_DATE
                } else {
                    availableInfo = info
                    updateStatus = UpdateStatus.NONE
                }
            } catch (_: Exception) {
                updateStatus = UpdateStatus.FAILED
                onShowMessage(failedText)
            }
        }
    }

    fun downloadAndInstall(info: UpdateInfo) {
        if (!UpdateChecker.canInstallPackages(context)) {
            updateStatus = UpdateStatus.NEEDS_PERMISSION
            return
        }
        scope.launch {
            downloading = 0f
            try {
                val file = UpdateChecker.download(context, info) { downloading = it }
                downloading = null
                if (!UpdateChecker.installApk(context, file)) {
                    updateStatus = UpdateStatus.NEEDS_PERMISSION
                } else {
                    availableInfo = null
                    updateStatus = UpdateStatus.NONE
                }
            } catch (_: Exception) {
                downloading = null
                updateStatus = UpdateStatus.FAILED
                onShowMessage(failedText)
            }
        }
    }

    fun openLanguageSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Settings.ACTION_LOCALE_SETTINGS)
        }
        runCatching { context.startActivity(intent) }
    }

    if (editName) {
        EditFieldDialog(
            title = stringResource(R.string.display_name),
            initial = name,
            keyboardType = KeyboardType.Text,
            onDismiss = { editName = false },
            onSave = {
                name = it
                engine.saveDisplayName(it)
                engine.scanNow()
                editName = false
                onShowMessage(savedText)
            },
        )
    }
    if (editPhone) {
        EditFieldDialog(
            title = stringResource(R.string.phone_number),
            initial = phone,
            keyboardType = KeyboardType.Phone,
            onDismiss = { editPhone = false },
            onSave = {
                phone = it
                engine.savePhoneNumber(it)
                editPhone = false
                onShowMessage(savedText)
            },
        )
    }

    val info = availableInfo
    if (info != null && dialogDismissedFor != info.versionCode && downloading == null) {
        AlertDialog(
            onDismissRequest = { dialogDismissedFor = info.versionCode },
            title = { Text(stringResource(R.string.update_available, info.versionName)) },
            text = {
                Text(
                    stringResource(R.string.version, info.versionName) +
                        " (${info.versionCode})"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialogDismissedFor = info.versionCode
                    downloadAndInstall(info)
                }) { Text(stringResource(R.string.download_update)) }
            },
            dismissButton = {
                TextButton(onClick = { dialogDismissedFor = info.versionCode }) {
                    Text(stringResource(R.string.decline))
                }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall)
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SettingsGroup {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(name = name, seed = engine.deviceId, size = 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (phone.isBlank()) stringResource(R.string.phone_missing) else phone,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(
                    icon = Icons.Filled.Person,
                    title = stringResource(R.string.display_name),
                    value = name,
                    onClick = { editName = true },
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(
                    icon = Icons.Filled.Phone,
                    title = stringResource(R.string.my_phone_number),
                    value = if (phone.isBlank()) stringResource(R.string.not_set) else phone,
                    onClick = { editPhone = true },
                )
            }

            SectionLabel(stringResource(R.string.theme))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                                            ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                                            ThemeMode.DARK -> stringResource(R.string.theme_dark)
                                        }
                                    )
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(
                    icon = Icons.Filled.Language,
                    title = stringResource(R.string.language),
                    value = Locale.getDefault().getDisplayLanguage(Locale.getDefault())
                        .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                    onClick = { openLanguageSettings() },
                )
            }

            if (missingPermissions) {
                SectionLabel(stringResource(R.string.permissions_title))
                SettingsGroup {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.permissions_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(onClick = onRequestPermissions, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.grant_permissions))
                    }
                }
            }

            SectionLabel(stringResource(R.string.security))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(R.string.end_to_end_encrypted), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.encryption_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (fingerprint.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.my_fingerprint, fingerprint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(
                    icon = Icons.Filled.Lock,
                    title = stringResource(R.string.reset_trusted),
                    value = "",
                    onClick = {
                        engine.resetTrustedDevices()
                        onShowMessage(savedText)
                    },
                )
            }

            SectionLabel(stringResource(R.string.about_title))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.about_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.how_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.how_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionLabel(stringResource(R.string.check_updates))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.check_updates), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.version, BuildConfig.VERSION_NAME) +
                                    " (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    when {
                        downloading != null -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.downloading, (((downloading ?: 0f) * 100).toInt())),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        updateStatus == UpdateStatus.CHECKING -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.checking), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        else -> {
                            Button(onClick = { checkUpdates() }) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.check_updates))
                            }
                        }
                    }
                    when (updateStatus) {
                        UpdateStatus.UP_TO_DATE -> {
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(R.string.up_to_date), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                        }
                        UpdateStatus.FAILED -> {
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(R.string.update_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        UpdateStatus.NEEDS_PERMISSION -> {
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.update_permission), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { UpdateChecker.openInstallPermissionSettings(context) }) {
                                Text(stringResource(R.string.allow_install))
                            }
                        }
                        else -> { /* nothing to show */ }
                    }
                    if (availableInfo != null && downloading == null && updateStatus != UpdateStatus.CHECKING) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.update_available, availableInfo!!.versionName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { downloadAndInstall(availableInfo!!) }) {
                                Text(stringResource(R.string.download_update))
                            }
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
                SoftChip(stringResource(R.string.local_only))
            }
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(
                Modifier.padding(bottom = 12.dp)
            ),
    ) {
        androidx.compose.material3.Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(20.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (value.isNotBlank()) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EditFieldDialog(
    title: String,
    initial: String,
    keyboardType: KeyboardType,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
