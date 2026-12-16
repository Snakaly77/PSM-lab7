package com.example.lab7

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class WeatherViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<WeatherUiState>(WeatherUiState.Loading)
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var currentCity: String = ""
    private var isScreenVisible: Boolean = true
    private var fetchJob: Job? = null
    private var autoRefreshJob: Job? = null

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun loadInitialWeather(city: String) {
        if (currentCity == city && _uiState.value is WeatherUiState.Success) return
        currentCity = city
        fetchWeather(isManualRefresh = false)
        startAutoRefreshLoop()
    }

    // Wywoływane przez gest pociągnięcia w dół (PullToRefreshBox)
    fun refreshManually() {
        if (currentCity.isBlank()) return
        fetchWeather(isManualRefresh = true)
    }

    // Reakcja na przejście aplikacji w tło / powrót na ekran (ON_START / ON_STOP)
    fun setScreenVisibility(visible: Boolean) {
        if (isScreenVisible == visible) return
        isScreenVisible = visible
        if (visible && currentCity.isNotBlank()) {
            startAutoRefreshLoop()
        } else {
            autoRefreshJob?.cancel()
        }
    }

    // Pętla co 5 minut w zakresie ViewModelu (przeżywa obrót ekranu, zatrzymuje się w tle)
    private fun startAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        autoRefreshJob = viewModelScope.launch {
            while (isScreenVisible) {
                delay(5 * 60 * 1000L) // 5 minut
                if (isScreenVisible && _uiState.value is WeatherUiState.Success) {
                    Log.d("WEATHER_VM", "Automatyczne odświeżenie po 5 minutach dla: $currentCity")
                    fetchWeather(isManualRefresh = true)
                }
            }
        }
    }

    private fun fetchWeather(isManualRefresh: Boolean) {
        if (currentCity.isBlank()) {
            _uiState.value = WeatherUiState.Error("Wpisz nazwę miasta")
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val previousSuccess = _uiState.value as? WeatherUiState.Success

            if (previousSuccess != null) {
                // Zachowujemy istniejące dane na ekranie i włączamy kółko PullToRefresh
                _uiState.update {
                    if (it is WeatherUiState.Success) it.copy(isRefreshing = true, refreshError = null) else it
                }
            } else {
                _uiState.value = WeatherUiState.Loading
            }

            try {
                val apiKey = BuildConfig.OPENWEATHER_API_KEY
                if (apiKey.isBlank()) {
                    throw IllegalStateException("Błąd konfiguracji (brak klucza API w local.properties)")
                }

                val lang = Locale.getDefault().language.ifBlank { "pl" }
                val nowTime = LocalTime.now().format(timeFormatter)
                Log.d("WEATHER_VM", "[$nowTime] Pobieranie pogody dla: $currentCity")

                val dto = RetrofitClient.service.getCurrentWeather(
                    city = currentCity.trim(),
                    apiKey = apiKey,
                    lang = lang
                )
                val resolvedName = dto.name.ifBlank { currentCity }
                CityPreferences.saveLastValidCity(getApplication(), resolvedName)

                _uiState.value = WeatherUiState.Success(
                    data = WeatherData(
                        cityName = resolvedName,
                        temp = dto.main.temp,
                        feelsLike = dto.main.feelsLike,
                        pressure = dto.main.pressure,
                        humidity = dto.main.humidity,
                        windSpeed = dto.wind?.speed ?: 0.0,
                        description = dto.weather.firstOrNull()?.description ?: "",
                        iconCode = dto.weather.firstOrNull()?.icon ?: ""
                    ),
                    isRefreshing = false,
                    refreshError = null,
                    lastUpdated = nowTime
                )
            } catch (e: Exception) {
                val errorText = mapExceptionToMessage(e)
                Log.e("WEATHER_VM", "Błąd pobierania: $errorText", e)

                if (previousSuccess != null) {
                    // Nieudane odświeżenie NIE kasuje danych — dokładamy komunikat błędu
                    _uiState.value = previousSuccess.copy(
                        isRefreshing = false,
                        refreshError = errorText
                    )
                } else {
                    // Pierwsze wejście zakończone błędem -> powrót do MainActivity
                    _uiState.value = WeatherUiState.Error(errorText)
                }
            } finally {
                // Gwarancja zdjęcia wskaźnika odświeżania na każdej ścieżce (sukces i błąd)
                _uiState.update { state ->
                    if (state is WeatherUiState.Success && state.isRefreshing) {
                        state.copy(isRefreshing = false)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun mapExceptionToMessage(e: Exception): String {
        return when (e) {
            is HttpException -> when (e.code()) {
                404 -> "Nie znaleziono takiego miasta. Proszę sprawdzić pisownię."
                401 -> "Błąd autoryzacji (kod 401): odrzucony klucz API."
                else -> "Błąd serwera (kod HTTP: ${e.code()})."
            }
            is IOException -> "Brak połączenia z internetem lub przekroczono czas oczekiwania."
            is SerializationException -> "Otrzymano nieprawidłowe dane z serwera."
            else -> e.message ?: "Wystąpił nieoczekiwany błąd."
        }
    }
}