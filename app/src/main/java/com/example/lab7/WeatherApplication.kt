package com.example.lab7

import android.app.Application

class WeatherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createWeatherChannel(this)
    }
}