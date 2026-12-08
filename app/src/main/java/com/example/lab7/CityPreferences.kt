package com.example.lab7

import android.content.Context

object CityPreferences {
    private const val PREFS_NAME = "weather_prefs"
    private const val KEY_LAST_CITY = "last_valid_city"

    fun saveLastValidCity(context: Context, city: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CITY, city.trim())
            .apply()
    }

    fun getLastValidCity(context: Context, defaultCity: String = "Tarnów"): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CITY, defaultCity) ?: defaultCity
    }
}