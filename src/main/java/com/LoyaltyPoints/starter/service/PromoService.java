package com.LoyaltyPoints.starter.service;

import com.LoyaltyPoints.starter.model.PromoInfo;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.client.WebClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for promotional code validation and bonus calculation.
 *
 * This service provides resilient promotional code lookup with:
 * - HTTP client for external promo service integration
 * - Timeout handling to prevent hanging requests
 * - In-memory caching to reduce external service calls
 * - Fallback codes when external service is unavailable
 * - Expiry warnings for promotions nearing expiration
 *
 * Resilience Patterns:
 * - Timeout: 5 seconds per request to prevent hanging
 * - Cache: In-memory storage for frequently used promo codes
 * - Fallback: Built-in promo codes when service is down
 * - Warnings: Alerts for promos expiring within 7 days
 */
public class PromoService {
    private static final Logger logger = LoggerFactory.getLogger(PromoService.class);

    // HTTP client for external promo service calls
    private final WebClient webClient;
    private final String promoServiceUrl;
    private final long timeoutMs;

    // In-memory cache for promotional codes
    private final Map<String, PromoInfo> promoCache = new ConcurrentHashMap<>();

    public PromoService(Vertx vertx, String promoServiceUrl) {
        this(vertx, promoServiceUrl, 5000);
    }

    public PromoService(Vertx vertx, String promoServiceUrl, long timeoutMs) {
        this.webClient = WebClient.create(vertx);
        this.promoServiceUrl = promoServiceUrl;
        this.timeoutMs = timeoutMs;

        populateDefaultPromos();
    }

    public Future<PromoInfo> getPromoInfo(String promoCode) {
        if (promoCode == null || promoCode.trim().isEmpty()) {
            return Future.succeededFuture(createDefaultPromo());
        }

        PromoInfo cachedPromo = promoCache.get(promoCode);
        if (cachedPromo != null) {
            logger.debug("Using cached promo info for code: {}", promoCode);
            return Future.succeededFuture(cachedPromo);
        }

        return fetchPromoInfo(promoCode);
    }

    public List<String> generateWarnings(PromoInfo promoInfo) {
        List<String> warnings = new ArrayList<>();

        if (promoInfo == null || !promoInfo.isActive()) {
            return warnings;
        }

        if (promoInfo.getExpiryDate() != null) {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime expiryDate = promoInfo.getExpiryDate();

            if (expiryDate.isBefore(now.plusDays(7))) {
                warnings.add("PROMO_EXPIRES_SOON");
            }

            if (expiryDate.isBefore(now.plusDays(1))) {
                warnings.add("PROMO_EXPIRES_TODAY");
            }
        }

        return warnings;
    }

    private Future<PromoInfo> fetchPromoInfo(String promoCode) {
        return webClient
            .getAbs(promoServiceUrl + "/promo/" + promoCode)
            .timeout(timeoutMs)
            .send()
            .map(response -> {
                if (response.statusCode() == 200) {
                    JsonObject body = response.bodyAsJsonObject();
                    PromoInfo promoInfo = parsePromoInfo(body);
                    promoCache.put(promoCode, promoInfo);
                    logger.info("Fetched promo info for code: {}", promoCode);
                    return promoInfo;
                } else if (response.statusCode() == 404) {
                    PromoInfo defaultPromo = createDefaultPromo();
                    logger.warn("Promo code not found: {}, using default", promoCode);
                    return defaultPromo;
                } else {
                    throw new RuntimeException("Promo service error: " + response.statusCode() + " " + response.statusMessage());
                }
            })
            .recover(throwable -> {
                logger.warn("Promo service call failed for code {}: {}", promoCode, throwable.getMessage());
                PromoInfo fallbackPromo = getFallbackPromo(promoCode);
                logger.info("Using fallback promo for code: {}", promoCode);
                return Future.succeededFuture(fallbackPromo);
            });
    }

    private PromoInfo parsePromoInfo(JsonObject json) {
        String promoCode = json.getString("promoCode");
        BigDecimal multiplier = new BigDecimal(json.getString("multiplier", "0.0"));
        String expiryDateStr = json.getString("expiryDate");
        boolean active = json.getBoolean("active", false);

        LocalDateTime expiryDate = null;
        if (expiryDateStr != null && !expiryDateStr.isEmpty()) {
            expiryDate = LocalDateTime.parse(expiryDateStr, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }

        return new PromoInfo(promoCode, multiplier, expiryDate, active);
    }

    private PromoInfo getFallbackPromo(String promoCode) {
        PromoInfo cachedPromo = promoCache.get(promoCode);
        if (cachedPromo != null) {
            return cachedPromo;
        }

        return getDefaultPromoByCode(promoCode);
    }

    private PromoInfo createDefaultPromo() {
        return new PromoInfo(null, BigDecimal.ZERO, null, false);
    }

    private PromoInfo getDefaultPromoByCode(String promoCode) {
        return switch (promoCode.toUpperCase()) {
            case "SUMMER25" -> new PromoInfo("SUMMER25", new BigDecimal("0.25"),
                LocalDateTime.of(2025, 9, 30, 23, 59, 59), true);
            case "WINTER20" -> new PromoInfo("WINTER20", new BigDecimal("0.20"),
                LocalDateTime.of(2025, 12, 31, 23, 59, 59), true);
            case "EXPIRED10" -> new PromoInfo("EXPIRED10", new BigDecimal("0.10"),
                LocalDateTime.of(2024, 1, 1, 0, 0, 0), false);
            default -> createDefaultPromo();
        };
    }

    private void populateDefaultPromos() {
        promoCache.put("SUMMER25", new PromoInfo("SUMMER25", new BigDecimal("0.25"),
            LocalDateTime.of(2025, 9, 30, 23, 59, 59), true));

        promoCache.put("WINTER20", new PromoInfo("WINTER20", new BigDecimal("0.20"),
            LocalDateTime.of(2025, 12, 31, 23, 59, 59), true));

        promoCache.put("NEAREXPIRY", new PromoInfo("NEAREXPIRY", new BigDecimal("0.15"),
            LocalDateTime.now().plusDays(3), true));

        promoCache.put("EXPIRED10", new PromoInfo("EXPIRED10", new BigDecimal("0.10"),
            LocalDateTime.of(2024, 1, 1, 0, 0, 0), false));
    }

    public void close() {
        if (webClient != null) {
            webClient.close();
        }
    }
}