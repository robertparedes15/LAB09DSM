package com.example.amukisense.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FcmService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        // Si el mensaje entrante contiene un payload de notificación, lo renderizamos
        remoteMessage.notification?.let {
            showNotification(it.title ?: "AmukiSense", it.body ?: "")
        }
    }

    private fun showNotification(title: String, message: String) {
        val channelId = "fcm_default_channel"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Android 8.0+ exige obligatoriamente un canal de notificaciones con importancia
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Notificaciones FCM",
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(channel)
        }

        // Construcción visual de la tarjeta de la notificación
        val notificationBuilder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // Ícono por defecto
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true) // Se borra al hacerle clic
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        // Usamos la estampa de tiempo actual para que las alertas no se pisen entre sí
        notificationManager.notify(System.currentTimeMillis().toInt(), notificationBuilder.build())
    }
}