package com.LoyaltyPoints.starter.model;

import java.math.BigDecimal;

/**
 * Customer tier levels with associated bonus multipliers.
 *
 * Business Rules:
 * - NONE: 0% bonus (new customers, no loyalty status)
 * - SILVER: 15% bonus (basic loyalty tier)
 * - GOLD: 30% bonus (mid-tier loyalty status)
 * - PLATINUM: 50% bonus (highest loyalty tier)
 *
 * The multiplier is applied to base points to calculate tier bonus.
 * Example: 1000 base points × 15% = 150 tier bonus points for SILVER
 */
public enum CustomerTier {
    NONE("NONE", BigDecimal.ZERO),               // No bonus for non-loyalty customers
    SILVER("SILVER", new BigDecimal("0.15")),    // 15% bonus for silver tier
    GOLD("GOLD", new BigDecimal("0.30")),        // 30% bonus for gold tier
    PLATINUM("PLATINUM", new BigDecimal("0.50")); // 50% bonus for platinum tier

    private final String value;         // String representation for API
    private final BigDecimal multiplier; // Bonus multiplier (0.15 = 15%)

    /**
     * Constructor for enum values.
     *
     * @param value String representation
     * @param multiplier Bonus multiplier as decimal (0.15 = 15%)
     */
    CustomerTier(String value, BigDecimal multiplier) {
        this.value = value;
        this.multiplier = multiplier;
    }

    /**
     * Gets the string representation of this tier.
     *
     * @return Tier name (e.g., "SILVER")
     */
    public String getValue() {
        return value;
    }

    /**
     * Gets the bonus multiplier for this tier.
     *
     * @return Decimal multiplier (0.15 for 15% bonus)
     */
    public BigDecimal getMultiplier() {
        return multiplier;
    }

    /**
     * Converts string to CustomerTier enum (case-insensitive).
     *
     * @param value String representation (e.g., "silver", "GOLD")
     * @return Matching CustomerTier enum
     * @throws IllegalArgumentException if tier is not recognized
     */
    public static CustomerTier fromString(String value) {
        for (CustomerTier tier : CustomerTier.values()) {
            if (tier.value.equalsIgnoreCase(value)) {
                return tier;
            }
        }
        throw new IllegalArgumentException("Invalid customer tier: " + value);
    }
}