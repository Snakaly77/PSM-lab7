package com.example.lab7

import android.content.Context

data class LastWeatherSnapshot(
    val cityName: String,
    val temp: Double,
    val description: String,
    val iconCode: String
)

object CityPreferences {
    private const val PREFS_NAME = "weather_prefs"
    private const val KEY_LAST_CITY = "last_valid_city"
    private const val KEY_LOCATION_PERMISSION_ASKED = "location_permission_asked"
    private const val KEY_NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
    private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
    private const val KEY_LAST_WEATHER_CITY = "last_weather_city"
    private const val KEY_LAST_WEATHER_TEMP = "last_weather_temp"
    private const val KEY_LAST_WEATHER_DESC = "last_weather_desc"
    private const val KEY_LAST_WEATHER_ICON = "last_weather_icon"

    fun saveLastValidCity(context: Context, city: String) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CITY, city.trim())
            .apply()
    }

    fun getLastValidCity(context: Context, defaultCity: String = "Tarnów"): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CITY, defaultCity) ?: defaultCity
    }

    fun markLocationPermissionAsked(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCATION_PERMISSION_ASKED, true)
            .apply()
    }

    fun wasLocationPermissionAsked(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOCATION_PERMISSION_ASKED, false)
    }

    fun markNotificationPermissionAsked(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true)
            .apply()
    }

    fun wasNotificationPermissionAsked(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled)
            .apply()
    }

    fun isNotificationsEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATIONS_ENABLED, false)
    }

    fun saveLastWeatherSnapshot(context: Context, snapshot: LastWeatherSnapshot) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_WEATHER_CITY, snapshot.cityName)
            .putString(KEY_LAST_WEATHER_TEMP, snapshot.temp.toString())
            .putString(KEY_LAST_WEATHER_DESC, snapshot.description)
            .putString(KEY_LAST_WEATHER_ICON, snapshot.iconCode)
            .apply()
    }

    fun getLastWeatherSnapshot(context: Context): LastWeatherSnapshot? {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val city = prefs.getString(KEY_LAST_WEATHER_CITY, null) ?: return null
        val temp = prefs.getString(KEY_LAST_WEATHER_TEMP, null)?.toDoubleOrNull() ?: return null
        val desc = prefs.getString(KEY_LAST_WEATHER_DESC, "") ?: ""
        val icon = prefs.getString(KEY_LAST_WEATHER_ICON, "") ?: ""
        return LastWeatherSnapshot(
            cityName = city,
            temp = temp,
            description = desc,
            iconCode = icon
        )
    }
}