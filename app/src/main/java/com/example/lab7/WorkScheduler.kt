package com.example.lab7

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WorkScheduler {

    private const val TAG = "WEATHER_WORKER"
    const val PERIODIC_WORK_NAME = "periodic_weather_check"
    private const val ONE_TIME_WORK_NAME = "one_time_weather_check"

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    fun schedulePeriodicWeatherCheck(context: Context) {
        val request = PeriodicWorkRequestBuilder<WeatherWorker>(
            15L,
            TimeUnit.MINUTES
        )
            .setConstraints(networkConstraints())
            .build()

        // KEEP gwarantuje, że ponowne wejście na ekran nie duplikuje zadania i nie resetuje odliczania
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        Log.d(TAG, "Zaplanowano unikalną pracę cykliczną (co 15 min, wymaga sieci)")
    }

    fun cancelPeriodicWeatherCheck(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(PERIODIC_WORK_NAME)
        Log.d(TAG, "Odwołano pracę cykliczną ($PERIODIC_WORK_NAME)")
    }

    fun enqueueOneTimeWeatherCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<WeatherWorker>()
            .setConstraints(networkConstraints())
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        Log.d(TAG, "Zlecono jednorazowe sprawdzenie pogody w tle")
    }
}