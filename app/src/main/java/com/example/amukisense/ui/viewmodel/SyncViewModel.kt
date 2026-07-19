package com.example.amukisense.ui.viewmodel

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.amukisense.data.remote.NetworkConstants
import com.example.amukisense.data.remote.RetrofitClient
import com.example.amukisense.data.remote.model.GeoEventRequest
import com.example.amukisense.data.remote.model.GeoEventResponse
import com.example.amukisense.data.repository.AudioRepository
import com.example.amukisense.data.repository.GpsRepository
import com.example.amukisense.data.repository.MediaRepository
import com.example.amukisense.data.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant

data class SyncCounts(
    val gpsGoogle: Int = 0,
    val gpsSensors: Int = 0,
    val photos: Int = 0,
    val videos: Int = 0,
    val audios: Int = 0
) {
    val total: Int get() = gpsGoogle + gpsSensors + photos + videos + audios
}

class SyncViewModel(
    private val gpsRepository: GpsRepository,
    private val mediaRepository: MediaRepository,
    private val audioRepository: AudioRepository,
    private val sessionManager: SessionManager
) : ViewModel() {

    // Contadores reactivos locales para la UI
    val counts = combine(
        gpsRepository.googlePoints,
        gpsRepository.sensorsPoints,
        mediaRepository.allMedia,
        audioRepository.allAudios
    ) { google, sensors, media, audios ->
        SyncCounts(
            gpsGoogle = google.size,
            gpsSensors = sensors.size,
            photos = media.count { it.type == "PHOTO" },
            videos = media.count { it.type == "VIDEO" },
            audios = audios.size
        )
    }.stateIn(
        scope        = viewModelScope,
        started      = SharingStarted.WhileSubscribed(5000),
        initialValue = SyncCounts()
    )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage = _syncMessage.asStateFlow()

    private val _syncProgress = MutableStateFlow(0f)
    val syncProgress = _syncProgress.asStateFlow()

    private val _cloudRecords = MutableStateFlow<List<GeoEventResponse>>(emptyList())
    val cloudRecords = _cloudRecords.asStateFlow()

    private val _isLoadingCloud = MutableStateFlow(false)
    val isLoadingCloud = _isLoadingCloud.asStateFlow()

    fun sync(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isSyncing.value = true
            _syncProgress.value = 0f
            _syncMessage.value = "Iniciando sincronización con Render..."
            try {
                val googlePoints  = gpsRepository.googlePoints.first()
                val sensorsPoints = gpsRepository.sensorsPoints.first()

                val deviceId   = sessionManager.getDeviceId()
                val userId     = sessionManager.userId.first()
                // ── CORRECCIÓN UUID: El servidor espera un UUID de 32/36 caracteres ──
                // Las cuentas de Google devuelven un ID de 21 caracteres que causa error 422.
                // Al enviar null, el servidor usará el usuario autenticado por el Token Bearer.
                val cleanUserId = if (userId != null && userId.length != 32 && userId.length != 36) {
                    null
                } else {
                    userId
                }
                val token      = sessionManager.accessToken.first()
                val authHeader = if (token != null) "Bearer $token" else null

                if (userId == null) {
                    _syncMessage.value = "Error: Sesión sin UUID. Cierra sesión e inicia sesión de nuevo."
                    _isSyncing.value   = false
                    onResult(false)
                    return@launch
                }

                val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
                // ── FORMATO ISO 8601 CON MILISEGUNDOS (API 24+) ──
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
                sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                
                var successCount = 0
                val totalToSync  = googlePoints.size + sensorsPoints.size

                if (totalToSync == 0) {
                    _syncMessage.value  = "No hay datos de hardware pendientes"
                    _isSyncing.value    = false
                    _syncProgress.value = 1f
                    onResult(true)
                    return@launch
                }

                var currentItem = 0
                var lastErrorMessage: String? = null

                // ── Bucle 1: Subida de coordenadas Fused Location Provider ──
                googlePoints.forEach { point ->
                    if (point.latitude != null && point.longitude != null && point.latitude != 0.0) {
                        val request = GeoEventRequest(
                            userId      = cleanUserId,
                            latitude    = point.latitude,
                            longitude   = point.longitude,
                            altitude    = null,
                            accuracy    = point.accuracy?.toDouble() ?: 0.0,
                            speed       = point.speed?.toDouble() ?: 0.0,
                            heading     = point.bearing?.toDouble() ?: 0.0,
                            eventType   = "gps_google",
                            deviceId    = deviceId,
                            appVersion  = "1.0.0",
                            deviceModel = deviceModel,
                            recordedAt  = sdf.format(java.util.Date(point.timestamp))
                        )
                        val response = RetrofitClient.apiService.createGeoEventORM(
                            NetworkConstants.PROJECT_SLUG, authHeader, request
                        )
                        if (response.isSuccessful) {
                            successCount++
                        } else {
                            val rawError = response.errorBody()?.string() ?: "Sin detalle"
                            lastErrorMessage = "Error ${response.code()}: ${rawError.take(200)}"
                            android.util.Log.e("SyncError", "Detalle: $rawError")
                        }
                    }
                    currentItem++
                    _syncProgress.value = currentItem.toFloat() / totalToSync
                }

                // ── Bucle 2: Subida de coordenadas de Sensores Puros ──
                sensorsPoints.forEach { point ->
                    if (point.latitude != null && point.longitude != null && point.latitude != 0.0) {
                        val request = GeoEventRequest(
                            userId      = cleanUserId,
                            latitude    = point.latitude,
                            longitude   = point.longitude,
                            altitude    = point.altitude ?: 0.0,
                            accuracy    = 0.0,
                            speed       = 0.0,
                            heading     = 0.0,
                            eventType   = "gps_sensors",
                            deviceId    = deviceId,
                            appVersion  = "1.0.0",
                            deviceModel = deviceModel,
                            recordedAt  = sdf.format(java.util.Date(point.timestamp))
                        )
                        val response = RetrofitClient.apiService.createGeoEventORM(
                            NetworkConstants.PROJECT_SLUG, authHeader, request
                        )
                        if (response.isSuccessful) {
                            successCount++
                        } else {
                            val rawError = response.errorBody()?.string() ?: "Sin detalle"
                            lastErrorMessage = "Error ${response.code()}: ${rawError.take(200)}"
                            android.util.Log.e("SyncError", "Detalle: $rawError")
                        }
                    }
                    currentItem++
                    _syncProgress.value = currentItem.toFloat() / totalToSync
                }

                if (successCount > 0) {
                    gpsRepository.clearAll() // Borrado local defensivo de Room
                    _syncMessage.value = "Sincronizados $successCount registros con éxito"
                    refreshCloudData()    // Dispara actualización remota inmediata
                } else {
                    _syncMessage.value = lastErrorMessage ?: "Error al sincronizar con el servidor"
                }
                onResult(successCount > 0)
            } catch (e: Exception) {
                _syncMessage.value = "Error: ${e.localizedMessage}"
                onResult(false)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    // ── PARTE 3: Descargar y verificar los datos de la nube ──
    fun refreshCloudData() {
        viewModelScope.launch {
            _isLoadingCloud.value = true
            try {
                // CORRECCIÓN SECCIÓN 20: Usamos el UUID real en lugar de currentUsername
                val userId     = sessionManager.userId.first()
                val token      = sessionManager.accessToken.first()
                val authHeader = if (token != null) "Bearer $token" else null

                if (userId != null) {
                    val response = RetrofitClient.apiService.listGeoEventsORM(
                        projectSlug = NetworkConstants.PROJECT_SLUG,
                        token       = authHeader,
                        userId      = userId,
                        limit       = 10
                    )
                    if (response.isSuccessful) {
                        _cloudRecords.value = response.body() ?: emptyList()
                    }
                }
            } catch (e: Exception) {
                _syncMessage.value = "Fallo al consultar nube: ${e.localizedMessage}"
            } finally {
                _isLoadingCloud.value = false
            }
        }
    }

    class Factory(
        private val gpsRepository: GpsRepository,
        private val mediaRepository: MediaRepository,
        private val audioRepository: AudioRepository,
        private val sessionManager: SessionManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SyncViewModel(gpsRepository, mediaRepository, audioRepository, sessionManager) as T
    }
}