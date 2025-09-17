package com.LoyaltyPoints.starter.service;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.client.WebClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Foreign Exchange (FX) Service for currency conversion.
 *
 * This service provides resilient currency exchange rate lookup with:
 * - HTTP client for external FX service integration
 * - Retry logic with exponential backoff for failed requests
 * - In-memory caching to reduce external service calls
 * - Fallback rates when external service is unavailable
 * - Default exchange rates for common currency pairs
 *
 * Resilience Patterns:
 * - Retries: 3 attempts with 1-second delay
 * - Timeout: 5 seconds per request
 * - Cache: In-memory storage to avoid repeated calls
 * - Fallback: Default rates when service is down
 */
public class FxService {
    private static final Logger logger = LoggerFactory.getLogger(FxService.class);

    // HTTP client for external FX service calls
    private final WebClient webClient;
    private final String fxServiceUrl;

    // Resilience configuration
    private final int maxRetries;
    private final long retryDelayMs;

    // In-memory cache for exchange rates (format: "FROM_TO" -> rate)
    private final Map<String, BigDecimal> exchangeRateCache = new ConcurrentHashMap<>();

    /**
     * Constructor with default resilience settings.
     *
     * @param vertx Vert.x instance for HTTP client creation
     * @param fxServiceUrl Base URL of the external FX service
     */
    public FxService(Vertx vertx, String fxServiceUrl) {
        this(vertx, fxServiceUrl, 3, 1000);  // 3 retries, 1 second delay
    }

    /**
     * Constructor with configurable resilience settings.
     *
     * @param vertx Vert.x instance for HTTP client creation
     * @param fxServiceUrl Base URL of the external FX service
     * @param maxRetries Maximum number of retry attempts
     * @param retryDelayMs Delay between retry attempts in milliseconds
     */
    public FxService(Vertx vertx, String fxServiceUrl, int maxRetries, long retryDelayMs) {
        this.webClient = WebClient.create(vertx);
        this.fxServiceUrl = fxServiceUrl;
        this.maxRetries = maxRetries;
        this.retryDelayMs = retryDelayMs;

        // Pre-populate cache with common exchange rates for fallback
        populateDefaultRates();
    }

    /**
     * Gets exchange rate from one currency to another.
     *
     * Process:
     * 1. Handle USD-to-USD case (rate = 1.0)
     * 2. Check in-memory cache first
     * 3. If not cached, fetch from external service with retry logic
     * 4. If external service fails, use fallback rates
     *
     * @param fromCurrency Source currency code (e.g., "EUR")
     * @param toCurrency Target currency code (e.g., "USD")
     * @return Future containing the exchange rate
     */
    public Future<BigDecimal> getExchangeRate(String fromCurrency, String toCurrency) {
        // Handle same currency conversion
        if ("USD".equals(fromCurrency) && "USD".equals(toCurrency)) {
            return Future.succeededFuture(BigDecimal.ONE);
        }

        // Check cache first to avoid external service calls
        String cacheKey = fromCurrency + "_" + toCurrency;
        BigDecimal cachedRate = exchangeRateCache.get(cacheKey);
        if (cachedRate != null) {
            logger.debug("Using cached exchange rate for {}: {}", cacheKey, cachedRate);
            return Future.succeededFuture(cachedRate);
        }

        // Fetch from external service with retry logic
        return fetchExchangeRateWithRetry(fromCurrency, toCurrency, 0);
    }

    private Future<BigDecimal> fetchExchangeRateWithRetry(String fromCurrency, String toCurrency, int attempt) {
        return webClient
            .getAbs(fxServiceUrl + "/rate")
            .addQueryParam("from", fromCurrency)
            .addQueryParam("to", toCurrency)
            .timeout(5000)
            .send()
            .map(response -> {
                if (response.statusCode() == 200) {
                    JsonObject body = response.bodyAsJsonObject();
                    BigDecimal rate = new BigDecimal(body.getString("rate"));
                    String cacheKey = fromCurrency + "_" + toCurrency;
                    exchangeRateCache.put(cacheKey, rate);
                    logger.info("Fetched exchange rate for {}: {}", cacheKey, rate);
                    return rate;
                } else {
                    throw new RuntimeException("FX service error: " + response.statusCode() + " " + response.statusMessage());
                }
            })
            .recover(throwable -> {
                logger.warn("FX service call failed (attempt {}/{}): {}", attempt + 1, maxRetries + 1, throwable.getMessage());

                if (attempt < maxRetries) {
                    return Future.<Void>future(promise -> {
                        Vertx.currentContext().owner().setTimer(retryDelayMs, id -> promise.complete());
                    }).compose(v -> fetchExchangeRateWithRetry(fromCurrency, toCurrency, attempt + 1));
                } else {
                    BigDecimal fallbackRate = getFallbackRate(fromCurrency, toCurrency);
                    logger.warn("Using fallback rate for {}_{}: {}", fromCurrency, toCurrency, fallbackRate);
                    return Future.succeededFuture(fallbackRate);
                }
            });
    }

    private BigDecimal getFallbackRate(String fromCurrency, String toCurrency) {
        String cacheKey = fromCurrency + "_" + toCurrency;
        BigDecimal fallbackRate = exchangeRateCache.get(cacheKey);
        if (fallbackRate != null) {
            return fallbackRate;
        }

        return getDefaultRate(fromCurrency, toCurrency);
    }

    private BigDecimal getDefaultRate(String fromCurrency, String toCurrency) {
        if ("USD".equals(toCurrency)) {
            return BigDecimal.ONE;
        }

        return switch (toCurrency) {
            case "EUR" -> new BigDecimal("0.92");
            case "GBP" -> new BigDecimal("0.79");
            case "JPY" -> new BigDecimal("148.50");
            case "CAD" -> new BigDecimal("1.35");
            case "AUD" -> new BigDecimal("1.52");
            default -> new BigDecimal("1.00");
        };
    }

    private void populateDefaultRates() {
        exchangeRateCache.put("USD_EUR", new BigDecimal("0.92"));
        exchangeRateCache.put("USD_GBP", new BigDecimal("0.79"));
        exchangeRateCache.put("USD_JPY", new BigDecimal("148.50"));
        exchangeRateCache.put("USD_CAD", new BigDecimal("1.35"));
        exchangeRateCache.put("USD_AUD", new BigDecimal("1.52"));
        exchangeRateCache.put("EUR_USD", new BigDecimal("1.087"));
        exchangeRateCache.put("GBP_USD", new BigDecimal("1.266"));
        exchangeRateCache.put("JPY_USD", new BigDecimal("0.0067"));
        exchangeRateCache.put("CAD_USD", new BigDecimal("0.741"));
        exchangeRateCache.put("AUD_USD", new BigDecimal("0.658"));
    }

    public void close() {
        if (webClient != null) {
            webClient.close();
        }
    }
}
