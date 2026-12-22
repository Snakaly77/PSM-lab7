package com.example.lab7

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    }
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

    var notificationsEnabled by rememberSaveable {
        mutableStateOf(
            CityPreferences.isNotificationsEnabled(context) &&
                    NotificationHelper.canPostNotifications(context)
        )
    }
    var notificationMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var showNotificationRationale by remember { mutableStateOf(false) }

    // Przy ponownym wejściu na ekran z włączonymi powiadomieniami upewniamy się,
    // że unikalne zadanie cykliczne istnieje (KEEP nie tworzy duplikatów).
    LaunchedEffect(Unit) {
        if (CityPreferences.isNotificationsEnabled(context) &&
            NotificationHelper.canPostNotifications(context)
        ) {
            WorkScheduler.schedulePeriodicWeatherCheck(context)
        }
    }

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

    val enableNotificationsIfAllowed: () -> Unit = {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            notificationsEnabled = false
            CityPreferences.setNotificationsEnabled(context, false)
            WorkScheduler.cancelPeriodicWeatherCheck(context)
            notificationMessage =
                "Powiadomienia dla aplikacji są wyłączone w ustawieniach systemowych."
            openNotificationSettings(context)
        } else if (!NotificationHelper.isChannelEnabled(context)) {
            notificationsEnabled = false
            CityPreferences.setNotificationsEnabled(context, false)
            WorkScheduler.cancelPeriodicWeatherCheck(context)
            notificationMessage =
                "Kanał „${NotificationHelper.CHANNEL_NAME}” jest wyłączony w ustawieniach."
            openNotificationSettings(context)
        } else {
            notificationsEnabled = true
            CityPreferences.setNotificationsEnabled(context, true)
            WorkScheduler.schedulePeriodicWeatherCheck(context)
            notificationMessage =
                "Powiadomienia włączone (sprawdzanie w tle co min. 15 min)."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Log.d("WEATHER_NOTIFY", "Przyznano uprawnienie POST_NOTIFICATIONS")
            enableNotificationsIfAllowed()
        } else {
            Log.d("WEATHER_NOTIFY", "Odmówiono uprawnienia POST_NOTIFICATIONS")
            notificationsEnabled = false
            CityPreferences.setNotificationsEnabled(context, false)
            WorkScheduler.cancelPeriodicWeatherCheck(context)
            notificationMessage =
                "Brak zgody na powiadomienia. Reszta aplikacji działa bez zmian."
        }
    }

    val launchNotificationRequest: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            CityPreferences.markNotificationPermissionAsked(context)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enableNotificationsIfAllowed()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val allowed = NotificationHelper.canPostNotifications(context)
        if (CityPreferences.isNotificationsEnabled(context) && !allowed) {
            notificationsEnabled = false
            CityPreferences.setNotificationsEnabled(context, false)
            WorkScheduler.cancelPeriodicWeatherCheck(context)
            notificationMessage = "Powiadomienia lub kanał zostały wyłączone w ustawieniach."
        }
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

    if (showNotificationRationale) {
        AlertDialog(
            onDismissRequest = { showNotificationRationale = false },
            title = { Text("Powiadomienia o pogodzie") },
            text = {
                Text(
                    "Zgoda na powiadomienia pozwala informować Cię o zmianach pogody w kanale " +
                            "„${NotificationHelper.CHANNEL_NAME}”. Bez niej wyszukiwanie i lokalizacja " +
                            "nadal działają normalnie."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNotificationRationale = false
                        launchNotificationRequest()
                    }
                ) {
                    Text("Kontynuuj")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNotificationRationale = false }) {
                    Text("Anuluj")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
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

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Powiadomienia o pogodzie",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Kanał: ${NotificationHelper.CHANNEL_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Switch(
                        checked = notificationsEnabled,
                        onCheckedChange = { shouldEnable ->
                            if (!shouldEnable) {
                                notificationsEnabled = false
                                CityPreferences.setNotificationsEnabled(context, false)
                                WorkScheduler.cancelPeriodicWeatherCheck(context)
                                notificationMessage =
                                    "Powiadomienia wyłączone — zaplanowane odświeżanie w tle odwołane."
                                return@Switch
                            }

                            val activity = context.findActivity()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !NotificationHelper.hasNotificationPermission(context)
                            ) {
                                val shouldShowRationale = activity != null &&
                                        ActivityCompat.shouldShowRequestPermissionRationale(
                                            activity,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                when {
                                    shouldShowRationale -> {
                                        showNotificationRationale = true
                                    }
                                    CityPreferences.wasNotificationPermissionAsked(context) -> {
                                        notificationMessage =
                                            "Zgoda na powiadomienia została zablokowana — włącz ją w ustawieniach."
                                        openNotificationSettings(context)
                                    }
                                    else -> {
                                        launchNotificationRequest()
                                    }
                                }
                            } else {
                                enableNotificationsIfAllowed()
                            }
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        val sent = NotificationHelper.sendWeatherNotification(
                            context = context,
                            title = "Pogoda — powiadomienie próbne",
                            message = "Kanał „${NotificationHelper.CHANNEL_NAME}” działa. Dotknij, aby otworzyć aplikację."
                        )
                        notificationMessage = if (sent) {
                            "Wysłano próbne powiadomienie — rozwiń pasek powiadomień."
                        } else {
                            "Nie wysłano — sprawdź zgodę i włączenie kanału „${NotificationHelper.CHANNEL_NAME}” w ustawieniach."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Wyślij próbne powiadomienie")
                }

                OutlinedButton(
                    onClick = {
                        WorkScheduler.enqueueOneTimeWeatherCheck(context)
                        notificationMessage =
                            "Zlecono jednorazowe sprawdzenie w tle (sprawdź Logcat: WEATHER_WORKER)."
                    },
                    enabled = notificationsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sprawdź pogodę w tle teraz")
                }

                if (notificationMessage != null) {
                    Text(
                        text = notificationMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}