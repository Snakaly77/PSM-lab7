package com.example.lab7

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherParsingTest {

    @Test
    fun `parsuje zapisana odpowiedz serwera i zwraca poprawne wartosci pol`() {
        val rawJson = javaClass.classLoader!!
            .getResource("sample_weather.json")!!
            .readText()

        val parsed = RetrofitClient.json.decodeFromString<WeatherApiResponse>(rawJson)

        assertEquals("Tarnów", parsed.name)
        assertEquals(17.2, parsed.main.temp, 0.001)
        assertEquals(16.8, parsed.main.feelsLike, 0.001)
        assertEquals(1013, parsed.main.pressure)
        assertEquals(62, parsed.main.humidity)
        assertEquals(3.6, parsed.wind?.speed ?: 0.0, 0.001)
        assertEquals("zachmurzenie małe", parsed.weather.first().description)
        assertEquals("02d", parsed.weather.first().icon)
    }

    @Test
    fun `ignoruje dodatkowe nieznane pola w odpowiedzi dzieki ignoreUnknownKeys`() {
        val jsonWithExtraFields = """
            {
              "name": "Kraków",
              "nieznane_pole_z_nowej_wersji_api": "wartosc_testowa",
              "dodatkowy_obiekt": { "a": 1, "b": [1, 2, 3] },
              "main": {
                "temp": 21.5,
                "feels_like": 21.0,
                "pressure": 1018,
                "humidity": 50,
                "nowe_pole_w_main": 999
              },
              "weather": [
                {
                  "description": "bezchmurnie",
                  "icon": "01d"
                }
              ]
            }
        """.trimIndent()

        val parsed = RetrofitClient.json.decodeFromString<WeatherApiResponse>(jsonWithExtraFields)

        assertEquals("Kraków", parsed.name)
        assertEquals(21.5, parsed.main.temp, 0.001)
        assertEquals("01d", parsed.weather.first().icon)
    }
}