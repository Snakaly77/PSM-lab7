package com.example.lab7

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.lab7.ui.theme.Lab7Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class WeatherData(
    val cityName: String,
    val temp: Double,
    val feelsLike: Double,
    val pressure: Int,
    val humidity: Int,
    val windSpeed: Double,
    val description: String
)

// Stan ekranu pogody opisany jednym typem o trzech wariantach (Punkt 2)
sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Success(val data: WeatherData) : WeatherUiState
    data class Error(val userMessage: String) : WeatherUiState
}

class WeatherActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CITY = "com.example.lab7.EXTRA_CITY"
        const val EXTRA_ERROR_MSG = "com.example.lab7.EXTRA_ERROR_MSG"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val city = intent.getStringExtra(EXTRA_CITY) ?: ""

        setContent {
            Lab7Theme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    WeatherScreen(
                        city = city,
                        onErrorReturn = { errorMessage ->
                            val resultIntent = Intent().apply {
                                putExtra(EXTRA_ERROR_MSG, errorMessage)
                            }
                            setResult(Activity.RESULT_CANCELED, resultIntent)
                            finish()
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun WeatherScreen(
    city: String,
    onErrorReturn: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var uiState by remember { mutableStateOf<WeatherUiState>(WeatherUiState.Loading) }

    // Klucz city gwarantuje, że obrót ekranu w trakcie ładowania nie powtórzy zapytania bez końca
    LaunchedEffect(city) {
        if (city.isBlank()) {
            onErrorReturn("Wpisz nazwę miasta")
            return@LaunchedEffect
        }
        uiState = fetchWeatherSafely(city)
    }

    // Reakcja na błąd: automatyczny powrót do MainActivity z komunikatem
    LaunchedEffect(uiState) {
        val current = uiState
        if (current is WeatherUiState.Error) {
            onErrorReturn(current.userMessage)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        when (val state = uiState) {
            is WeatherUiState.Loading -> {
                Spacer(modifier = Modifier.weight(1f))
                CircularProgressIndicator()
                Text(
                    text = "Sprawdzanie pogody dla: $city...",
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.weight(1f))
            }
            is WeatherUiState.Success -> {
                val current = state.data
                Text(
                    text = current.cityName,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = current.description.replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${String.format(Locale.getDefault(), "%.1f", current.temp)}°C",
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                HorizontalDivider()

                WeatherDetailRow("Odczuwalna", "${String.format(Locale.getDefault(), "%.1f", current.feelsLike)}°C")
                WeatherDetailRow("Wilgotność", "${current.humidity}%")
                WeatherDetailRow("Ciśnienie", "${current.pressure} hPa")
                WeatherDetailRow("Wiatr", "${current.windSpeed} m/s")
            }
            is WeatherUiState.Error -> {
                // Ekran zamyka się automatycznie przez LaunchedEffect(uiState)
            }
        }
    }
}

@Composable
fun WeatherDetailRow(label: String, value: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.titleMedium)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// Rozróżnienie wszystkich 4 przypadków błędów z tabeli w Zadaniu 2
suspend fun fetchWeatherSafely(city: String): WeatherUiState = withContext(Dispatchers.IO) {
    val apiKey = BuildConfig.OPENWEATHER_API_KEY
    if (apiKey.isBlank()) {
        return@withContext WeatherUiState.Error("Błąd konfiguracji (brak klucza API w local.properties)")
    }

    val encodedCity = URLEncoder.encode(city.trim(), "UTF-8")
    val lang = Locale.getDefault().language.ifBlank { "pl" }
    val urlString = "https://api.openweathermap.org/data/2.5/weather?q=$encodedCity&appid=$apiKey&units=metric&lang=$lang"

    var connection: HttpURLConnection? = null
    try {
        connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
        }

        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
        val rawBody = stream?.bufferedReader()?.use { it.readText() } ?: ""
        Log.d("WEATHER_API", "HTTP $responseCode | $rawBody")

        return@withContext when (responseCode) {
            HttpURLConnection.HTTP_OK -> {
                val root = JSONObject(rawBody)
                val mainObj = root.getJSONObject("main")
                val windObj = root.optJSONObject("wind")
                val weatherArray = root.getJSONArray("weather")
                val firstWeather = weatherArray.getJSONObject(0)

                WeatherUiState.Success(
                    WeatherData(
                        cityName = root.optString("name", city),
                        temp = mainObj.getDouble("temp"),
                        feelsLike = mainObj.getDouble("feels_like"),
                        pressure = mainObj.getInt("pressure"),
                        humidity = mainObj.getInt("humidity"),
                        windSpeed = windObj?.optDouble("speed", 0.0) ?: 0.0,
                        description = firstWeather.optString("description", "")
                    )
                )
            }
            HttpURLConnection.HTTP_NOT_FOUND -> {
                WeatherUiState.Error("Nie znaleziono takiego miasta. Proszę sprawdzić pisownię.")
            }
            HttpURLConnection.HTTP_UNAUTHORIZED -> {
                WeatherUiState.Error("Błąd autoryzacji (kod 401): odrzucony klucz API.")
            }
            else -> {
                WeatherUiState.Error("Błąd serwera (kod HTTP: $responseCode).")
            }
        }
    } catch (e: IOException) {
        Log.e("WEATHER_API", "Błąd sieci / timeout", e)
        WeatherUiState.Error("Brak połączenia z internetem lub przekroczono czas oczekiwania.")
    } catch (e: JSONException) {
        Log.e("WEATHER_API", "Nieoczekiwany kształt odpowiedzi JSON", e)
        WeatherUiState.Error("Otrzymano nieprawidłowe dane z serwera.")
    } finally {
        connection?.disconnect()
    }
}