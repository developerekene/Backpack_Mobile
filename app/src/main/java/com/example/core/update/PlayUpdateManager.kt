package com.example.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayUpdateUiState(
    val updateAvailable: Boolean = false,
    val availableVersionCode: Int? = null,
    val isDownloading: Boolean = false,
    val isDownloadedReadyToInstall: Boolean = false,
    val isDismissed: Boolean = false
)

/**
 * Checks Google Play Store for newer published releases using Play Core In-App Updates
 * (Flexible flow) and surfaces a non-intrusive notification banner to users.
 * Safely no-ops on debug/emulator builds not installed via Play Store.
 */
class PlayUpdateManager(private val context: Context) {

    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context)
    private var cachedUpdateInfo: AppUpdateInfo? = null

    private val _state = MutableStateFlow(PlayUpdateUiState())
    val state: StateFlow<PlayUpdateUiState> = _state.asStateFlow()

    private val installListener = InstallStateUpdatedListener { installState ->
        when (installState.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                _state.value = _state.value.copy(isDownloading = true, isDismissed = false)
            }
            InstallStatus.DOWNLOADED -> {
                _state.value = _state.value.copy(
                    updateAvailable = true,
                    isDownloading = false,
                    isDownloadedReadyToInstall = true,
                    isDismissed = false
                )
            }
            InstallStatus.INSTALLED, InstallStatus.CANCELED, InstallStatus.FAILED -> {
                _state.value = _state.value.copy(isDownloading = false)
            }
            else -> Unit
        }
    }

    init {
        runCatching { appUpdateManager.registerListener(installListener) }
    }

    fun checkForUpdates() {
        runCatching {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                cachedUpdateInfo = info
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    _state.value = _state.value.copy(
                        updateAvailable = true,
                        availableVersionCode = info.availableVersionCode(),
                        isDownloading = false,
                        isDownloadedReadyToInstall = true
                    )
                } else if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    (info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) || info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE))
                ) {
                    _state.value = _state.value.copy(
                        updateAvailable = true,
                        availableVersionCode = info.availableVersionCode(),
                        isDownloadedReadyToInstall = false
                    )
                }
            }.addOnFailureListener {
                // Expected on non-Play Store / emulator / sideloaded installs — stay silent.
            }
        }
    }

    fun startUpdate(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val info = cachedUpdateInfo
        if (info == null) {
            openPlayStoreListing()
            return
        }
        val updateType = when {
            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            else -> null
        }
        if (updateType == null) {
            openPlayStoreListing()
            return
        }
        runCatching {
            appUpdateManager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.defaultOptions(updateType)
            )
        }.onFailure {
            openPlayStoreListing()
        }
    }

    fun completeUpdate() {
        runCatching { appUpdateManager.completeUpdate() }
    }

    fun dismissBanner() {
        _state.value = _state.value.copy(isDismissed = true)
    }

    fun unregister() {
        runCatching { appUpdateManager.unregisterListener(installListener) }
    }

    private fun openPlayStoreListing() {
        val pkg = context.packageName
        runCatching {
            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(marketIntent)
        }.onFailure {
            runCatching {
                val webIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webIntent)
            }
        }
    }
}

@Composable
fun PlayUpdateNotificationBanner(
    state: PlayUpdateUiState,
    onStartUpdate: () -> Unit,
    onCompleteUpdate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = !state.isDismissed && (state.updateAvailable || state.isDownloadedReadyToInstall)
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            color = if (state.isDownloadedReadyToInstall) BackpackStatusGreen else BackpackPrimaryBlue,
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("play_update_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = "Update available",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            state.isDownloadedReadyToInstall -> "Update Ready to Install"
                            state.isDownloading -> "Downloading Backpack Update..."
                            else -> "New Backpack Update Available"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = when {
                            state.isDownloadedReadyToInstall -> "Restart Backpack to apply the latest version."
                            state.isDownloading -> "Downloading from Google Play Store."
                            else -> "A newer version is live on Google Play Store."
                        },
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 11.sp
                    )
                }
                if (!state.isDownloading) {
                    TextButton(
                        onClick = {
                            if (state.isDownloadedReadyToInstall) onCompleteUpdate() else onStartUpdate()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("play_update_action_btn")
                    ) {
                        Text(
                            text = if (state.isDownloadedReadyToInstall) "Restart" else "Update",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("play_update_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss update notice",
                        tint = Color.White
                    )
                }
            }
        }
    }
}
