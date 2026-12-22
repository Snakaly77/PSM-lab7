package com.example.lab7

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface WeatherQuery {
    data class ByCity(val city: String) : WeatherQuery
    data class ByCoordinates(val lat: Double, val lon: Double) : WeatherQuery
}

class WeatherViewModel(application: Application) : AndroidViewModel(application) {

    private val networkMonitor = NetworkMonitor(application)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = networkMonitor.isCurrentlyConnected()
    )

    private val _uiState = MutableStateFlow<WeatherUiState>(WeatherUiState.Loading)
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private var currentQuery: WeatherQuery? = null
    private var isScreenVisible: Boolean = true
    private var fetchJob: Job? = null
    private var autoRefreshJob: Job? = null

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun loadInitialWeather(query: WeatherQuery) {
        if (currentQuery == query && _uiState.value is WeatherUiState.Success) return
        currentQuery = query
        fetchWeather()
        startAutoRefreshLoop()
    }

    fun refreshManually() {
        if (currentQuery == null) return
        if (!isOnline.value) {
            Log.d("WEATHER_VM", "Pominięto ręczne odświeżanie — brak internetu")
            return
        }
        fetchWeather()
    }

    fun setScreenVisibility(visible: Boolean) {
        if (isScreenVisible == visible) return
        isScreenVisible = visible
        if (visible && currentQuery != null) {
            startAutoRefreshLoop()
        } else {
            autoRefreshJob?.cancel()
        }
    }

    private fun startAutoRefreshLoop() {
        autoRefreshJob?.cancel()
        autoRefreshJob = viewModelScope.launch {
            while (isScreenVisible) {
                delay(5 * 60 * 1000L)
                if (isScreenVisible && isOnline.value && _uiState.value is WeatherUiState.Success) {
                    Log.d("WEATHER_VM", "Automatyczne odświeżenie po 5 minutach dla: $currentQuery")
                    fetchWeather()
                }
            }
        }
    }

    private fun fetchWeather() {
        val query = currentQuery ?: return
        if (query is WeatherQuery.ByCity && query.city.isBlank()) {
            _uiState.value = WeatherUiState.Error("Wpisz nazwę miasta")
            return
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val previousSuccess = _uiState.value as? WeatherUiState.Success

            if (previousSuccess != null) {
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

                val dto = when (query) {
                    is WeatherQuery.ByCity -> RetrofitClient.service.getCurrentWeather(
                        city = query.city.trim(),
                        apiKey = apiKey,
                        lang = lang
                    )
                    is WeatherQuery.ByCoordinates -> RetrofitClient.service.getCurrentWeatherByCoords(
                        lat = query.lat,
                        lon = query.lon,
                        apiKey = apiKey,
                        lang = lang
                    )
                }

                if (dto.name.isNotBlank()) {
                    CityPreferences.saveLastValidCity(getApplication(), dto.name)
                }

                val resolvedName = dto.name.ifBlank {
                    when (query) {
                        is WeatherQuery.ByCity -> query.city
                        is WeatherQuery.ByCoordinates ->
                            String.format(Locale.getDefault(), "%.2f, %.2f", query.lat, query.lon)
                    }
                }

                CityPreferences.saveLastWeatherSnapshot(
                    context = getApplication(),
                    snapshot = LastWeatherSnapshot(
                        cityName = resolvedName,
                        temp = dto.main.temp,
                        description = dto.weather.firstOrNull()?.description ?: "",
                        iconCode = dto.weather.firstOrNull()?.icon ?: ""
                    )
                )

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
                    _uiState.value = previousSuccess.copy(
                        isRefreshing = false,
                        refreshError = errorText
                    )
                } else {
                    _uiState.value = WeatherUiState.Error(errorText)
                }
            } finally {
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