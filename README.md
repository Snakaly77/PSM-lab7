# Laboratorium 7 & 8: Aplikacja pogodowa (HTTP, Retrofit, ViewModel, Coil, ConnectivityManager)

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
