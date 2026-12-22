package com.shivankkapoor.helmseek_backend.service

import com.shivankkapoor.helmseek_backend.dto.UserConfigDTO
import com.shivankkapoor.helmseek_backend.dto.request.WeatherCacheRequestDTO
import com.shivankkapoor.helmseek_backend.model.User
import com.shivankkapoor.helmseek_backend.repository.UserRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.*
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.util.UUID

class UserServiceTest {

    private val authService = mock<AuthService>()
    private val userRepository = mock<UserRepository>()
    private val interactionService = mock<InteractionService>()
    private val weatherHistoryService = mock<WeatherHistoryService>()
    private val objectMapper = JsonMapper.builder()
        .addModule(KotlinModule.Builder().build())
        .build()
    private val userService = UserService(authService, userRepository, objectMapper, interactionService, weatherHistoryService)

    private val sessionId: String = "aldrop-session-token"
    private val userId = UUID.randomUUID()
    private val ip = "127.0.0.1"
    private val testUser = User(id = userId, username = "testuser")

    private val validDto = UserConfigDTO(
        themeMode = "dark",
        selectedColor = "#1a73e8,#155ab6",
        heroEnabled = true,
        heroMode = "greeting",
        heroClockFormat = "12h",
        heroShowSeconds = false,
        heroGreetingName = "Test",
        weatherEnabled = false,
        weatherZip = "",
        weatherCorner = "top-right",
        weatherCity = "",
        weatherLat = 0.0,
        weatherLng = 0.0,
        fontFamily = "Fira Code",
        quickLinksEnabled = false,
        quickLinks = "[]",
        motdEnabled = false
    )

    private val validWeatherDto = WeatherCacheRequestDTO(
        cachedTemperature = 72,
        cachedWeatherCode = 1,
        cachedWindDirection = 180,
        cachedWindSpeed = 12.5,
        cachedWeatherDescription = "Partly cloudy",
        cachedIsDay = true
    )

    @BeforeEach
    fun setup() {
        whenever(userRepository.saveAndFlush(any<User>())).thenReturn(testUser)
    }

    // ── getConfig ─────────────────────────────────────────────────────────────

    @Test
    fun `getConfig returns DTO for valid session`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        val result = userService.getConfig(sessionId, ip)

        assert(result.username == testUser.username)
        assert(result.themeMode == testUser.themeMode)
    }

    @Test
    fun `getConfig records get config interaction`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.getConfig(sessionId, ip)

        verify(interactionService).recordGetConfig(user = userId, ip = ip)
    }

    @Test
    fun `getConfig with invalid session throws AuthException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        assertThrows<AuthException> { userService.getConfig(sessionId, ip) }
    }

    // ── updateConfig ──────────────────────────────────────────────────────────

    @Test
    fun `updateConfig saves user`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateConfig(sessionId, validDto, ip)

        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig applies config fields to user`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateConfig(sessionId, validDto, ip)

        assert(testUser.themeMode == "dark")
    }

    @Test
    fun `updateConfig records update config interaction`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateConfig(sessionId, validDto, ip)

        verify(interactionService).recordUpdateConfig(user = userId, ip = ip)
    }

    @Test
    fun `updateConfig with invalid session throws AuthException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        assertThrows<AuthException> { userService.updateConfig(sessionId, validDto, ip) }
    }

    @Test
    fun `updateConfig with invalid font family throws UserException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(fontFamily = "Comic Sans MS")

        assertThrows<UserException> { userService.updateConfig(sessionId, dto, ip) }
    }

    @Test
    fun `updateConfig with malformed quick links throws UserException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(quickLinks = "not-json")

        assertThrows<UserException> { userService.updateConfig(sessionId, dto, ip) }
    }

    @Test
    fun `updateConfig with javascript url throws UserException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(quickLinks = """[{"label":"x","url":"javascript:alert(1)"}]""")

        assertThrows<UserException> { userService.updateConfig(sessionId, dto, ip) }
    }

    @Test
    fun `updateConfig with http url succeeds`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(quickLinks = """[{"label":"Google","url":"http://google.com"}]""")

        userService.updateConfig(sessionId, dto, ip)

        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig with https url succeeds`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(quickLinks = """[{"label":"Google","url":"https://google.com"}]""")

        userService.updateConfig(sessionId, dto, ip)

        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig saves a folder of links as sent`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val links = folder(link("https://google.com"), link("http://example.com"))

        userService.updateConfig(sessionId, validDto.copy(quickLinks = links), ip)

        assert(testUser.quickLinks == links)
        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig accepts an empty folder and a full one`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val full = folder(*Array(12) { link("https://example.com/$it") })

        userService.updateConfig(sessionId, validDto.copy(quickLinks = folder()), ip)
        userService.updateConfig(sessionId, validDto.copy(quickLinks = full), ip)

        verify(userRepository, times(2)).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig rejects invalid folders`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val invalid = listOf(
            folder(link("javascript:alert(1)")),
            folder(*Array(13) { link("https://example.com/$it") }),
            folder("""{"type":"folder","children":[]}"""),
            """[{"type":"folder"}]""",
            """[{"type":"folder","url":"javascript:alert(1)","children":[]}]""",
            """[{"type":"other","url":"https://google.com"}]""",
            """[{"url":"https://google.com","children":[]}]"""
        )

        invalid.forEach {
            assertThrows<UserException>(it) { userService.updateConfig(sessionId, validDto.copy(quickLinks = it), ip) }
        }
        verify(userRepository, never()).saveAndFlush(any<User>())
    }

    @Test
    fun `updateConfig accepts quick links as the frontend's bookmark import saves them`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        // Copied from what the importer sends for a Firefox export: entity-decoded, accented, emoji
        // and non-Latin names, escaped addresses, a folder made on the import screen, and an empty one.
        val imported = """
            [{"id":"ql_1","text":"Recipes & Food","corner":"top-left","enabled":true,"type":"folder","url":"","order":0,
              "children":[{"id":"ql_2","text":"Crème brûlée 🍮","url":"https://cooking.example.com/cr%C3%A8me-br%C3%BBl%C3%A9e"},
                          {"id":"ql_3","text":"ラーメン","url":"https://cooking.example.com/ramen"}]},
             {"id":"ql_4","text":"Code","type":"folder","url":"","corner":"top-right","enabled":true,"order":1,
              "children":[{"id":"ql_5","text":"GitHub & friends","url":"https://github.com/"}]},
             {"id":"ql_6","text":"News","corner":"bottom-left","enabled":true,"url":"https://news.example.com/?a=1&b=2","order":2},
             {"id":"ql_7","text":"New folder","type":"folder","url":"","corner":"top-right","enabled":true,"order":3,"children":[]}]
        """.trimIndent()

        userService.updateConfig(sessionId, validDto.copy(quickLinks = imported), ip)

        assert(testUser.quickLinks == imported)
        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `updateConfig rejects text the database cannot hold`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        // Escaped as they arrive from the browser: a null character, and half an emoji, also in fields QuickLink lacks.
        listOf("a\\u0000b", "a\\ud83c", "\\udf6e").forEach { bad ->
            val inValue = """[{"url":"https://google.com","text":"$bad"}]"""
            val inName = """[{"url":"https://google.com","$bad":1}]"""

            listOf(inValue, inName).forEach {
                assertThrows<UserException>(it) { userService.updateConfig(sessionId, validDto.copy(quickLinks = it), ip) }
            }
        }
        verify(userRepository, never()).saveAndFlush(any<User>())
    }

    private fun link(url: String) = """{"text":"x","url":"$url"}"""

    private fun folder(vararg children: String) =
        """[{"type":"folder","text":"Work","children":[${children.joinToString(",")}]}]"""

    @Test
    fun `updateConfig does not record interaction on failure`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(quickLinks = "not-json")

        runCatching { userService.updateConfig(sessionId, dto, ip) }

        verify(interactionService, never()).recordUpdateConfig(any(), any())
    }

    @Test
    fun `updateConfig applies design, auto theme and ruler`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        val dto = validDto.copy(design = "swiss", themeAuto = true, heroShowRuler = true)

        userService.updateConfig(sessionId, dto, ip)

        assert(testUser.design == "swiss")
        assert(testUser.themeAuto)
        assert(testUser.heroShowRuler)
    }

    @Test
    fun `updateConfig keeps design, auto theme and ruler when they are omitted`() {
        testUser.design = "brutal"
        testUser.themeAuto = true
        testUser.heroShowRuler = true
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateConfig(sessionId, validDto, ip)

        assert(testUser.design == "brutal")
        assert(testUser.themeAuto)
        assert(testUser.heroShowRuler)
    }

    // ── versions ──────────────────────────────────────────────────────────────

    @Test
    fun `updateConfig accepts the version it has and returns the new one`() {
        testUser.configVersion = 4
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)
        whenever(userRepository.saveAndFlush(any<User>())).thenAnswer { testUser.apply { configVersion = 5 } }

        assert(userService.updateConfig(sessionId, validDto.copy(configVersion = 4), ip) == 5L)
    }

    @Test
    fun `updateConfig refuses an out-of-date version and changes nothing`() {
        testUser.configVersion = 4
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        assertThrows<ConfigConflictException> { userService.updateConfig(sessionId, validDto.copy(configVersion = 3), ip) }

        assert(testUser.themeMode == "light")
        verify(userRepository, never()).saveAndFlush(any<User>())
    }

    @Test
    fun `updateConfig accepts a save without a version`() {
        testUser.configVersion = 4
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateConfig(sessionId, validDto, ip)

        verify(userRepository).saveAndFlush(testUser)
    }

    @Test
    fun `getConfig includes the version`() {
        testUser.configVersion = 7
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        assert(userService.getConfig(sessionId, ip).configVersion == 7L)
    }

    // ── updateWeather ─────────────────────────────────────────────────────────

    @Test
    fun `updateWeather updates only the weather columns`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateWeather(sessionId, validWeatherDto, ip)

        verify(userRepository).updateWeather(eq(userId), eq(72), eq(1), eq(180), eq(12.5), eq("Partly cloudy"), eq(true), any())
        verify(userRepository, never()).save(any<User>())
        verify(userRepository, never()).saveAndFlush(any<User>())
    }

    @Test
    fun `updateWeather records update weather interaction`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateWeather(sessionId, validWeatherDto, ip)

        verify(interactionService).recordUpdateWeather(user = userId, ip = ip)
    }

    @Test
    fun `updateWeather with invalid session throws AuthException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        assertThrows<AuthException> { userService.updateWeather(sessionId, validWeatherDto, ip) }
    }

    @Test
    fun `updateWeather records weather history`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.updateWeather(sessionId, validWeatherDto, ip)

        verify(weatherHistoryService).recordWeatherHistory(testUser, validWeatherDto)
    }

    @Test
    fun `updateWeather does not record weather history on invalid session`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        runCatching { userService.updateWeather(sessionId, validWeatherDto, ip) }

        verify(weatherHistoryService, never()).recordWeatherHistory(any(), any())
    }

    @Test
    fun `hideQuote updates only the quote flag`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.hideQuote(sessionId, ip)

        verify(userRepository).setHideQuote(userId, true)
        verify(userRepository, never()).save(any<User>())
    }

    @Test
    fun `hideQuote records hide quote interaction`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.hideQuote(sessionId, ip)

        verify(interactionService).recordHideQuote(user = userId, ip = ip)
    }

    @Test
    fun `hideQuote with invalid session throws AuthException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        assertThrows<AuthException> { userService.hideQuote(sessionId, ip) }
    }

    @Test
    fun `unhideQuote updates only the quote flag`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.unhideQuote(sessionId, ip)

        verify(userRepository).setHideQuote(userId, false)
        verify(userRepository, never()).save(any<User>())
    }

    @Test
    fun `unhideQuote records unhide quote interaction`() {
        whenever(authService.resolveUser(sessionId, ip)).thenReturn(testUser)

        userService.unhideQuote(sessionId, ip)

        verify(interactionService).recordUnhideQuote(user = userId, ip = ip)
    }

    @Test
    fun `unhideQuote with invalid session throws AuthException`() {
        whenever(authService.resolveUser(sessionId, ip)).thenThrow(AuthException("Invalid session"))

        assertThrows<AuthException> { userService.unhideQuote(sessionId, ip) }
    }
}
