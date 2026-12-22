package com.shivankkapoor.helmseek_backend.repository

import com.shivankkapoor.helmseek_backend.model.User
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import tools.jackson.databind.json.JsonMapper
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The User mapping against a real PostgreSQL built from schema.sql, which mocks can't check.
 * Runs when TEST_DB_URL is set, as the pipelines do, and is skipped otherwise. Use a throwaway
 * database: the schema is loaded into it.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
@DataJpaTest(properties = ["spring.sql.init.mode=always", "spring.sql.init.schema-locations=file:schema.sql"])
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryDatabaseTest {

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun database(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { System.getenv("TEST_DB_URL") }
            registry.add("spring.datasource.username") { System.getenv("TEST_DB_USERNAME") }
            registry.add("spring.datasource.password") { System.getenv("TEST_DB_PASSWORD") }
        }
    }

    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var entityManager: EntityManager

    private val json = JsonMapper.builder().build()

    // Every field the frontend saves, most of which the QuickLink class doesn't have.
    private val links = """
        [{"id":"ql_1","text":"Crème 🍮 \"quoted\"","url":"https://a.example/?a=1&b=2","corner":"bottom-right","enabled":true,"order":0},
         {"id":"ql_2","text":"ラーメン","type":"folder","url":"","corner":"top-left","enabled":false,"order":1,
          "children":[{"id":"ql_3","text":"Back\\slash","url":"https://b.example/"}]}]
    """.trimIndent()

    private fun newUser(quickLinks: String? = null): UUID {
        val id = UUID.randomUUID()
        val user = User(id = id, username = "test-$id")
        quickLinks?.let { user.quickLinks = it }
        userRepository.saveAndFlush(user)
        entityManager.clear()
        return id
    }

    private fun read(id: UUID): User {
        entityManager.clear()
        return userRepository.findById(id).orElseThrow()
    }

    @Test
    fun `quick links are stored as jsonb`() {
        val id = newUser(links)

        val type = entityManager
            .createNativeQuery("SELECT CAST(pg_typeof(quick_links) AS text) FROM users WHERE id = :id")
            .setParameter("id", id)
            .singleResult

        assert(type == "jsonb")
    }

    @Test
    fun `quick links come back with every field`() {
        val stored = read(newUser(links)).quickLinks

        assert(json.readTree(stored) == json.readTree(links)) { stored }
    }

    @Test
    fun `a new user starts with no quick links at version 0`() {
        val user = read(newUser())

        assert(user.quickLinks == "[]")
        assert(user.configVersion == 0L)
    }

    @Test
    fun `changed quick links are saved and move the version on`() {
        val id = newUser()

        read(id).quickLinks = links
        entityManager.flush()

        val user = read(id)
        assert(json.readTree(user.quickLinks) == json.readTree(links))
        assert(user.configVersion == 1L)
    }

    @Test
    fun `saving the same quick links again leaves the version alone`() {
        val id = newUser(links)

        val user = read(id)
        user.quickLinks = String(user.quickLinks.toCharArray())
        entityManager.flush()

        assert(read(id).configVersion == 0L)
    }

    @Test
    fun `a save from an out-of-date copy is refused by the database`() {
        val id = newUser()
        val stale = read(id)
        entityManager.detach(stale)
        read(id).themeMode = "dark"
        entityManager.flush()
        entityManager.clear()

        stale.design = "swiss"
        assertThrows<Exception> { userRepository.saveAndFlush(stale) }
    }

    @Test
    fun `weather and quote updates leave the quick links and version alone`() {
        val id = newUser(links)

        userRepository.updateWeather(id, 71, 0, 90, 2.5, "Clear", true, OffsetDateTime.now())
        userRepository.setHideQuote(id, true)

        val user = read(id)
        assert(user.cachedTemperature == 71 && user.hideQuote)
        assert(user.configVersion == 0L)
        assert(json.readTree(user.quickLinks) == json.readTree(links))
    }

    @Test
    fun `the database refuses text that isn't JSON`() {
        assertThrows<Exception> { newUser("[not json") }
    }
}
