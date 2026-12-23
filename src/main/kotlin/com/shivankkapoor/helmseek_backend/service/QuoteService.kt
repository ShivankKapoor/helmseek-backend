package com.shivankkapoor.helmseek_backend.service

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Ticker
import com.shivankkapoor.helmseek_backend.dto.QuoteDTO
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.time.Duration

@Service
class QuoteService(
    restClientBuilder: RestClient.Builder,
    private val quoteServiceURL: String,
    ticker: Ticker
) {
    @Autowired
    constructor(
        restClientBuilder: RestClient.Builder,
        @Value("\${api.quoteService}") quoteServiceURL: String
    ) : this(restClientBuilder, quoteServiceURL, Ticker.systemTicker())

    companion object {
        private val log = LoggerFactory.getLogger(QuoteService::class.java)

        /** How long a fetched quote is served before asking the quote service again. */
        private val CACHE_TTL: Duration = Duration.ofMinutes(15)
    }

    // Everyone gets the same quote, so there is only ever one entry.
    private val quoteCache = Caffeine.newBuilder()
        .expireAfterWrite(CACHE_TTL)
        .ticker(ticker)
        .build<String, QuoteDTO>()

    private val quoteClient = restClientBuilder.baseUrl(quoteServiceURL).build()

    fun getQuote(): QuoteDTO{
        if (quoteServiceURL.isBlank()){
            return QuoteDTO("UNKNOWN", "UNKNOWN")
        }
        quoteCache.getIfPresent(quoteServiceURL)?.let { return it }
        // Only a real quote is cached, so a failure is retried on the next request.
        return try {
            quoteClient.get().retrieve().body(QuoteDTO::class.java)
                ?.also { quoteCache.put(quoteServiceURL, it) }
                ?: QuoteDTO("UNKNOWN", "UNKNOWN")
        }catch (e: RestClientException) {
            log.error(e.message, e)
            return QuoteDTO("UNKNOWN", "UNKNOWN")
        }
    }
}
