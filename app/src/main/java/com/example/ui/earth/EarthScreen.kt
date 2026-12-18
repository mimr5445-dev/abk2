package com.example.ui.earth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R

@Composable
fun EarthScreen(viewModel: EarthViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()

    // Filament's native engine can hard-crash inside GPU emulators (SwiftShader)
    // where no try/catch can help — skip it there and use the stable renderer.
    val isEmulator = remember {
        val hw = android.os.Build.HARDWARE
        val fp = android.os.Build.FINGERPRINT
        val model = android.os.Build.MODEL
        val product = android.os.Build.PRODUCT
        hw.contains("ranchu") || hw.contains("goldfish") || hw.contains("vbox86") ||
            fp.startsWith("generic") || fp.contains("emulator") ||
            model.contains("Emulator") || product.contains("sdk_gphone") || product == "google_sdk"
    }

    val filamentView = remember { if (isEmulator) null else FilamentEarthView(context) }
    val fallbackView = remember { EarthView(context) }
    var usingFallback by remember { mutableStateOf(isEmulator) }
    var engineDetail by remember { mutableStateOf(if (isEmulator) "emulator: stable renderer" else null) }

    LaunchedEffect(Unit) {
        filamentView?.let { fv ->
            fv.onStatus = { msg ->
                if (msg == "model-error") viewModel.fail("model")
            }
            if (!fv.engineOk) {
                // Filament could not start on this device — use the stable GLES
                // fallback renderer so the globe always shows.
                engineDetail = fv.lastError
                usingFallback = true
            }
        }
        viewModel.load(context)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (usingFallback || filamentView == null) {
            AndroidView(factory = { fallbackView }, modifier = Modifier.fillMaxSize())
        } else {
            AndroidView(factory = { filamentView }, modifier = Modifier.fillMaxSize())
        }

        LaunchedEffect(state) {
            (state as? EarthUiState.Ready)?.let { s ->
                val fv = filamentView
                if (usingFallback || fv == null) fallbackView.loadModel(s.modelFile)
                else fv.loadModel(s.modelFile)
            }
        }

        when (val s = state) {
            is EarthUiState.Loading -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                        Text(
                            text = stringResource(R.string.earth_loading),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            is EarthUiState.Error -> {
                val message = when {
                    s.message == "\u0000engine" -> stringResource(R.string.earth_engine_error)
                    s.message == "model" -> stringResource(R.string.earth_error)
                    else -> s.message
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        engineDetail?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = { viewModel.retry(context) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.earth_retry),
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }

            is EarthUiState.Ready -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (usingFallback) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.earth_fallback),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                engineDetail?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)) {
                            Text(
                                text = stringResource(R.string.earth_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
