package com.example.lab7

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.lab7.ui.theme.Lab7Theme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Lab7Theme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    CityInputScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)

private fun Context.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun hasAnyLocationPermission(context: Context): Boolean {
    val fineGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarseGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fineGranted || coarseGranted
}

private fun shouldShowLocationRationale(activity: Activity): Boolean {
    return ActivityCompat.shouldShowRequestPermissionRationale(
        activity,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) || ActivityCompat.shouldShowRequestPermissionRationale(
        activity,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )
    context.startActivity(intent)
}

@Composable
fun CityInputScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val networkMonitor = remember { NetworkMonitor(context) }
    val isOnline by networkMonitor.isOnline.collectAsStateWithLifecycle(
        initialValue = networkMonitor.isCurrentlyConnected()
    )

    var cityInput by rememberSaveable {
        mutableStateOf(CityPreferences.getLastValidCity(context))
    }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var locationMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var showLocationRationale by remember { mutableStateOf(false) }
    var isNavigating by remember { mutableStateOf(false) }
    var isFetchingLocation by remember { mutableStateOf(false) }

    val weatherLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isNavigating = false
        if (result.resultCode == Activity.RESULT_CANCELED) {
            val returnedError = result.data?.getStringExtra(WeatherActivity.EXTRA_ERROR_MSG)
            if (!returnedError.isNullOrBlank()) {
                errorMessage = returnedError
            }
        }
    }

    val fetchWeatherByLocation: () -> Unit = {
        if (!isFetchingLocation && !isNavigating) {
            isFetchingLocation = true
            locationMessage = "Ustalanie bieżącego położenia..."
            coroutineScope.launch {
                val result = try {
                    LocationHelper.fetchCurrentLocation(context)
                } finally {
                    isFetchingLocation = false
                }

                when (result) {
                    is LocationResult.Success -> {
                        locationMessage = null
                        isNavigating = true
                        val intent = Intent(context, WeatherActivity::class.java).apply {
                            putExtra(WeatherActivity.EXTRA_LAT, result.lat)
                            putExtra(WeatherActivity.EXTRA_LON, result.lon)
                        }
                        weatherLauncher.launch(intent)
                    }
                    is LocationResult.LocationDisabled -> {
                        locationMessage =
                            "Usługi lokalizacji są wyłączone. Włącz lokalizację w ustawieniach urządzenia."
                    }
                    is LocationResult.Unavailable -> {
                        locationMessage =
                            "Nie udało się ustalić położenia (pusty odczyt). Ustaw lokalizację i spróbuj ponownie."
                    }
                    is LocationResult.NoPermission -> {
                        locationMessage = "Brak uprawnień do odczytu położenia."
                    }
                }
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (granted) {
            fetchWeatherByLocation()
        } else {
            Log.d("LOCATION_PERM", "Odmówiono dostępu do lokalizacji")
            locationMessage = "Brak zgody na lokalizację. Nadal możesz wpisać miasto ręcznie."
        }
    }

    val launchLocationRequest: () -> Unit = {
        CityPreferences.markLocationPermissionAsked(context)
        locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text("Dostęp do położenia") },
            text = {
                Text(
                    "Potrzebujemy dostępu do położenia (wystarczy przybliżone), aby automatycznie " +
                            "pobrać pogodę dla miejsca, w którym się znajdujesz. Bez zgody nadal możesz " +
                            "wpisać nazwę miasta ręcznie."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLocationRationale = false
                        launchLocationRequest()
                    }
                ) {
                    Text("Kontynuuj")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) {
                    Text("Anuluj")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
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
                    text = "Brak połączenia z internetem — wyszukiwanie jest zablokowane.",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Text(
            text = "Aktualna pogoda",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = cityInput,
            onValueChange = {
                cityInput = it
                errorMessage = null
            },
            label = { Text("Miasto") },
            isError = errorMessage != null,
            supportingText = {
                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                if (isOnline && !isNavigating && !isFetchingLocation && cityInput.isNotBlank()) {
                    isNavigating = true
                    errorMessage = null
                    val intent = Intent(context, WeatherActivity::class.java).apply {
                        putExtra(WeatherActivity.EXTRA_CITY, cityInput.trim())
                    }
                    weatherLauncher.launch(intent)
                }
            },
            enabled = isOnline && cityInput.isNotBlank() && !isNavigating && !isFetchingLocation,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Sprawdź pogodę")
        }

        OutlinedButton(
            onClick = {
                locationMessage = null
                val activity = context.findActivity() ?: return@OutlinedButton
                val wasAsked = CityPreferences.wasLocationPermissionAsked(context)

                when {
                    hasAnyLocationPermission(context) -> {
                        fetchWeatherByLocation()
                    }
                    shouldShowLocationRationale(activity) -> {
                        showLocationRationale = true
                    }
                    wasAsked -> {
                        locationMessage =
                            "Uprawnienie zostało trwale zablokowane — włącz je w ustawieniach."
                        openAppSettings(context)
                    }
                    else -> {
                        launchLocationRequest()
                    }
                }
            },
            enabled = isOnline && !isNavigating && !isFetchingLocation,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isFetchingLocation) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pobieranie położenia...")
            } else {
                Text("Pogoda w moim miejscu")
            }
        }

        if (locationMessage != null) {
            Text(
                text = locationMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}