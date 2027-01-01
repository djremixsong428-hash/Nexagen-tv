package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StreamQuality
import com.example.data.update.ApkUpdateState
import com.example.data.xtream.XtreamAccountInfo
import com.example.data.xtream.XtreamProfile
import com.example.ui.theme.BrandCoralRed
import com.example.ui.theme.CardBorderSubtle
import com.example.ui.theme.CardSlate
import com.example.ui.theme.CardSlateFocused
import com.example.ui.theme.EpgProgressBlue
import com.example.ui.theme.FocusBorderWhite
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PillSecondaryBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsAndSourceOverlay(
    currentQuality: StreamQuality,
    lowRamRgb565: Boolean,
    preferTsLiveStream: Boolean,
    savedM3uUrl: String,
    savedEpgUrl: String,
    isSyncing: Boolean,
    syncStatusMessage: String?,
    xtreamProfiles: List<XtreamProfile>,
    activeXtreamProfile: XtreamProfile?,
    xtreamAccountInfo: XtreamAccountInfo?,
    isValidatingXtream: Boolean,
    xtreamErrorMessage: String?,
    onSelectQuality: (StreamQuality) -> Unit,
    onToggleLowRam: (Boolean) -> Unit,
    onTogglePreferTs: (Boolean) -> Unit,
    onLoginXtream: (serverUrl: String, username: String, password: String, label: String) -> Unit,
    onSwitchProfile: (XtreamProfile) -> Unit,
    onLogoutProfile: (String) -> Unit,
    onSyncM3u: (String, String) -> Unit,
    onResetToSample: () -> Unit,
    currentVersionName: String,
    currentVersionCode: Int,
    contentVersionHash: String,
    lastContentSyncMs: Long,
    updateManifestUrl: String,
    lastUpdateCheckMs: Long,
    apkUpdateState: ApkUpdateState,
    onSaveManifestUrl: (String) -> Unit,
    onCheckUpdate: (String) -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    // 0 = Xtream Codes, 1 = M3U URL
    var selectedSourceTab by remember { mutableIntStateOf(0) }

    var serverUrl by remember(activeXtreamProfile?.id) {
        mutableStateOf(activeXtreamProfile?.serverUrl ?: "http://livebox.pro:80")
    }
    var username by remember(activeXtreamProfile?.id) {
        mutableStateOf(activeXtreamProfile?.username.orEmpty())
    }
    var password by remember(activeXtreamProfile?.id) {
        mutableStateOf(activeXtreamProfile?.password.orEmpty())
    }
    var profileLabel by remember(activeXtreamProfile?.id) {
        mutableStateOf(activeXtreamProfile?.label.orEmpty())
    }
    var showPassword by remember { mutableStateOf(false) }

    var m3uInput by remember(savedM3uUrl) { mutableStateOf(savedM3uUrl) }
    var epgInput by remember(savedEpgUrl) { mutableStateOf(savedEpgUrl) }
    var manifestInput by remember(updateManifestUrl) { mutableStateOf(updateManifestUrl) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg.copy(alpha = 0.90f))
            .padding(20.dp)
            .testTag("settings_overlay"),
        contentAlignment = Alignment.Center
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardSlate)
                .border(1.dp, CardBorderSubtle, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item(key = "hdr", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.add_source_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("settings_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }
            }

            // Two Tabs: "Xtream Codes" & "M3U URL"
            item(key = "source_tabs", contentType = "tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SourceTabButton(
                        label = stringResource(R.string.source_tab_xtream),
                        icon = Icons.Rounded.Dns,
                        selected = selectedSourceTab == 0,
                        onClick = { selectedSourceTab = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_source_xtream")
                    )
                    SourceTabButton(
                        label = stringResource(R.string.source_tab_m3u),
                        icon = Icons.Rounded.Link,
                        selected = selectedSourceTab == 1,
                        onClick = { selectedSourceTab = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_source_m3u")
                    )
                }
            }

            if (selectedSourceTab == 0) {
                // Active Account Status Card
                if (xtreamAccountInfo != null && activeXtreamProfile != null) {
                    item(key = "xtream_status", contentType = "status_card") {
                        AccountStatusBanner(
                            profile = activeXtreamProfile,
                            info = xtreamAccountInfo,
                            onLogout = { onLogoutProfile(activeXtreamProfile.id) }
                        )
                    }
                }

                // Xtream Login Form
                item(key = "xtream_server", contentType = "input") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvOutlinedField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = stringResource(R.string.xtream_server_label),
                            placeholder = stringResource(R.string.xtream_server_hint),
                            modifier = Modifier
                                .weight(1.7f)
                                .testTag("xtream_server_input")
                        )
                        TvOutlinedField(
                            value = profileLabel,
                            onValueChange = { profileLabel = it },
                            label = stringResource(R.string.xtream_profile_label),
                            placeholder = "Living Room",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("xtream_label_input")
                        )
                    }
                }

                item(key = "xtream_creds", contentType = "input") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvOutlinedField(
                            value = username,
                            onValueChange = { username = it },
                            label = stringResource(R.string.xtream_username_label),
                            placeholder = "username",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("xtream_username_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.xtream_password_label), color = TextSecondary) },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password",
                                        tint = TextSecondary
                                    )
                                }
                            },
                            colors = tvTextFieldColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("xtream_password_input")
                        )
                    }
                }

                if (isValidatingXtream || isSyncing || !xtreamErrorMessage.isNullOrBlank() || !syncStatusMessage.isNullOrBlank()) {
                    item(key = "xtream_feedback", contentType = "feedback") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isValidatingXtream || isSyncing) {
                                CircularProgressIndicator(
                                    color = EpgProgressBlue,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            val text = when {
                                isValidatingXtream -> stringResource(R.string.xtream_validating)
                                isSyncing -> stringResource(R.string.settings_syncing)
                                !xtreamErrorMessage.isNullOrBlank() -> xtreamErrorMessage
                                else -> syncStatusMessage.orEmpty()
                            }
                            val color = when {
                                !xtreamErrorMessage.isNullOrBlank() -> Color(0xFFFF6B6B)
                                isValidatingXtream || isSyncing -> EpgProgressBlue
                                else -> TextSecondary
                            }
                            Text(text = text, style = MaterialTheme.typography.labelMedium, color = color)
                        }
                    }
                }

                item(key = "xtream_actions", contentType = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsActionChip(
                            title = stringResource(R.string.xtream_login_action),
                            selected = true,
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("xtream_login_button"),
                            onClick = {
                                if (!isValidatingXtream && !isSyncing) {
                                    onLoginXtream(serverUrl, username, password, profileLabel)
                                }
                            }
                        )
                        SettingsActionChip(
                            title = stringResource(R.string.settings_reset_sample),
                            selected = false,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reset_sample_button"),
                            onClick = { if (!isSyncing) onResetToSample() }
                        )
                    }
                }

                // Saved Encrypted Profiles Switcher
                if (xtreamProfiles.isNotEmpty()) {
                    item(key = "profiles_header", contentType = "subheader") {
                        Text(
                            text = stringResource(R.string.xtream_saved_profiles),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextSecondary
                        )
                    }
                    items(
                        items = xtreamProfiles,
                        key = { "profile_${it.id}" },
                        contentType = { "xtream_profile_row" }
                    ) { profile ->
                        val isActive = profile.id == activeXtreamProfile?.id
                        SavedProfileRow(
                            profile = profile,
                            isActive = isActive,
                            onSelect = { onSwitchProfile(profile) },
                            onDelete = { onLogoutProfile(profile.id) }
                        )
                    }
                }
            } else {
                // M3U URL Tab
                item(key = "m3u_url", contentType = "input") {
                    TvOutlinedField(
                        value = m3uInput,
                        onValueChange = { m3uInput = it },
                        label = "M3U / M3U8 URL",
                        placeholder = stringResource(R.string.settings_m3u_hint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("m3u_url_input")
                    )
                }
                item(key = "epg_url", contentType = "input") {
                    TvOutlinedField(
                        value = epgInput,
                        onValueChange = { epgInput = it },
                        label = "XMLTV EPG URL",
                        placeholder = stringResource(R.string.settings_epg_hint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("epg_url_input")
                    )
                }
                if (isSyncing || !syncStatusMessage.isNullOrBlank()) {
                    item(key = "m3u_feedback", contentType = "feedback") {
                        Text(
                            text = if (isSyncing) stringResource(R.string.settings_syncing) else syncStatusMessage.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSyncing) EpgProgressBlue else TextSecondary
                        )
                    }
                }
                item(key = "m3u_actions", contentType = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsActionChip(
                            title = stringResource(R.string.settings_sync_playlist),
                            selected = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sync_playlist_button"),
                            onClick = { if (!isSyncing) onSyncM3u(m3uInput, epgInput) }
                        )
                        SettingsActionChip(
                            title = stringResource(R.string.settings_reset_sample),
                            selected = false,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reset_sample_button_m3u"),
                            onClick = { if (!isSyncing) onResetToSample() }
                        )
                    }
                }
            }

            // Stream & Low-RAM Controls
            item(key = "quality_header", contentType = "subheader") {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_quality),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
            }
            item(key = "quality_row", contentType = "quality_selector") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StreamQuality.entries.forEach { quality ->
                        SettingsActionChip(
                            title = quality.label,
                            selected = quality == currentQuality,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectQuality(quality) }
                        )
                    }
                }
            }
            item(key = "ts_toggle", contentType = "toggle") {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_prefer_ts),
                    subtitle = stringResource(R.string.settings_prefer_ts_desc),
                    checked = preferTsLiveStream,
                    onCheckedChange = onTogglePreferTs,
                    testTag = "prefer_ts_switch"
                )
            }
            item(key = "rgb565_toggle", contentType = "toggle") {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_hardware_bitmaps),
                    subtitle = "Cuts channel logo memory by 50% on low-RAM TV boxes",
                    checked = lowRamRgb565,
                    onCheckedChange = onToggleLowRam,
                    testTag = "low_ram_switch"
                )
            }

            // Background Sync & Fire TV Safe APK Updates
            item(key = "updates_header", contentType = "subheader") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_updates_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
            }
            item(key = "updates_meta", contentType = "feedback") {
                val syncSummary = if (lastContentSyncMs > 0L) {
                    val fmt = SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(lastContentSyncMs))
                    val hashTag = if (contentVersionHash.isNotBlank()) " · #${contentVersionHash.take(8)}" else ""
                    "Auto-sync: every 6h (idle/connected) · Last: $fmt$hashTag"
                } else {
                    "Auto-sync: every 6h (connected, battery not low)"
                }
                val checkSummary = if (lastUpdateCheckMs > 0L) {
                    val fmt = SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault()).format(Date(lastUpdateCheckMs))
                    "App v$currentVersionName ($currentVersionCode) · Checked: $fmt"
                } else {
                    "App v$currentVersionName ($currentVersionCode) · Daily update check"
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = syncSummary, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                    Text(text = checkSummary, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                }
            }
            item(key = "update_manifest_input", contentType = "input") {
                TvOutlinedField(
                    value = manifestInput,
                    onValueChange = { manifestInput = it },
                    label = stringResource(R.string.settings_update_manifest_label),
                    placeholder = stringResource(R.string.settings_update_manifest_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_manifest_input")
                )
            }
            item(key = "update_actions", contentType = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsActionChip(
                        title = stringResource(R.string.settings_check_update),
                        selected = true,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("check_update_button"),
                        onClick = { onCheckUpdate(manifestInput) }
                    )
                    SettingsActionChip(
                        title = stringResource(R.string.settings_save_manifest),
                        selected = false,
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("save_manifest_button"),
                        onClick = { onSaveManifestUrl(manifestInput) }
                    )
                }
            }
            if (apkUpdateState !is ApkUpdateState.Idle) {
                item(key = "update_status_card", contentType = "update_status") {
                    ApkUpdateStatusCard(
                        state = apkUpdateState,
                        onDownload = onDownloadUpdate,
                        onInstall = onInstallUpdate
                    )
                }
            }
        }
    }
}

@Composable
private fun ApkUpdateStatusCard(
    state: ApkUpdateState,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PillSecondaryBg)
            .border(1.dp, CardBorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (state) {
            ApkUpdateState.Idle -> Unit
            ApkUpdateState.Checking -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = EpgProgressBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_update_checking),
                        style = MaterialTheme.typography.labelMedium,
                        color = EpgProgressBlue
                    )
                }
            }
            is ApkUpdateState.UpToDate -> {
                Text(
                    text = stringResource(R.string.settings_update_up_to_date),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF56D364)
                )
            }
            is ApkUpdateState.UpdateAvailable -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Update v${state.manifest.versionName} (${state.manifest.versionCode}) available",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.manifest.mandatory) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF6B4200))
                                .border(1.dp, Color(0xFFFFB020), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_update_mandatory),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFD580)
                            )
                        }
                    }
                }
                if (state.manifest.releaseNotes.isNotBlank()) {
                    Text(
                        text = state.manifest.releaseNotes,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
                SettingsActionChip(
                    title = stringResource(R.string.settings_download_update),
                    selected = true,
                    modifier = Modifier.testTag("download_update_button"),
                    onClick = onDownload
                )
            }
            is ApkUpdateState.Downloading -> {
                Text(
                    text = "Downloading v${state.manifest.versionName}: ${state.progressPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = EpgProgressBlue
                )
                LinearProgressIndicator(
                    progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = EpgProgressBlue,
                    trackColor = Color(0xFF222A38),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
            is ApkUpdateState.Verifying -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = EpgProgressBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_update_verifying),
                        style = MaterialTheme.typography.labelMedium,
                        color = EpgProgressBlue
                    )
                }
            }
            is ApkUpdateState.ReadyToInstall -> {
                Text(
                    text = stringResource(R.string.settings_update_ready),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF56D364)
                )
                SettingsActionChip(
                    title = stringResource(R.string.settings_install_update),
                    selected = true,
                    modifier = Modifier.testTag("install_update_button"),
                    onClick = onInstall
                )
            }
            is ApkUpdateState.Error -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFFF7B72)
                )
            }
        }
    }
}

@Composable
private fun AccountStatusBanner(
    profile: XtreamProfile,
    info: XtreamAccountInfo,
    onLogout: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (info.isActive) Color(0xFF102A20) else Color(0xFF33181A))
            .border(
                1.dp,
                if (info.isActive) Color(0xFF2EA043) else Color(0xFFDA3633),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${profile.label} · ${info.status}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = if (info.isActive) Color(0xFF56D364) else Color(0xFFFF7B72)
            )
            Text(
                text = "Expires: ${info.expiryFormatted} · Connections: ${info.activeConnections}/${info.maxConnections}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
        SettingsActionChip(
            title = stringResource(R.string.xtream_logout),
            selected = false,
            onClick = onLogout
        )
    }
}

@Composable
private fun SavedProfileRow(
    profile: XtreamProfile,
    isActive: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) Color(0xFF1B2738) else if (focused) CardSlateFocused else PillSecondaryBg)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onSelect)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isActive) "${profile.label} (Active)" else profile.label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            Text(
                text = "${profile.username} · Max ${profile.maxConnections} conn",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove profile", tint = TextSecondary)
        }
    }
}

@Composable
private fun SourceTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(120),
        label = "source_tab_scale"
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BrandCoralRed else PillSecondaryBg)
            .border(
                width = if (focused) 1.8.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PillSecondaryBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = TextMuted)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BrandCoralRed
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun TvOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextSecondary) },
        placeholder = { Text(placeholder, color = TextMuted) },
        singleLine = true,
        colors = tvTextFieldColors(),
        modifier = modifier
    )
}

@Composable
private fun tvTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = FocusBorderWhite,
    unfocusedBorderColor = CardBorderSubtle,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = EpgProgressBlue
)

@Composable
private fun SettingsActionChip(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(110),
        label = "settings_chip_scale"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) BrandCoralRed else PillSecondaryBg)
            .border(
                width = if (focused) 1.8.dp else 1.dp,
                color = if (focused) FocusBorderWhite else CardBorderSubtle,
                shape = RoundedCornerShape(8.dp)
            )
            .tvClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1
        )
    }
}
