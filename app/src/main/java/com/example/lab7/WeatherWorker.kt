package com.example.lab7

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

class WeatherWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "WEATHER_WORKER"
        private const val TEMP_CHANGE_THRESHOLD = 2.0
    }

    override suspend fun doWork(): Result {
        if (!CityPreferences.isNotificationsEnabled(applicationContext)) {
            Log.d(TAG, "Powiadomienia są wyłączone — pomijam zadanie")
            return Result.success()
        }

        val apiKey = BuildConfig.OPENWEATHER_API_KEY
        if (apiKey.isBlank()) {
            Log.e(TAG, "Brak klucza API w local.properties")
            return Result.failure()
        }

        val lang = Locale.getDefault().language.ifBlank { "pl" }

        return try {
            val dto = when (val location = LocationHelper.fetchCurrentLocation(applicationContext)) {
                is LocationResult.Success -> {
                    Log.d(TAG, "Pobieranie w tle dla współrzędnych: ${location.lat}, ${location.lon}")
                    RetrofitClient.service.getCurrentWeatherByCoords(
                        lat = location.lat,
                        lon = location.lon,
                        apiKey = apiKey,
                        lang = lang
                    )
                }
                else -> {
                    val lastCity = CityPreferences.getLastValidCity(applicationContext)
                    Log.d(TAG, "Brak lokalizacji w tle ($location) — pobieram dla miasta: $lastCity")
                    RetrofitClient.service.getCurrentWeather(
                        city = lastCity,
                        apiKey = apiKey,
                        lang = lang
                    )
                }
            }

            val resolvedName = dto.name.ifBlank { CityPreferences.getLastValidCity(applicationContext) }
            val current = LastWeatherSnapshot(
                cityName = resolvedName,
                temp = dto.main.temp,
                description = dto.weather.firstOrNull()?.description ?: "",
                iconCode = dto.weather.firstOrNull()?.icon ?: ""
            )

            CityPreferences.saveLastValidCity(applicationContext, resolvedName)

            val previous = CityPreferences.getLastWeatherSnapshot(applicationContext)
            if (previous == null) {
                CityPreferences.saveLastWeatherSnapshot(applicationContext, current)
                Log.d(TAG, "Zapisano pierwszy punkt odniesienia: $current (bez powiadomienia)")
                return Result.success()
            }

            val changeDescription = describeNoticeableChange(previous, current)
            if (changeDescription != null) {
                CityPreferences.saveLastWeatherSnapshot(applicationContext, current)
                Log.d(TAG, "Wykryto zauważalną zmianę: $changeDescription")
                NotificationHelper.sendWeatherNotification(
                    context = applicationContext,
                    title = "Zmiana pogody: ${current.cityName}",
                    message = changeDescription
                )
            } else {
                Log.d(
                    TAG,
                    "Brak zauważalnej zmiany (baza: ${previous.cityName} ${previous.temp}°C ${previous.description} | " +
                            "teraz: ${current.cityName} ${current.temp}°C ${current.description})"
                )
            }

            Result.success()
        } catch (e: IOException) {
            Log.w(TAG, "Błąd sieci — zwracam Result.retry()", e)
            Result.retry()
        } catch (e: HttpException) {
            Log.e(TAG, "Błąd HTTP ${e.code()}", e)
            if (e.code() == 429 || e.code() >= 500) {
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (e: SerializationException) {
            Log.e(TAG, "Błąd parsowania odpowiedzi JSON", e)
            Result.failure()
        } catch (e: Exception) {
            Log.e(TAG, "Nieoczekiwany błąd w zadaniu w tle", e)
            Result.failure()
        }
    }

    private fun describeNoticeableChange(
        previous: LastWeatherSnapshot,
        current: LastWeatherSnapshot
    ): String? {
        val locale = Locale.getDefault()
        val prevTemp = String.format(locale, "%.1f", previous.temp)
        val currTemp = String.format(locale, "%.1f", current.temp)

        val cityChanged = !previous.cityName.equals(current.cityName, ignoreCase = true)
        if (cityChanged) {
            val desc = current.description.replaceFirstChar { it.uppercase() }
            return "Nowe miejsce: ${previous.cityName} → ${current.cityName}. Teraz $currTemp°C ($desc)."
        }

        val tempChanged = abs(current.temp - previous.temp) >= TEMP_CHANGE_THRESHOLD
        val iconCategoryChanged =
            previous.iconCode.isNotBlank() &&
                    current.iconCode.isNotBlank() &&
                    previous.iconCode.take(2) != current.iconCode.take(2)
        val descChanged =
            (previous.iconCode.isBlank() || current.iconCode.isBlank()) &&
                    !previous.description.equals(current.description, ignoreCase = true)

        val parts = buildList {
            if (tempChanged) {
                add("Z $prevTemp°C na $currTemp°C")
            }
            if (iconCategoryChanged || descChanged) {
                val currDesc = current.description.ifBlank { "inne warunki" }
                add("Warunki: $currDesc ($currTemp°C)")
            }
        }

        return if (parts.isEmpty()) null else parts.joinToString(" • ")
    }
}