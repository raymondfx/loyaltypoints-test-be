package com.LoyaltyPoints.starter.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

/**
 * Response model for loyalty points calculation results.
 *
 * This class provides a complete breakdown of the points calculation:
 * - basePoints: Points from fare amount in USD (truncated to integer)
 * - tierBonus: Bonus points from customer tier (15%, 30%, 50%)
 * - promoBonus: Bonus points from promotional codes
 * - totalPoints: Sum of all points, capped at 50,000
 * - effectiveFxRate: Exchange rate used for currency conversion
 * - warnings: Array of warning messages (promo expiry, caps, etc.)
 *
 * Example JSON:
 * {
 *   "basePoints": 1234,
 *   "tierBonus": 185,
 *   "promoBonus": 308,
 *   "totalPoints": 1727,
 *   "effectiveFxRate": 1.087,
 *   "warnings": ["PROMO_EXPIRES_SOON"]
 * }
 */
public class PointsResponse {
    @JsonProperty("basePoints")    // Points from fare amount
    private int basePoints;

    @JsonProperty("tierBonus")     // Tier-based bonus points
    private int tierBonus;

    @JsonProperty("promoBonus")    // Promotional bonus points
    private int promoBonus;

    @JsonProperty("totalPoints")   // Total points (capped at 50,000)
    private int totalPoints;

    @JsonProperty("effectiveFxRate") // FX rate used for conversion
    private BigDecimal effectiveFxRate;

    @JsonProperty("warnings")      // Warning messages array
    private List<String> warnings;

    public PointsResponse() {
    }

    public PointsResponse(int basePoints, int tierBonus, int promoBonus, int totalPoints,
                         BigDecimal effectiveFxRate, List<String> warnings) {
        this.basePoints = basePoints;
        this.tierBonus = tierBonus;
        this.promoBonus = promoBonus;
        this.totalPoints = totalPoints;
        this.effectiveFxRate = effectiveFxRate;
        this.warnings = warnings;
    }

    public int getBasePoints() {
        return basePoints;
    }

    public void setBasePoints(int basePoints) {
        this.basePoints = basePoints;
    }

    public int getTierBonus() {
        return tierBonus;
    }

    public void setTierBonus(int tierBonus) {
        this.tierBonus = tierBonus;
    }

    public int getPromoBonus() {
        return promoBonus;
    }

    public void setPromoBonus(int promoBonus) {
        this.promoBonus = promoBonus;
    }

    public int getTotalPoints() {
        return totalPoints;
    }

    public void setTotalPoints(int totalPoints) {
        this.totalPoints = totalPoints;
    }

    public BigDecimal getEffectiveFxRate() {
        return effectiveFxRate;
    }

    public void setEffectiveFxRate(BigDecimal effectiveFxRate) {
        this.effectiveFxRate = effectiveFxRate;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }
}