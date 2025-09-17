package com.LoyaltyPoints.starter.service;

import com.LoyaltyPoints.starter.model.*;
import io.vertx.core.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Core business logic service for loyalty points calculation.
 *
 * This service orchestrates the complete points calculation process:
 * 1. Validates incoming requests
 * 2. Converts currencies using FX service
 * 3. Calculates base points from fare amount
 * 4. Applies tier-based bonuses
 * 5. Applies promotional bonuses
 * 6. Enforces business rules (caps, warnings)
 *
 * Business Rules:
 * - Base points = fare amount in USD (truncated to integer)
 * - Tier bonuses: NONE=0%, SILVER=15%, GOLD=30%, PLATINUM=50%
 * - Total points capped at 50,000
 * - Warnings for expiring promos and point caps
 */
public class LoyaltyPointsService {
    private static final Logger logger = LoggerFactory.getLogger(LoyaltyPointsService.class);

    // Business rule: Maximum total points that can be awarded
    private static final int MAX_TOTAL_POINTS = 50000;

    // External services for currency conversion and promo validation
    private final FxService fxService;
    private final PromoService promoService;

    /**
     * Constructor with dependency injection.
     *
     * @param fxService Service for currency conversion with retry logic
     * @param promoService Service for promotional code validation
     */
    public LoyaltyPointsService(FxService fxService, PromoService promoService) {
        this.fxService = fxService;
        this.promoService = promoService;
    }

    /**
     * Main entry point for loyalty points calculation.
     *
     * This method orchestrates the complete calculation pipeline:
     * 1. Validates the incoming request
     * 2. Converts fare amount to USD if needed
     * 3. Calculates all points (base + tier bonus + promo bonus)
     * 4. Applies business rules and generates warnings
     *
     * @param request The points calculation request
     * @return Future containing the complete points response
     */
    public Future<PointsResponse> calculatePoints(PointsRequest request) {
        return validateRequest(request)                     // Step 1: Validate input
            .compose(v -> convertToUsd(request))            // Step 2: Convert to USD
            .compose(usdAmount -> calculateAllPoints(request, usdAmount))  // Step 3: Calculate points
            .onSuccess(response -> logger.info("Calculated points for request: basePoints={}, totalPoints={}",
                response.getBasePoints(), response.getTotalPoints()))
            .onFailure(throwable -> logger.error("Failed to calculate points", throwable));
    }

    /**
     * Validates the incoming points calculation request.
     *
     * Validation rules:
     * - Fare amount must be positive
     * - Currency must be a supported 3-letter code
     * - Cabin class must be valid enum value
     * - Customer tier must be valid enum value
     * - Promo code is optional
     *
     * @param request The request to validate
     * @return Future that succeeds if valid, fails with IllegalArgumentException if invalid
     */
    private Future<Void> validateRequest(PointsRequest request) {
        List<String> errors = new ArrayList<>();

        // Validate fare amount - must be positive
        if (request.getFareAmount() == null || request.getFareAmount().compareTo(BigDecimal.ZERO) <= 0) {
            errors.add("Fare amount must be greater than 0");
        }

        // Validate currency - must be present and supported
        if (request.getCurrency() == null || request.getCurrency().trim().isEmpty()) {
            errors.add("Currency is required");
        } else if (!isValidCurrency(request.getCurrency())) {
            errors.add("Invalid currency: " + request.getCurrency());
        }

        // Validate cabin class - must be valid enum value
        if (request.getCabinClass() == null || request.getCabinClass().trim().isEmpty()) {
            errors.add("Cabin class is required");
        } else {
            try {
                CabinClass.fromString(request.getCabinClass());
            } catch (IllegalArgumentException e) {
                errors.add("Invalid cabin class: " + request.getCabinClass());
            }
        }

        // Validate customer tier - must be valid enum value
        if (request.getCustomerTier() == null || request.getCustomerTier().trim().isEmpty()) {
            errors.add("Customer tier is required");
        } else {
            try {
                CustomerTier.fromString(request.getCustomerTier());
            } catch (IllegalArgumentException e) {
                errors.add("Invalid customer tier: " + request.getCustomerTier());
            }
        }

        // If any validation errors, fail the future
        if (!errors.isEmpty()) {
            String errorMessage = String.join(", ", errors);
            logger.warn("Validation failed: {}", errorMessage);
            return Future.failedFuture(new IllegalArgumentException(errorMessage));
        }

        return Future.succeededFuture();
    }

    /**
     * Converts fare amount to USD using the FX service.
     *
     * If the request is already in USD, returns the original amount.
     * Otherwise, fetches exchange rate from FX service and performs conversion.
     * The FX service includes retry logic and fallback rates for resilience.
     *
     * @param request The points request containing fare amount and currency
     * @return Future containing the fare amount converted to USD
     */
    private Future<BigDecimal> convertToUsd(PointsRequest request) {
        // If already in USD, no conversion needed
        if ("USD".equalsIgnoreCase(request.getCurrency())) {
            return Future.succeededFuture(request.getFareAmount());
        }

        // Get exchange rate and perform conversion
        return fxService.getExchangeRate(request.getCurrency(), "USD")
            .map(exchangeRate -> {
                // Convert and round to 2 decimal places for currency precision
                BigDecimal usdAmount = request.getFareAmount().multiply(exchangeRate)
                    .setScale(2, RoundingMode.HALF_UP);
                logger.debug("Converted {} {} to {} USD at rate {}",
                    request.getFareAmount(), request.getCurrency(), usdAmount, exchangeRate);
                return usdAmount;
            });
    }

    /**
     * Calculates all points components and assembles the final response.
     *
     * This method:
     * 1. Fetches promo information (with timeout/fallback handling)
     * 2. Calculates base points from USD amount
     * 3. Calculates tier bonus based on customer tier
     * 4. Calculates promo bonus if applicable
     * 5. Applies the 50,000 points cap
     * 6. Generates warnings for caps and expiring promos
     *
     * @param request The original request for tier/promo information
     * @param usdAmount The fare amount converted to USD
     * @return Future containing the complete points response
     */
    private Future<PointsResponse> calculateAllPoints(PointsRequest request, BigDecimal usdAmount) {
        return promoService.getPromoInfo(request.getPromoCode())
            .map(promoInfo -> {
                // Calculate base points from USD amount (truncated to integer)
                int basePoints = calculateBasePoints(usdAmount);

                // Apply tier-based bonus multiplier
                CustomerTier tier = CustomerTier.fromString(request.getCustomerTier());
                int tierBonus = calculateTierBonus(basePoints, tier);

                // Apply promotional bonus if valid promo code
                int promoBonus = calculatePromoBonus(basePoints, promoInfo);

                // Calculate total before applying business rules
                int totalPointsBeforeCap = basePoints + tierBonus + promoBonus;

                // Apply 50,000 points cap business rule
                int totalPoints = Math.min(totalPointsBeforeCap, MAX_TOTAL_POINTS);

                // Calculate effective exchange rate for response
                BigDecimal effectiveFxRate = calculateEffectiveFxRate(request, usdAmount);

                // Generate warnings for expiring promos and point caps
                List<String> warnings = generateWarnings(promoInfo, totalPointsBeforeCap, totalPoints);

                return new PointsResponse(basePoints, tierBonus, promoBonus, totalPoints, effectiveFxRate, warnings);
            });
    }

    /**
     * Calculates base points from USD fare amount.
     *
     * Business rule: Base points = USD amount truncated to integer
     * (e.g., $1234.56 = 1234 points)
     *
     * @param usdAmount Fare amount in USD
     * @return Base points (integer)
     */
    private int calculateBasePoints(BigDecimal usdAmount) {
        return usdAmount.intValue();
    }

    /**
     * Calculates tier-based bonus points.
     *
     * Business rules:
     * - NONE: 0% bonus
     * - SILVER: 15% bonus
     * - GOLD: 30% bonus
     * - PLATINUM: 50% bonus
     *
     * @param basePoints Base points to apply multiplier to
     * @param tier Customer tier level
     * @return Tier bonus points (rounded to nearest integer)
     */
    private int calculateTierBonus(int basePoints, CustomerTier tier) {
        // No bonus for NONE tier
        if (tier == CustomerTier.NONE) {
            return 0;
        }

        // Apply tier multiplier and round to nearest integer
        BigDecimal bonus = BigDecimal.valueOf(basePoints)
            .multiply(tier.getMultiplier())
            .setScale(0, RoundingMode.HALF_UP);

        return bonus.intValue();
    }

    /**
     * Calculates promotional bonus points.
     *
     * Bonus is only applied if:
     * - Promo code is valid and active
     * - Promo has not expired
     * - Multiplier is specified
     *
     * @param basePoints Base points to apply promo multiplier to
     * @param promoInfo Promotional information from promo service
     * @return Promotional bonus points (rounded to nearest integer)
     */
    private int calculatePromoBonus(int basePoints, PromoInfo promoInfo) {
        // No bonus if promo is invalid, inactive, or has no multiplier
        if (promoInfo == null || !promoInfo.isActive() || promoInfo.getMultiplier() == null) {
            return 0;
        }

        // Apply promo multiplier and round to nearest integer
        BigDecimal bonus = BigDecimal.valueOf(basePoints)
            .multiply(promoInfo.getMultiplier())
            .setScale(0, RoundingMode.HALF_UP);

        return bonus.intValue();
    }

    private BigDecimal calculateEffectiveFxRate(PointsRequest request, BigDecimal usdAmount) {
        if ("USD".equalsIgnoreCase(request.getCurrency())) {
            return BigDecimal.ONE;
        }

        if (usdAmount.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE;
        }

        return usdAmount.divide(request.getFareAmount(), 4, RoundingMode.HALF_UP);
    }

    private List<String> generateWarnings(PromoInfo promoInfo, int totalPointsBeforeCap, int totalPoints) {
        List<String> warnings = new ArrayList<>();

        warnings.addAll(promoService.generateWarnings(promoInfo));

        if (totalPointsBeforeCap > totalPoints) {
            warnings.add("POINTS_CAPPED_AT_" + MAX_TOTAL_POINTS);
        }

        return warnings;
    }

    private boolean isValidCurrency(String currency) {
        return currency != null &&
               currency.length() == 3 &&
               currency.matches("^[A-Z]{3}$") &&
               isKnownCurrency(currency);
    }

    private boolean isKnownCurrency(String currency) {
        return switch (currency.toUpperCase()) {
            case "USD", "EUR", "GBP", "JPY", "CAD", "AUD", "CHF", "CNY", "SEK", "NZD" -> true;
            default -> false;
        };
    }
}