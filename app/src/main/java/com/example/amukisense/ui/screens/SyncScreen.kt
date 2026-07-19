package com.example.amukisense.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.amukisense.AmukiSenseApp
import com.example.amukisense.data.remote.model.GeoEventResponse
import com.example.amukisense.ui.viewmodel.SyncViewModel

@Composable
fun SyncScreen() {
    val context = LocalContext.current
    val app     = context.applicationContext as AmukiSenseApp
    val vm: SyncViewModel = viewModel(
        factory = SyncViewModel.Factory(
            app.gpsRepository,
            app.mediaRepository,
            app.audioRepository,
            app.sessionManager
        )
    )

    val counts         by vm.counts.collectAsStateWithLifecycle()
    val isSyncing      by vm.isSyncing.collectAsStateWithLifecycle()
    val syncMessage    by vm.syncMessage.collectAsStateWithLifecycle()
    val syncProgress   by vm.syncProgress.collectAsStateWithLifecycle()
    val cloudRecords   by vm.cloudRecords.collectAsStateWithLifecycle()
    val isLoadingCloud by vm.isLoadingCloud.collectAsStateWithLifecycle()

    // Carga inicial automatizada de lo que ya está en el servidor
    LaunchedEffect(Unit) {
        vm.refreshCloudData()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text("Centro de Sincronización", style = MaterialTheme.typography.headlineSmall)

        // ── Tarjeta de Inventario Local ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Datos Almacenados Localmente (Room)", style = MaterialTheme.typography.titleSmall)
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text("• Puntos Fused Location (Google): ${counts.gpsGoogle}")
                Text("• Puntos de Sensores Crudos: ${counts.gpsSensors}")
                Text("• Archivos Multimedia (Cámara): ${counts.photos + counts.videos}")
                Text("• Grabaciones de Audio (Micrófono): ${counts.audios}")
            }
        }

        // ── Botón de Acción Sync Asíncrono ──
        Button(
            onClick = {
                vm.sync { success ->
                    if (success) {
                        Toast.makeText(context, "Sincronización finalizada con éxito", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            enabled  = !isSyncing,
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Icon(Icons.Default.CloudUpload, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isSyncing) "Subiendo registros..." else "Sincronizar ahora")
        }

        // ── Barra de Progreso Incremental ──
        if (isSyncing) {
            LinearProgressIndicator(
                progress = { syncProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ── Consola de Mensajes del Estado del Servidor ──
        if (syncMessage != null) {
            Text(
                text  = syncMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = if (syncMessage!!.contains("Error")) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ── PARTE 3: Sección de Datos Reales en la Nube ──
        Row(
            modifier            = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment   = Alignment.CenterVertically
        ) {
            Text("Datos en la nube (PostgreSQL)", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { vm.refreshCloudData() }, enabled = !isLoadingCloud) {
                Text("Actualizar")
            }
        }

        if (isLoadingCloud) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (cloudRecords.isEmpty() && !isLoadingCloud) {
            Text(
                text  = "No hay datos registrados en el servidor para este usuario.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            cloudRecords.forEach { record ->
                CloudRecordCard(record)
            }
        }
    }
}

@Composable
private fun CloudRecordCard(record: GeoEventResponse) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
        )
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("ID Registro: ${record.id} • ${record.eventType ?: "GPS"}", style = MaterialTheme.typography.titleSmall)
                Text("Coordenadas: ${record.latitude}, ${record.longitude}", style = MaterialTheme.typography.bodyMedium)
                Text("Fecha Server: ${record.recordedAt}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        }
    }
}