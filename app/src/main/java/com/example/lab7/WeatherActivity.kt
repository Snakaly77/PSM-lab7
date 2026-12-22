package com.example.lab7

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.example.lab7.ui.theme.Lab7Theme

data class WeatherData(
    val cityName: String,
    val temp: Double,
    val feelsLike: Double,
    val pressure: Int,
    val humidity: Int,
    val windSpeed: Double,
    val description: String,
    val iconCode: String = ""
)

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Success(
        val data: WeatherData,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val lastUpdated: String = ""
    ) : WeatherUiState
    data class Error(val userMessage: String) : WeatherUiState
}

class WeatherActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CITY = "com.example.lab7.EXTRA_CITY"
        const val EXTRA_LAT = "com.example.lab7.EXTRA_LAT"
        const val EXTRA_LON = "com.example.lab7.EXTRA_LON"
        const val EXTRA_ERROR_MSG = "com.example.lab7.EXTRA_ERROR_MSG"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val query = if (intent.hasExtra(EXTRA_LAT) && intent.hasExtra(EXTRA_LON)) {
            WeatherQuery.ByCoordinates(
                lat = intent.getDoubleExtra(EXTRA_LAT, 0.0),
                lon = intent.getDoubleExtra(EXTRA_LON, 0.0)
            )
        } else {
            WeatherQuery.ByCity(intent.getStringExtra(EXTRA_CITY) ?: "")
        }

        setContent {
            Lab7Theme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    WeatherScreen(
                        query = query,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(
    query: WeatherQuery,
    onErrorReturn: (String) -> Unit,
    modifier: Modifier = Modifier,
    weatherViewModel: WeatherViewModel = viewModel()
) {
    val uiState by weatherViewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by weatherViewModel.isOnline.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        weatherViewModel.setScreenVisibility(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        weatherViewModel.setScreenVisibility(false)
    }

    LaunchedEffect(query) {
        weatherViewModel.loadInitialWeather(query)
    }

    LaunchedEffect(uiState) {
        val current = uiState
        if (current is WeatherUiState.Error) {
            onErrorReturn(current.userMessage)
        }
    }

    when (val state = uiState) {
        is WeatherUiState.Loading -> {
            val loadingText = when (query) {
                is WeatherQuery.ByCity -> "Sprawdzanie pogody dla: ${query.city}..."
                is WeatherQuery.ByCoordinates -> "Sprawdzanie pogody dla bieżącego położenia..."
            }
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = loadingText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        is WeatherUiState.Success -> {
            val locale = LocalConfiguration.current.locales[0]
            val current = state.data

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { weatherViewModel.refreshManually() },
                modifier = modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!isOnline) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Brak połączenia z internetem — odświeżanie niedostępne.",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (state.refreshError != null) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.refreshError,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val iconUrl = if (current.iconCode.isNotBlank()) {
                            "https://openweathermap.org/img/wn/${current.iconCode}@2x.png"
                        } else {
                            null
                        }

                        AsyncImage(
                            model = iconUrl,
                            contentDescription = current.description.ifBlank { "Ikona pogody" },
                            placeholder = rememberVectorPainter(Icons.Outlined.Cloud),
                            error = rememberVectorPainter(Icons.Outlined.CloudOff),
                            modifier = Modifier.size(64.dp)
                        )

                        Column {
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
                        }
                    }

                    Text(
                        text = "${String.format(locale, "%.1f", current.temp)}°C",
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    HorizontalDivider()

                    WeatherDetailRow("Odczuwalna", "${String.format(locale, "%.1f", current.feelsLike)}°C")
                    WeatherDetailRow("Wilgotność", "${current.humidity}%")
                    WeatherDetailRow("Ciśnienie", "${current.pressure} hPa")
                    WeatherDetailRow("Wiatr", "${current.windSpeed} m/s")

                    if (state.lastUpdated.isNotBlank()) {
                        Text(
                            text = "Zaktualizowano o ${state.lastUpdated}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        is WeatherUiState.Error -> {
            // Powrót realizowany przez LaunchedEffect(uiState)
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