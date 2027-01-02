package com.example.qwenchat.ui

import android.app.Application
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.qwenchat.device.DeviceResources
import com.example.qwenchat.device.FitResult
import com.example.qwenchat.device.fitsDevice
import com.example.qwenchat.download.HfModelFile
import com.example.qwenchat.download.HuggingFaceClient
import com.example.qwenchat.download.ModelDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Lists Hugging Face models that fit this device and downloads the chosen one. */
class ModelPickerViewModel(application: Application) : AndroidViewModel(application) {

    data class Entry(val file: HfModelFile, val fit: FitResult)

    sealed class ListState {
        data object Loading : ListState()
        data class Loaded(val entries: List<Entry>) : ListState()
        /** [offline] is true when the network could not be reached. */
        data class Failed(val message: String, val offline: Boolean) : ListState()
    }

    data class Download(val file: HfModelFile, val fraction: Float)

    private val _resources = MutableStateFlow(DeviceResources.from(application))
    val resources: StateFlow<DeviceResources> = _resources.asStateFlow()

    private val _listState = MutableStateFlow<ListState>(ListState.Loading)
    val listState: StateFlow<ListState> = _listState.asStateFlow()

    private val _showHidden = MutableStateFlow(false)
    val showHidden: StateFlow<Boolean> = _showHidden.asStateFlow()

    private val _download = MutableStateFlow<Download?>(null)
    val download: StateFlow<Download?> = _download.asStateFlow()

    private val _downloadError = MutableStateFlow<String?>(null)
    val downloadError: StateFlow<String?> = _downloadError.asStateFlow()

    /** Set once a download finishes; the screen hands it to chat. */
    private val _finishedFile = MutableStateFlow<File?>(null)
    val finishedFile: StateFlow<File?> = _finishedFile.asStateFlow()

    private val modelsDir = File(application.filesDir, "models")

    init {
        refresh()
    }

    fun setShowHidden(show: Boolean) {
        _showHidden.value = show
    }

    fun refresh() {
        _listState.value = ListState.Loading
        viewModelScope.launch {
            val res = DeviceResources.from(getApplication())
            _resources.value = res
            _listState.value = try {
                val files = HuggingFaceClient.listGgufFiles()
                ListState.Loaded(files.map { Entry(it, fitsDevice(it.sizeBytes, res)) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Model list unavailable", e)
                ListState.Failed("Could not reach Hugging Face. Check your connection.", offline = true)
            } catch (e: Exception) {
                Log.e(TAG, "Model list failed", e)
                ListState.Failed("Could not load the model list: ${e.message}", offline = false)
            }
        }
    }

    fun download(file: HfModelFile) {
        if (_download.value != null) return
        _downloadError.value = null
        _download.value = Download(file, 0f)
        viewModelScope.launch {
            try {
                val result = ModelDownloader.download(
                    destDir = modelsDir,
                    url = file.downloadUrl,
                    fileName = file.fileName,
                    expectedSha256 = file.sha256,
                ) { progress ->
                    _download.update { it?.copy(fraction = progress.fraction) }
                }
                _finishedFile.value = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Download failed", e)
                _downloadError.value = if (e is IOException) {
                    "Download failed (check your connection): ${e.message}"
                } else {
                    "Download failed: ${e.message}"
                }
            } finally {
                _download.value = null
            }
        }
    }

    fun consumeFinishedFile() {
        _finishedFile.value = null
    }

    private companion object {
        const val TAG = "ModelPicker"
    }
}

private fun formatBytes(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024 * 1024)
    return if (gb >= 1) "%.1f GB".format(gb) else "%d MB".format(bytes / (1024 * 1024))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerScreen(
    onModelReady: (File) -> Unit,
    onBack: () -> Unit,
    viewModel: ModelPickerViewModel = viewModel(),
) {
    val resources by viewModel.resources.collectAsState()
    val listState by viewModel.listState.collectAsState()
    val showHidden by viewModel.showHidden.collectAsState()
    val download by viewModel.download.collectAsState()
    val downloadError by viewModel.downloadError.collectAsState()
    val finishedFile by viewModel.finishedFile.collectAsState()

    LaunchedEffect(finishedFile) {
        finishedFile?.let {
            viewModel.consumeFinishedFile()
            onModelReady(it)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Download a Model") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "RAM ${formatBytes(resources.totalRamBytes)} · " +
                    "Free storage ${formatBytes(resources.freeStorageBytes)} · " +
                    "${resources.cpuCores} CPU cores",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show models that don't fit", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showHidden, onCheckedChange = viewModel::setShowHidden)
            }

            download?.let {
                Text("Downloading ${it.file.fileName}", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { it.fraction }, modifier = Modifier.fillMaxWidth())
                Text("${(it.fraction * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            }

            downloadError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            when (val state = listState) {
                is ModelPickerViewModel.ListState.Loading -> {
                    Spacer(Modifier.height(24.dp))
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                }

                is ModelPickerViewModel.ListState.Failed -> {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        if (state.offline) "Offline" else "Error",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = viewModel::refresh,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Retry")
                    }
                }

                is ModelPickerViewModel.ListState.Loaded -> {
                    val visible = state.entries.filter { showHidden || it.fit.fits }
                    if (visible.isEmpty()) {
                        Text(
                            "No models fit this device.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visible, key = { it.file.repo + "/" + it.file.path }) { entry ->
                            ModelEntryCard(
                                entry = entry,
                                downloadEnabled = download == null,
                                onDownload = { viewModel.download(entry.file) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelEntryCard(
    entry: ModelPickerViewModel.Entry,
    downloadEnabled: Boolean,
    onDownload: () -> Unit,
) {
    val fits = entry.fit.fits
    Card(modifier = Modifier.fillMaxWidth().alpha(if (fits) 1f else 0.5f)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.file.fileName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${entry.file.repo} · ${formatBytes(entry.file.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                entry.fit.reason?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Button(onClick = onDownload, enabled = fits && downloadEnabled) {
                Text("Download")
            }
        }
    }
}
