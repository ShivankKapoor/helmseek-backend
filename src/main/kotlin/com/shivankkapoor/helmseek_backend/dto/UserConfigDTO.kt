package com.shivankkapoor.helmseek_backend.dto

import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime

data class UserConfigDTO(

    // Identity (read-only — ignored on POST /user/config)
    val username: String = "",

    // Theme
    @field:Pattern(regexp = "light|dark")
    val themeMode: String,

    // The nullable settings below are left unchanged when a POST omits them, so a page from before
    // they existed does not reset them.
    val themeAuto: Boolean? = null,

    @field:Pattern(regexp = "classic|swiss|brutal|material")
    val design: String? = null,

    @field:Pattern(regexp = "#[0-9a-fA-F]{6},#[0-9a-fA-F]{6}")
    val selectedColor: String,

    // Hero widget
    val heroEnabled: Boolean,

    @field:Pattern(regexp = "greeting|clock|both|none")
    val heroMode: String,

    @field:Pattern(regexp = "12h|24h")
    val heroClockFormat: String,

    val heroShowSeconds: Boolean,

    val heroShowRuler: Boolean? = null,

    @field:Size(max = 50)
    val heroGreetingName: String,

    // Weather widget
    val weatherEnabled: Boolean,

    @field:Size(max = 10)
    val weatherZip: String,

    @field:Pattern(regexp = "top-right|top-left|bottom-right|bottom-left")
    val weatherCorner: String,

    @field:Size(max = 100)
    val weatherCity: String,

    val weatherLat: Double,
    val weatherLng: Double,

    @field:Size(max = 100)
    val fontFamily: String,

    // Quick links
    val quickLinksEnabled: Boolean,

    @field:Size(max = 30000)
    val quickLinks: String,

    // Message of the Day
    val motdEnabled: Boolean,

    // Quote of the Day — hidden state (read-only — set via POST /quote/hideQuote, ignored on POST /user/config)
    val hideQuote: Boolean = false,

    // Cached weather (read-only — updated via POST /user/weather, ignored on POST /user/config)
    val cachedTemperature: Int? = null,
    val cachedWeatherCode: Int? = null,
    val cachedWindDirection: Int? = null,
    val cachedWindSpeed: Double? = null,
    val cachedWeatherDescription: String? = null,
    val cachedIsDay: Boolean? = null,
    val lastWeatherUpdate: OffsetDateTime? = null,

    // The version of the settings this is, or on a POST the version the changes were made to.
    // A POST without one is accepted, for pages from before versions.
    val configVersion: Long? = null
)
