package com.example.lab7

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object NotificationHelper {

    private const val TAG = "WEATHER_NOTIFY"

    const val CHANNEL_ID = "weather_updates"
    const val CHANNEL_NAME = "Zmiany pogody"
    private const val CHANNEL_DESCRIPTION =
        "Powiadomienia o zauważalnych zmianach pogody dla monitorowanego miejsca."

    const val WEATHER_NOTIFICATION_ID = 1001

    fun createWeatherChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESCRIPTION
            }
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
            Log.d(TAG, "Utworzono/zweryfikowano kanał powiadomień: $CHANNEL_NAME ($CHANNEL_ID)")
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isChannelEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = manager.getNotificationChannel(CHANNEL_ID) ?: return true
            return channel.importance != NotificationManager.IMPORTANCE_NONE
        }
        return true
    }

    fun canPostNotifications(context: Context): Boolean {
        val managerCompat = NotificationManagerCompat.from(context)
        return hasNotificationPermission(context) &&
                managerCompat.areNotificationsEnabled() &&
                isChannelEnabled(context)
    }

    fun sendWeatherNotification(
        context: Context,
        title: String,
        message: String,
        notificationId: Int = WEATHER_NOTIFICATION_ID
    ): Boolean {
        val appContext = context.applicationContext
        createWeatherChannel(appContext)

        if (!canPostNotifications(appContext)) {
            Log.w(TAG, "Pominięto wysyłkę — powiadomienia lub kanał są wyłączone")
            return false
        }

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                false
            } else {
                NotificationManagerCompat.from(appContext).notify(notificationId, notification)
                Log.d(TAG, "Wysłano powiadomienie: $title — $message")
                true
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Brak uprawnień do wysłania powiadomienia", e)
            false
        }
    }
}