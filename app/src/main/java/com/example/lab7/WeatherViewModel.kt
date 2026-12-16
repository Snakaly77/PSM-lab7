package com.example.lab7

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.util.Locale

class WeatherViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<WeatherUiState>(WeatherUiState.Loading)
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var loadedCity: String? = null
    private var fetchJob: Job? = null

    fun loadInitialWeather(city: String) {
        // Przy obrocie ekranu ViewModel żyje dalej — nie powtarzamy zapytania dla tego samego miasta
        if (loadedCity == city && _uiState.value is WeatherUiState.Success) return
        loadedCity = city
        fetchWeather(city)
    }

    private fun fetchWeather(city: String) {
        if (city.isBlank()) {
            _uiState.value = WeatherUiState.Error("Wpisz nazwę miasta")
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.value = WeatherUiState.Loading
            Log.d("WEATHER_VM", "Wysyłanie zapytania z ViewModelu dla: $city")

            val apiKey = BuildConfig.OPENWEATHER_API_KEY
            if (apiKey.isBlank()) {
                _uiState.value = WeatherUiState.Error("Błąd konfiguracji (brak klucza API w local.properties)")
                return@launch
            }

            val lang = Locale.getDefault().language.ifBlank { "pl" }

            _uiState.value = try {
                val dto = RetrofitClient.service.getCurrentWeather(
                    city = city.trim(),
                    apiKey = apiKey,
                    lang = lang
                )
                val resolvedName = dto.name.ifBlank { city }
                CityPreferences.saveLastValidCity(getApplication(), resolvedName)

                WeatherUiState.Success(
                    WeatherData(
                        cityName = resolvedName,
                        temp = dto.main.temp,
                        feelsLike = dto.main.feelsLike,
                        pressure = dto.main.pressure,
                        humidity = dto.main.humidity,
                        windSpeed = dto.wind?.speed ?: 0.0,
                        description = dto.weather.firstOrNull()?.description ?: ""
                    )
                )
            } catch (e: HttpException) {
                when (e.code()) {
                    404 -> WeatherUiState.Error("Nie znaleziono takiego miasta. Proszę sprawdzić pisownię.")
                    401 -> WeatherUiState.Error("Błąd autoryzacji (kod 401): odrzucony klucz API.")
                    else -> WeatherUiState.Error("Błąd serwera (kod HTTP: ${e.code()}).")
                }
            } catch (e: IOException) {
                Log.e("WEATHER_VM", "Błąd sieci / timeout", e)
                WeatherUiState.Error("Brak połączenia z internetem lub przekroczono czas oczekiwania.")
            } catch (e: SerializationException) {
                Log.e("WEATHER_VM", "Nieoczekiwany kształt odpowiedzi JSON", e)
                WeatherUiState.Error("Otrzymano nieprawidłowe dane z serwera.")
            }
        }
    }
}