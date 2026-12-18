package com.example.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.update.ReleaseUpdate
import com.example.update.UpdateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdatesUiState {
    data object Idle : UpdatesUiState
    data object Checking : UpdatesUiState
    data class UpToDate(val versionName: String) : UpdatesUiState
    data class Available(
        val update: ReleaseUpdate,
        val viaPatch: Boolean,
        val downloadSize: Long
    ) : UpdatesUiState

    data class Downloading(
        val update: ReleaseUpdate,
        val viaPatch: Boolean,
        val bytes: Long,
        val total: Long
    ) : UpdatesUiState

    data class ReadyToInstall(val update: ReleaseUpdate, val usedPatch: Boolean) : UpdatesUiState
    data class Installing(val update: ReleaseUpdate) : UpdatesUiState
    data class Error(val message: String) : UpdatesUiState
}

class UpdatesViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = UpdateManager(application)

    private val _state = MutableStateFlow<UpdatesUiState>(UpdatesUiState.Idle)
    val state: StateFlow<UpdatesUiState> = _state.asStateFlow()

    var readyApk: File? = null
        private set

    val currentVersionName: String get() = manager.currentVersionName

    init {
        // فحص تلقائي عند فتح تبويب التحديثات
        check()
    }

    fun check() {
        if (_state.value is UpdatesUiState.Checking) return
        viewModelScope.launch {
            _state.value = UpdatesUiState.Checking
            val result = runCatching { manager.checkForUpdate() }
            _state.value = result.fold(
                onSuccess = { update ->
                    if (update == null) {
                        UpdatesUiState.UpToDate(manager.currentVersionName)
                    } else {
                        val viaPatch = manager.isPatchApplicable(update)
                        UpdatesUiState.Available(
                            update = update,
                            viaPatch = viaPatch,
                            downloadSize = if (viaPatch) (update.patchSize ?: update.apkSize) else update.apkSize
                        )
                    }
                },
                onFailure = { UpdatesUiState.Error(it.message ?: "error") }
            )
        }
    }

    fun download() {
        val current = _state.value as? UpdatesUiState.Available ?: return
        viewModelScope.launch {
            _state.value = UpdatesUiState.Downloading(current.update, current.viaPatch, 0L, current.downloadSize)
            val result = runCatching {
                manager.downloadUpdate(current.update, current.viaPatch) { bytes, total ->
                    _state.value = UpdatesUiState.Downloading(
                        current.update, current.viaPatch, bytes, if (total > 0) total else current.downloadSize
                    )
                }
            }
            _state.value = result.fold(
                onSuccess = { apk ->
                    readyApk = apk
                    UpdatesUiState.ReadyToInstall(current.update, current.viaPatch)
                },
                onFailure = { UpdatesUiState.Error(it.message ?: "error") }
            )
        }
    }

    fun install() {
        val current = _state.value as? UpdatesUiState.ReadyToInstall ?: return
        val apk = readyApk ?: return
        val result = runCatching {
            try {
                manager.install(apk)
            } catch (e: Exception) {
                manager.installWithSystemDialog(apk)
            }
        }
        if (result.isSuccess) {
            _state.value = UpdatesUiState.Installing(current.update)
        } else {
            _state.value = UpdatesUiState.Error(result.exceptionOrNull()?.message ?: "error")
        }
    }

    /** Fallback path: open the system installer dialog directly. */
    fun installManually() {
        val apk = readyApk ?: return
        runCatching { manager.installWithSystemDialog(apk) }.onFailure {
            _state.value = UpdatesUiState.Error(it.message ?: "error")
        }
    }
}

@Composable
fun UpdatesScreen(viewModel: UpdatesViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.updates_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.updates_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.updates_current_version),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = viewModel.currentVersionName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        when (val s = state) {
            is UpdatesUiState.Idle -> {
                Button(
                    onClick = viewModel::check,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.updates_check))
                }
            }

            is UpdatesUiState.Checking -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.updates_checking))
                }
            }

            is UpdatesUiState.UpToDate -> {
                Text(
                    text = stringResource(R.string.updates_uptodate, s.versionName),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
                OutlinedButton(onClick = viewModel::check, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.updates_check))
                }
            }

            is UpdatesUiState.Available -> {
                UpdateAvailableCard(s, onDownload = viewModel::download)
            }

            is UpdatesUiState.Downloading -> {
                DownloadingCard(s)
            }

            is UpdatesUiState.ReadyToInstall -> {
                ReadyCard(s, onInstall = viewModel::install, onManualInstall = viewModel::installManually)
            }

            is UpdatesUiState.Installing -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.updates_installing))
                }
                OutlinedButton(onClick = viewModel::installManually, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.updates_no_dialog))
                }
            }

            is UpdatesUiState.Error -> {
                Text(
                    text = stringResource(R.string.updates_error_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = s.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = viewModel::check, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.updates_retry))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.updates_signature_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UpdateAvailableCard(state: UpdatesUiState.Available, onDownload: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.NewReleases,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(
                        R.string.updates_available_version,
                        state.update.versionName,
                        state.update.versionCode
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            val badgeRes = if (state.viaPatch) R.string.updates_patch_badge else R.string.updates_full_badge
            Text(
                text = stringResource(badgeRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.updates_size_label, formatBytes(state.downloadSize)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.updates_download))
            }
        }
    }
}

@Composable
private fun DownloadingCard(state: UpdatesUiState.Downloading) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.updates_downloading),
                style = MaterialTheme.typography.titleMedium
            )
            val total = state.total
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { (state.bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${formatBytes(state.bytes)} / ${formatBytes(total)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ReadyCard(
    state: UpdatesUiState.ReadyToInstall,
    onInstall: () -> Unit,
    onManualInstall: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.updates_ready),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (state.usedPatch) {
                    stringResource(R.string.updates_patch_applied)
                } else {
                    stringResource(R.string.updates_full_downloaded)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.updates_install))
            }
            OutlinedButton(onClick = onManualInstall, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.updates_manual_install))
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "?"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
