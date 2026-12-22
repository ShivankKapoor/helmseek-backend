package com.shivankkapoor.helmseek_backend.repository

import com.shivankkapoor.helmseek_backend.model.User
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.util.UUID

interface UserRepository : JpaRepository<User, UUID> {

    @Modifying
    @Query("UPDATE User u SET u.hideQuote = false WHERE u.hideQuote = true")
    fun resetHideQuote(): Int

    // These update their own columns only, and leave the settings version alone.

    @Transactional
    @Modifying
    @Query("UPDATE User u SET u.hideQuote = :hidden WHERE u.id = :id")
    fun setHideQuote(id: UUID, hidden: Boolean): Int

    @Transactional
    @Modifying
    @Query(
        """UPDATE User u SET u.cachedTemperature = :temperature, u.cachedWeatherCode = :weatherCode,
        u.cachedWindDirection = :windDirection, u.cachedWindSpeed = :windSpeed,
        u.cachedWeatherDescription = :description, u.cachedIsDay = :isDay, u.lastWeatherUpdate = :updatedAt
        WHERE u.id = :id"""
    )
    fun updateWeather(
        id: UUID,
        temperature: Int?,
        weatherCode: Int?,
        windDirection: Int?,
        windSpeed: Double?,
        description: String?,
        isDay: Boolean?,
        updatedAt: OffsetDateTime
    ): Int
}
