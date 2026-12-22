package com.shivankkapoor.helmseek_backend.service

import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue
import com.shivankkapoor.helmseek_backend.dto.QuickLink
import com.shivankkapoor.helmseek_backend.config.FontOptions
import com.shivankkapoor.helmseek_backend.dto.UserConfigDTO
import com.shivankkapoor.helmseek_backend.dto.request.WeatherCacheRequestDTO
import com.shivankkapoor.helmseek_backend.model.User
import com.shivankkapoor.helmseek_backend.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime

@Service
class UserService(
    private val authService: AuthService,
    private val userRepository: UserRepository,
    private val objectMapper: ObjectMapper,
    private val interactionService: InteractionService,
    private val weatherHistoryService: WeatherHistoryService
) {
    companion object {
        private val log = LoggerFactory.getLogger(UserService::class.java)
        private const val MAX_FOLDER_LINKS = 12
    }

    fun getConfig(sessionId: String, ip: String): UserConfigDTO {
        val user = authService.resolveUser(sessionId, ip)
        log.debug("Config fetched for username={}", user.username)
        interactionService.recordGetConfig(user = user.id!!, ip = ip)
        return user.toConfigDTO()
    }

    /** The settings as stored now, to send back with a refused save. */
    fun currentConfig(sessionId: String, ip: String): UserConfigDTO =
        authService.resolveUser(sessionId, ip).toConfigDTO()

    /**
     * Saves the settings and returns their new version. In one transaction, so the row is compared
     * with what was read for this save.
     */
    @Transactional
    fun updateConfig(sessionId: String, dto: UserConfigDTO, ip: String): Long? {
        val user = authService.resolveUser(sessionId, ip)
        if (dto.fontFamily !in FontOptions.ALLOWED_FONTS) {
            log.warn("Invalid font family for username={}", user.username)
            throw UserException("Invalid font family")
        }
        val links = parseQuickLinks(dto.quickLinks)?.takeIf { isStorable(objectMapper.readTree(dto.quickLinks)) } ?: run {
            log.warn("Invalid quick links JSON for username={}", user.username)
            throw UserException("Invalid quick links JSON")
        }
        if (!links.all { isLink(it) || isFolder(it) }) {
            log.warn("Invalid quick link or folder for username={}", user.username)
            throw UserException("Invalid quick link or folder")
        }
        if (dto.configVersion != null && dto.configVersion != user.configVersion) {
            log.info("Stale config save for username={}", user.username)
            throw ConfigConflictException()
        }
        user.applyConfig(dto)
        // Flushed so the new version is known, and a save that got in first is noticed here.
        val saved = userRepository.saveAndFlush(user)
        log.info("Config updated for username={}", user.username)
        interactionService.recordUpdateConfig(user = user.id!!, ip = ip)
        return saved.configVersion
    }

    fun updateWeather(sessionId: String, dto: WeatherCacheRequestDTO, ip: String) {
        val user = authService.resolveUser(sessionId, ip)
        userRepository.updateWeather(
            id = user.id!!,
            temperature = dto.cachedTemperature,
            weatherCode = dto.cachedWeatherCode,
            windDirection = dto.cachedWindDirection,
            windSpeed = dto.cachedWindSpeed,
            description = dto.cachedWeatherDescription,
            isDay = dto.cachedIsDay,
            updatedAt = OffsetDateTime.now()
        )
        log.debug("Weather updated for username={}", user.username)
        interactionService.recordUpdateWeather(user = user.id!!, ip = ip)
        weatherHistoryService.recordWeatherHistory(user,dto)
    }

    fun hideQuote(sessionId: String, ip: String) {
        val user = authService.resolveUser(sessionId, ip)
        userRepository.setHideQuote(user.id!!, true)
        log.info("Quote hidden for username={}", user.username)
        interactionService.recordHideQuote(user = user.id!!, ip = ip)
    }

    fun unhideQuote(sessionId: String, ip: String) {
        val user = authService.resolveUser(sessionId, ip)
        userRepository.setHideQuote(user.id!!, false)
        log.info("Quote unhidden for username={}", user.username)
        interactionService.recordUnhideQuote(user = user.id!!, ip = ip)
    }

    private fun isLink(link: QuickLink): Boolean =
        link.type == null && link.children == null &&
            (link.url.startsWith("https://") || link.url.startsWith("http://"))

    /** Folders hold links only, so they cannot be nested. */
    private fun isFolder(folder: QuickLink): Boolean {
        val children = folder.children ?: return false
        return folder.type == "folder" && folder.url.isEmpty() &&
            children.size <= MAX_FOLDER_LINKS && children.all { isLink(it) }
    }

    /** jsonb refuses a null character and half of a surrogate pair, in any name or value. */
    private fun isStorable(node: JsonNode): Boolean = when {
        node.isString -> isStorable(node.stringValue())
        node.isObject -> node.propertyNames().all { isStorable(it) } && node.all { isStorable(it) }
        else -> node.all { isStorable(it) }
    }

    private fun isStorable(text: String): Boolean = '\u0000' !in text && Charsets.UTF_8.newEncoder().canEncode(text)

    private fun parseQuickLinks(json: String): List<QuickLink>? = try {
        objectMapper.readValue<List<QuickLink>>(json)
    } catch (e: Exception) {
        null
    }
}

class UserException(message: String) : RuntimeException(message)

/** The settings were saved elsewhere since the version the changes were made to. */
class ConfigConflictException : RuntimeException("Config has changed since it was loaded")

private fun User.toConfigDTO() = UserConfigDTO(
    username = username,
    themeMode = themeMode,
    themeAuto = themeAuto,
    design = design,
    selectedColor = selectedColor,
    heroEnabled = heroEnabled,
    heroMode = heroMode,
    heroClockFormat = heroClockFormat,
    heroShowSeconds = heroShowSeconds,
    heroShowRuler = heroShowRuler,
    heroGreetingName = heroGreetingName,
    weatherEnabled = weatherEnabled,
    weatherZip = weatherZip,
    weatherCorner = weatherCorner,
    weatherCity = weatherCity,
    weatherLat = weatherLat,
    weatherLng = weatherLng,
    fontFamily = fontFamily,
    quickLinksEnabled = quickLinksEnabled,
    quickLinks = quickLinks,
    cachedTemperature = cachedTemperature,
    cachedWeatherCode = cachedWeatherCode,
    cachedWindDirection = cachedWindDirection,
    cachedWindSpeed = cachedWindSpeed,
    cachedWeatherDescription = cachedWeatherDescription,
    cachedIsDay = cachedIsDay,
    lastWeatherUpdate = lastWeatherUpdate,
    motdEnabled = motdEnabled,
    hideQuote = hideQuote,
    configVersion = configVersion
)

private fun User.applyConfig(dto: UserConfigDTO) {
    themeMode = dto.themeMode
    dto.themeAuto?.let { themeAuto = it }
    dto.design?.let { design = it }
    selectedColor = dto.selectedColor
    heroEnabled = dto.heroEnabled
    heroMode = dto.heroMode
    heroClockFormat = dto.heroClockFormat
    heroShowSeconds = dto.heroShowSeconds
    dto.heroShowRuler?.let { heroShowRuler = it }
    heroGreetingName = dto.heroGreetingName
    weatherEnabled = dto.weatherEnabled
    weatherZip = dto.weatherZip
    weatherCorner = dto.weatherCorner
    weatherCity = dto.weatherCity
    weatherLat = dto.weatherLat
    weatherLng = dto.weatherLng
    fontFamily = dto.fontFamily
    quickLinksEnabled = dto.quickLinksEnabled
    quickLinks = dto.quickLinks
    motdEnabled = dto.motdEnabled
}
