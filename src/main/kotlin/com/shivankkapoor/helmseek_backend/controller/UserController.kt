package com.shivankkapoor.helmseek_backend.controller

import com.shivankkapoor.helmseek_backend.dto.QuoteDTO
import com.shivankkapoor.helmseek_backend.dto.UserConfigDTO
import com.shivankkapoor.helmseek_backend.dto.request.WeatherCacheRequestDTO
import com.shivankkapoor.helmseek_backend.dto.response.ConfigVersionDTO
import com.shivankkapoor.helmseek_backend.service.AuthException
import com.shivankkapoor.helmseek_backend.service.AuthService
import com.shivankkapoor.helmseek_backend.service.ConfigConflictException
import com.shivankkapoor.helmseek_backend.service.IpService
import com.shivankkapoor.helmseek_backend.service.QuoteService
import com.shivankkapoor.helmseek_backend.service.UserException
import com.shivankkapoor.helmseek_backend.service.UserService
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/user")
class UserController(
    private val userService: UserService,
    private val ipService: IpService,
    private val authService: AuthService
) {
    companion object {
        private val log = LoggerFactory.getLogger(UserController::class.java)
    }

    @GetMapping("/config")
    fun getConfig(request: HttpServletRequest): ResponseEntity<UserConfigDTO> {
        val sessionId = authService.extractSessionId(request) ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        val ip = ipService.getClientIp(request)
        return try {
            val config = userService.getConfig(sessionId, ip)
            log.debug("Config fetched ip={}", ip)
            ResponseEntity.ok(config)
        } catch (e: AuthException) {
            ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
    }

    @PostMapping("/config")
    fun updateConfig(@Valid @RequestBody body: UserConfigDTO, request: HttpServletRequest): ResponseEntity<Any> {
        val sessionId = authService.extractSessionId(request) ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        val ip = ipService.getClientIp(request)
        return try {
            val version = userService.updateConfig(sessionId, body, ip)
            log.info("Config updated ip={}", ip)
            ResponseEntity.ok(ConfigVersionDTO(version))
        } catch (e: AuthException) {
            ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        } catch (e: UserException) {
            ResponseEntity.badRequest().build()
        } catch (e: ConfigConflictException) {
            conflict(sessionId, ip)
        } catch (e: OptimisticLockingFailureException) {
            // Another save landed between this one's read and write.
            conflict(sessionId, ip)
        }
    }

    /** 409 with the current settings, for the page to reapply its changes to. */
    private fun conflict(sessionId: String, ip: String): ResponseEntity<Any> =
        ResponseEntity.status(HttpStatus.CONFLICT).body(userService.currentConfig(sessionId, ip))

    @PostMapping("/weather")
    fun updateWeather(@Valid @RequestBody body: WeatherCacheRequestDTO, request: HttpServletRequest): ResponseEntity<Void> {
        val sessionId = authService.extractSessionId(request) ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        val ip = ipService.getClientIp(request)
        return try {
            userService.updateWeather(sessionId, body, ip)
            log.debug("Weather updated ip={}", ip)
            ResponseEntity.ok().build()
        } catch (e: AuthException) {
            ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
    }
}
