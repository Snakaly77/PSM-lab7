package com.example.lab7

import android.app.Activity
import android.content.Intent
import android.os.Bundle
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.lab7.ui.theme.Lab7Theme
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
    modifier: Modifier = Modifier,
    weatherViewModel: WeatherViewModel = viewModel()
) {
    // Odbiór stanu z ViewModelu z poszanowaniem cyklu życia
    val uiState by weatherViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(city) {
        weatherViewModel.loadInitialWeather(city)
    }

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
                // Powrót realizowany przez LaunchedEffect(uiState)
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