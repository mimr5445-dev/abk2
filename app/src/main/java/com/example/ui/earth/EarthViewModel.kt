package com.example.ui.earth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gltf.GltfLoader
import com.example.gltf.GltfModel
import com.example.gltf.ModelDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface EarthUiState {
    object Loading : EarthUiState
    data class Ready(val model: GltfModel) : EarthUiState
    data class Error(val message: String) : EarthUiState
}

class EarthViewModel : ViewModel() {

    private val _state = MutableStateFlow<EarthUiState>(EarthUiState.Loading)
    val state = _state.asStateFlow()

    private var started = false

    fun load(context: Context) {
        if (started) return
        started = true
        _state.value = EarthUiState.Loading
        viewModelScope.launch {
            val result = runCatching {
                val file = withContext(Dispatchers.IO) {
                    ModelDownloader.fetch(context.applicationContext, "earth.glb")
                }
                withContext(Dispatchers.Default) { GltfLoader.load(file) }
            }
            _state.value = result.fold(
                onSuccess = { EarthUiState.Ready(it) },
                onFailure = { EarthUiState.Error(it.message ?: "download failed") }
            )
        }
    }

    fun retry(context: Context) {
        started = false
        load(context)
    }
}
