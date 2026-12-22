# Laboratorium 7, 8, 9: Aplikacja pogodowa (HTTP, Retrofit, ViewModel, Coil, ConnectivityManager)

Aplikacja pobierająca aktualną pogodę z serwisu OpenWeatherMap po szyfrowanym protokole **HTTPS**, rozbudowana o deklaratywną warstwę sieciową (**Retrofit** + **kotlinx.serialization**), architekturę **ViewModel + StateFlow**, odświeżanie gestem i okresowe, ładowanie ikon (**Coil 3**), monitorowanie stanu sieci oraz lokalne testy jednostkowe[cite: 17, 18, 20, 22, 24, 25, 26].

---

## 1. Porównanie ilości kodu: ręczne połączenie (Konspekt 7) vs. Retrofit + kotlinx.serialization (Konspekt 8)

* **Konspekt 7 (`HttpURLConnection` + `URLEncoder` + `org.json.JSONObject`):**  
  Pobranie pogody, zakodowanie nazwy miasta, ustawienie limitów czasu, obsługa strumieni (`inputStream` / `errorStream`), sprawdzenie kodów HTTP oraz ręczne wyciągnięcie pól z zagnieżdżonych obiektów i tablic JSON zajmowało **ok. 65 linii kodu proceduralnego** podatnego na literówki w kluczach JSON i wyjątki `JSONException` w czasie działania aplikacji[cite: 20].
* **Konspekt 8 (`Retrofit` + `kotlinx.serialization`):**  
  Deklaracja endpointu (`OpenWeatherService`) oraz modeli odpowiedzi (`@Serializable data class`) wraz z konfiguracją `RetrofitClient` zajmuje **ok. 35 linii deklaratywnego kodu**[cite: 20]. Biblioteka sama przełącza zapytanie poza wątek główny, koduje parametry `@Query`, mapuje odpowiedź bezpośrednio na typowane obiekty Kotlina oraz ignoruje nieznane pola (`ignoreUnknownKeys = true`)[cite: 20].

---

## 2. Architektura i zarządzanie stanem (`AndroidViewModel` + `StateFlow`)

* Przeniesienie stanu ekranu (`WeatherUiState`) oraz korutyn pobierających dane do `WeatherViewModel` sprawia, że **obrót urządzenia nie kasuje wyświetlonej pogody ani nie wyzwala drugiego zapytania do sieci**[cite: 21, 22].
* W klasie `WeatherViewModel` używany jest wyłącznie kontekst aplikacji (`getApplication()`), co zapobiega wyciekom pamięci przy niszczeniu aktywności[cite: 22].

---

## 3. Odświeżanie ręczne (`PullToRefreshBox`) i automatyczne (co 5 minut)

* **Gest pociągnięcia w dół:** Kontener `PullToRefreshBox` uruchamia odświeżenie bez czyszczenia ekranu – wcześniejsze dane pozostają widoczne, a blok `finally` gwarantuje zdjęcie wskaźnika ładowania również w przypadku błędu sieci[cite: 22, 23].
* **Odświeżanie okresowe:** Pętla w `viewModelScope` odświeża dane co 5 minut wyłącznie wtedy, gdy ekran jest widoczny (`ON_START` / `ON_STOP`) i urządzenie ma dostęp do internetu[cite: 22, 23].

---

## 4. Ikona warunków pogodowych (`Coil 3`) i monitorowanie sieci (`ConnectivityManager`)

* **Coil 3 (`AsyncImage`):** Ikona pogody jest pobierana z sieci przy użyciu artefaktów `coil-compose` oraz `coil-network-okhttp`, posiada opis dla czytnika ekranu (`contentDescription`), stały rozmiar `64.dp` oraz ikony zastępcze (`placeholder` / `error`)[cite: 24, 25].
* **Wykrywanie dostępu do internetu:** Klasa `NetworkMonitor` wykorzystuje `ConnectivityManager.registerDefaultNetworkCallback` opakowany w `callbackFlow` (z wyrejestrowaniem w `awaitClose`) oraz sprawdza flagę `NET_CAPABILITY_VALIDATED`, blokując wyszukiwanie i odświeżanie w trybie offline[cite: 25, 26].

---

## 5. Testy jednostkowe rozbioru JSON (`WeatherParsingTest`)

* Lokalne testy JVM w `app/src/test/` weryfikują poprawność parsowania zapisanego pliku `sample_weather.json` oraz odporność serializera na dodatkowe, nieznane pola w odpowiedzi serwera – bez udziału sieci i emulatora[cite: 26, 27].

---

## 6. Konspekt 9: Uprawnienia, położenie, powiadomienia i praca w tle

### Uprawnienia czasu wykonania (`ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`)
* Aplikacja prosi o oba uprawnienia lokalizacji jednym wywołaniem `RequestMultiplePermissions` dopiero po naciśnięciu przycisku **„Pogoda w moim miejscu”** (nigdy przy starcie aplikacji).
* Stan uprawnień sprawdzany jest na świeżo przed każdym użyciem funkcji.
* Obsłużono wszystkie **4 stany** uprawnienia: *nie pytano*, *przyznane*, *odmówione* (okno z wyjaśnieniem `shouldShowRequestPermissionRationale` przed kolejnym pytaniem) oraz *odmówione trwale* (bezpośrednie przejście do ustawień systemowych bez pustego okna dialogowego). Trzecią informację („czy aplikacja już pytała”) przechowuje `CityPreferences`.
* Odmowa nie blokuje ręcznego wpisywania nazwy miasta.

### Pobieranie pogody dla bieżącego położenia (`LocationHelper.kt` + `WeatherApi.kt`)
* W interfejsie `OpenWeatherService` dodano metodę `getCurrentWeatherByCoords(lat, lon)`.
* Klasa `LocationHelper` korzysta z `LocationManagerCompat.getCurrentLocation` oraz obsługuje zarówno położenie dokładne, jak i wyłącznie przybliżone (pomija `GPS_PROVIDER`, gdy brakuje `ACCESS_FINE_LOCATION`).
* Osobno obsługiwane są wyłączone usługi lokalizacji (`isLocationEnabled`) oraz pusty wynik lub przekroczenie czasu (uzupełniająco działa fallback `getLastKnownLocation` m.in. dla emulatora przy samym uprawnieniu przybliżonym).
* Pobrane współrzędne są logowane pod tagiem `LOCATION_GPS`. `WeatherViewModel` obsługuje oba źródła danych przez `WeatherQuery` (`ByCity` / `ByCoordinates`).

### Kanał powiadomień i uprawnienie `POST_NOTIFICATIONS`
* Klasa `WeatherApplication` tworzy przy starcie procesu kanał powiadomień **„Zmiany pogody”** (`weather_updates`), widoczny pod czytelną nazwą w ustawieniach systemowych.
* O uprawnienie `POST_NOTIFICATIONS` (Android 13+, API 33+) aplikacja prosi warunkowo i osobno — dopiero po włączeniu przełącznika powiadomień. Odmowa nie psuje pozostałych funkcji aplikacji.
* `NotificationHelper` sprawdza przed wysyłką zarówno uprawnienie, jak i `areNotificationsEnabled()` oraz `importance` kanału. Powiadomienie zawiera `PendingIntent` otwierający `MainActivity`.

### Praca cykliczna w tle (`WorkManager`)
* `WeatherWorker` dziedziczy po `CoroutineWorker`, operuje wyłącznie na `applicationContext` i zwraca `Result.retry()` dla przejściowych błędów sieci (`IOException`) oraz kodów HTTP 429 / 5xx.
* `WorkScheduler` planuje **unikalne** zadanie cykliczne (`ExistingPeriodicWorkPolicy.KEEP`) z minimalnym dozwolonym okresem **15 minut** i ograniczeniem `NetworkType.CONNECTED`. Wyłączenie przełącznika powiadomień odwołuje zaplanowaną pracę (`cancelUniqueWork`).
* Powiadomienie jest wysyłane wyłącznie przy zauważalnej zmianie względem poprzednio zapisanego odczytu (`LastWeatherSnapshot`): zmiana miasta, zmiana temperatury o co najmniej `2.0°C` lub zmiana kategorii warunków pogodowych.

### Przydatne komendy diagnostyczne (`adb`)
```powershell
# Wymuszenie lokalizacji w emulatorze (kolejność: lon lat)
adb emu geo fix 18.6714 50.2945

# Podgląd stanu dostawców lokalizacji
adb shell dumpsys location

# Sprawdzenie zaplanowanych zadań i ręczne uruchomienie pracy cyklicznej
adb shell dumpsys jobscheduler
adb shell cmd jobscheduler run -f com.example.lab7 <ID_ZADANIA>
```
