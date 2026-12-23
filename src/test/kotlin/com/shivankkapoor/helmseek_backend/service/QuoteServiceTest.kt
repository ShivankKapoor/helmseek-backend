package com.shivankkapoor.helmseek_backend.service

import com.github.benmanes.caffeine.cache.Ticker
import com.shivankkapoor.helmseek_backend.dto.QuoteDTO
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.core.env.MapPropertySource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount.once
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.time.Duration
import java.util.function.Supplier
import kotlin.test.assertEquals

class QuoteServiceTest {

    private val url = "http://quote-service.test/quote"
    private val unknown = QuoteDTO("UNKNOWN", "UNKNOWN")
    private val first = QuoteDTO("Stay hungry, stay foolish.", "Steve Jobs")
    private val second = QuoteDTO("Simplicity is prerequisite for reliability.", "Edsger Dijkstra")

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()

    /** Stands in for the clock, so expiry can be tested without waiting. */
    private var nanos = 0L
    private val quoteService = QuoteService(builder, url, Ticker { nanos })

    private fun advance(duration: Duration) {
        nanos += duration.toNanos()
    }

    private fun success(quote: QuoteDTO) = withSuccess(
        """{"quote":"${quote.quote}","author":"${quote.author}"}""",
        MediaType.APPLICATION_JSON
    )

    /** Queues one upstream call. Any call beyond those queued fails the test on verify. */
    private fun expectCall(response: ResponseCreator) {
        server.expect(once(), requestTo(url)).andRespond(response)
    }

    @Test
    fun `blank quote service URL returns UNKNOWN`() {
        val quoteService = QuoteService(RestClient.builder(), "")

        assertEquals(unknown, quoteService.getQuote())
    }

    @Test
    fun `successful response is parsed into QuoteDTO`() {
        expectCall(success(first))

        assertEquals(first, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `repeat requests are served from the cache`() {
        expectCall(success(first))

        repeat(5) { assertEquals(first, quoteService.getQuote()) }
        server.verify()
    }

    @Test
    fun `quote is still cached just before fifteen minutes`() {
        expectCall(success(first))
        quoteService.getQuote()

        advance(Duration.ofMinutes(15).minusNanos(1))

        assertEquals(first, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `quote is fetched again after fifteen minutes`() {
        expectCall(success(first))
        expectCall(success(second))
        assertEquals(first, quoteService.getQuote())

        advance(Duration.ofMinutes(15))

        assertEquals(second, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `reading the cache does not extend its lifetime`() {
        expectCall(success(first))
        expectCall(success(second))
        quoteService.getQuote()

        advance(Duration.ofMinutes(8))
        assertEquals(first, quoteService.getQuote())
        advance(Duration.ofMinutes(8))

        assertEquals(second, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `server error falls back to UNKNOWN and is not cached`() {
        expectCall(withServerError())
        expectCall(success(first))

        assertEquals(unknown, quoteService.getQuote())
        assertEquals(first, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `empty response falls back to UNKNOWN and is not cached`() {
        expectCall(withStatus(HttpStatus.NO_CONTENT))
        expectCall(success(first))

        assertEquals(unknown, quoteService.getQuote())
        assertEquals(first, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `failed refresh after expiry returns UNKNOWN and then recovers`() {
        expectCall(success(first))
        expectCall(withServerError())
        expectCall(success(second))
        quoteService.getQuote()

        advance(Duration.ofMinutes(15))

        assertEquals(unknown, quoteService.getQuote())
        assertEquals(second, quoteService.getQuote())
        server.verify()
    }

    @Test
    fun `Spring can construct the service`() {
        AnnotationConfigApplicationContext().use { context ->
            context.environment.propertySources.addFirst(
                MapPropertySource("test", mapOf("api.quoteService" to ""))
            )
            context.registerBean(RestClient.Builder::class.java, Supplier { RestClient.builder() })
            context.register(QuoteService::class.java)
            context.refresh()

            assertEquals(unknown, context.getBean(QuoteService::class.java).getQuote())
        }
    }
}
