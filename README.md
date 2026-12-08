# Laboratorium 7: Protokół HTTP – część I (Aplikacja pogodowa)

Aplikacja pobierająca aktualne dane pogodowe z serwisu OpenWeatherMap przez szyfrowany protokół **HTTPS** z wykorzystaniem standardowej klasy `HttpURLConnection`, korutyn (`Dispatchers.IO`), biblioteki `org.json` oraz trwałego zapisu w `SharedPreferences`.

---

## 1. Bezpieczeństwo komunikacji i klucza API (Zadanie 1)

* **Dlaczego `https://` zamiast `http://`?**  
  Od wersji Android 9 (API 28) nieszyfrowany ruch sieciowy (*Cleartext HTTP*) jest domyślnie blokowany przez system. Zamiast wyłączać zabezpieczenia w konfiguracji sieci, wykorzystano szyfrowane połączenie `https://`, które chroni przesyłane dane oraz klucz API przed podsłuchem i modyfikacją.
* **Ochrona klucza API (`local.properties` + `BuildConfig`):**  
  Klucz API został umieszczony w pliku `local.properties`, który jest domyślnie ignorowany przez system kontroli wersji (`.gitignore`), dzięki czemu nie trafia do publicznego repozytorium. Skrypt Gradle wstrzykuje jego wartość podczas budowania jako pole `BuildConfig.OPENWEATHER_API_KEY`.
* **Kodowanie parametrów URL (`URLEncoder`):**  
  Nazwa miasta wprowadzona przez użytkownika jest kodowana za pomocą `URLEncoder.encode(..., "UTF-8")`, co zapewnia poprawne działanie zapytań zawierających spacje oraz polskie znaki diakrytyczne (np. *„Zielona Góra”*).
* **Wykonywanie zapytań poza wątkiem głównym:**  
  Połączenie sieciowe realizowane jest wewnątrz `withContext(Dispatchers.IO)` z ustawionymi limitami czasu (`connectTimeout` i `readTimeout`), co zapobiega wyjątkowi `NetworkOnMainThreadException` oraz zawieszeniu interfejsu użytkownika.

---

## 2. Obsługa błędów i model stanu ekranu (Zadanie 2)

* **Model stanu (`sealed interface WeatherUiState`):**  
  Stan drugiego ekranu reprezentowany jest przez trzy wzajemnie wykluczające się warianty: `Loading`, `Success` oraz `Error`, co eliminuje niespójne stany interfejsu.
* **Rozróżnienie scenariuszy błędów:**
  * **HTTP 404:** powrót do `MainActivity` (`setResult` + `finish()`) i wyświetlenie komunikatu o błędnej nazwie miasta przy polu tekstowym.
  * **HTTP 401:** powrót z komunikatem diagnostycznym o odrzuconym kluczu API.
  * **Wyjątek `IOException`:** obsługa braku dostępu do sieci lub przekroczenia limitu czasu odpowiedzi.
  * **Wyjątek `JSONException`:** bezpieczna obsługa nieoczekiwanej struktury odpowiedzi bez awarii aplikacji.

---

## 3. Trwały zapis ostatniego miasta (`SharedPreferences` – Zadanie 3)

* **Zapis wyłącznie po sukcesie:** Nazwa miasta jest zapisywana dopiero po otrzymaniu kodu `HTTP 200` i poprawnym sparsowaniu odpowiedzi JSON, dzięki czemu błędne wpisy użytkownika nie nadpisują ostatniej poprawnej lokalizacji.
* **Różnica między `apply()` a `commit()`:** Do zapisu użyto metody `apply()`, która natychmiast aktualizuje dane w pamięci, a zapis do pliku na dysku wykonuje asynchronicznie w tle bez blokowania wątku głównego UI[cite: 38, 40, 41, 42, 43].
