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
import android.widget.Toast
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

    val onLocationPermissionGranted: () -> Unit = {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val precision = if (hasFine) "dokładne" else "przybliżone"
        Log.d("LOCATION_PERM", "Przyznano uprawnienie lokalizacji ($precision)")
        locationMessage = "Przyznano położenie: $precision."
        Toast.makeText(
            context,
            "Zgoda udzielona ($precision) — pobieranie GPS podepniemy w Zadaniu 2",
            Toast.LENGTH_SHORT
        ).show()
    }

    // Rejestracja kontraktu na samej górze funkcji Composable (Zadanie 1.2)
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (granted) {
            onLocationPermissionGranted()
        } else {
            Log.d("LOCATION_PERM", "Odmówiono dostępu do lokalizacji")
            locationMessage = "Brak zgody na lokalizację. Nadal możesz wpisać miasto ręcznie."
        }
    }

    val launchLocationRequest: () -> Unit = {
        CityPreferences.markLocationPermissionAsked(context)
        locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    // Wyjaśnienie pokazywane po pierwszej odmowie przed drugim pytaniem systemowym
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
                if (isOnline && !isNavigating && cityInput.isNotBlank()) {
                    isNavigating = true
                    errorMessage = null
                    val intent = Intent(context, WeatherActivity::class.java).apply {
                        putExtra(WeatherActivity.EXTRA_CITY, cityInput.trim())
                    }
                    weatherLauncher.launch(intent)
                }
            },
            enabled = isOnline && cityInput.isNotBlank() && !isNavigating,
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
                    // Stan 1: Przyznane (dokładne lub przybliżone)
                    hasAnyLocationPermission(context) -> {
                        onLocationPermissionGranted()
                    }
                    // Stan 2: Odmówione raz — pokaż wyjaśnienie przed kolejnym pytaniem
                    shouldShowLocationRationale(activity) -> {
                        showLocationRationale = true
                    }
                    // Stan 3: Odmówione trwale — bez migającego okna, od razu do ustawień
                    wasAsked -> {
                        locationMessage = "Uprawnienie zostało trwale zablokowane — włącz je w ustawieniach."
                        openAppSettings(context)
                    }
                    // Stan 4: Nie pytano — pierwsze wywołanie okna systemowego
                    else -> {
                        launchLocationRequest()
                    }
                }
            },
            enabled = isOnline && !isNavigating,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Pogoda w moim miejscu")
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