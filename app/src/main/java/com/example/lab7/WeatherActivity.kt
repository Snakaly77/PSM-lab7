package com.example.lab7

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
import org.json.JSONObject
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

class WeatherActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CITY = "com.example.lab7.EXTRA_CITY"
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
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun WeatherScreen(city: String, modifier: Modifier = Modifier) {
    var weather by remember { mutableStateOf<WeatherData?>(null) }
    var statusText by remember { mutableStateOf("Pobieranie pogody dla: $city...") }

    // LaunchedEffect(city) gwarantuje wysłanie zapytania RAZ, a nie przy każdej rekompozycji
    LaunchedEffect(city) {
        if (city.isBlank()) {
            statusText = "Brak nazwy miasta"
            return@LaunchedEffect
        }
        try {
            val result = fetchWeatherFromApi(city)
            weather = result
        } catch (e: Exception) {
            Log.e("WEATHER_API", "Błąd pobierania pogody", e)
            statusText = "Nie udało się pobrać pogody: ${e.message}"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val current = weather
        if (current == null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(text = statusText, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.weight(1f))
        } else {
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

// Zapytanie sieciowe przeniesione na wątek roboczy Dispatchers.IO (Punkt 1.5)
suspend fun fetchWeatherFromApi(city: String): WeatherData = withContext(Dispatchers.IO) {
    val apiKey = BuildConfig.OPENWEATHER_API_KEY
    val encodedCity = URLEncoder.encode(city.trim(), "UTF-8")
    val lang = Locale.getDefault().language.ifBlank { "pl" }
    val urlString = "https://api.openweathermap.org/data/2.5/weather?q=$encodedCity&appid=$apiKey&units=metric&lang=$lang"

    val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5000
        readTimeout = 5000
    }

    try {
        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
        val rawBody = stream?.bufferedReader()?.use { it.readText() } ?: ""
        Log.d("WEATHER_API", "HTTP $responseCode | Odpowiedź: $rawBody")

        if (responseCode != HttpURLConnection.HTTP_OK) {
            throw Exception("Kod HTTP: $responseCode")
        }

        // Rozbiór odpowiedzi JSON (Punkt 1.6)
        val root = JSONObject(rawBody)
        val mainObj = root.getJSONObject("main")
        val windObj = root.optJSONObject("wind")
        val weatherArray = root.getJSONArray("weather")
        val firstWeather = weatherArray.getJSONObject(0)

        WeatherData(
            cityName = root.optString("name", city),
            temp = mainObj.getDouble("temp"),
            feelsLike = mainObj.getDouble("feels_like"),
            pressure = mainObj.getInt("pressure"),
            humidity = mainObj.getInt("humidity"),
            windSpeed = windObj?.optDouble("speed", 0.0) ?: 0.0,
            description = firstWeather.optString("description", "")
        )
    } finally {
        connection.disconnect()
    }
}