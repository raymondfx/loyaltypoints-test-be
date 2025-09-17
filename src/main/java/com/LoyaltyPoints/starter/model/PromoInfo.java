package com.LoyaltyPoints.starter.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Promotional information model for bonus point calculations.
 *
 * This class represents promotional campaigns and their associated bonuses:
 * - promoCode: Unique identifier for the promotion (e.g., "SUMMER25")
 * - multiplier: Bonus multiplier as decimal (0.25 = 25% bonus)
 * - expiryDate: When the promotion expires (optional)
 * - active: Whether the promotion is currently valid
 *
 * Business Logic:
 * - Promo bonus = base points × multiplier (if active and not expired)
 * - Warnings generated for promos expiring within 7 days
 * - Inactive or expired promos result in zero bonus
 *
 * Example Usage:
 * - "SUMMER25" with 0.25 multiplier = 25% bonus on base points
 * - 1000 base points × 0.25 = 250 promo bonus points
 *
 * Integration:
 * - Fetched from external promo service with timeout handling
 * - Cached in-memory to reduce external service calls
 * - Fallback to built-in promo codes when service unavailable
 */
public class PromoInfo {
    private String promoCode;           // Unique promotion identifier
    private BigDecimal multiplier;      // Bonus multiplier (0.25 = 25%)
    private LocalDateTime expiryDate;   // When promotion expires (optional)
    private boolean active;             // Whether promotion is currently valid

    /**
     * Default constructor for JSON deserialization and frameworks.
     */
    public PromoInfo() {
    }

    /**
     * Constructor with all fields for programmatic creation.
     *
     * @param promoCode Unique promotion identifier (e.g., "SUMMER25")
     * @param multiplier Bonus multiplier as decimal (e.g., 0.25 for 25%)
     * @param expiryDate When the promotion expires (null for no expiry)
     * @param active Whether the promotion is currently valid
     */
    public PromoInfo(String promoCode, BigDecimal multiplier, LocalDateTime expiryDate, boolean active) {
        this.promoCode = promoCode;
        this.multiplier = multiplier;
        this.expiryDate = expiryDate;
        this.active = active;
    }

    /**
     * Gets the promotion code identifier.
     *
     * @return Promotion code (e.g., "SUMMER25", null if no promo)
     */
    public String getPromoCode() {
        return promoCode;
    }

    /**
     * Sets the promotion code identifier.
     *
     * @param promoCode Promotion code to set
     */
    public void setPromoCode(String promoCode) {
        this.promoCode = promoCode;
    }

    /**
     * Gets the bonus multiplier for this promotion.
     *
     * The multiplier is applied to base points to calculate promo bonus.
     * Examples: 0.25 = 25% bonus, 0.50 = 50% bonus
     *
     * @return Bonus multiplier as decimal (null if no bonus)
     */
    public BigDecimal getMultiplier() {
        return multiplier;
    }

    /**
     * Sets the bonus multiplier for this promotion.
     *
     * @param multiplier Bonus multiplier as decimal (e.g., 0.25 for 25%)
     */
    public void setMultiplier(BigDecimal multiplier) {
        this.multiplier = multiplier;
    }

    /**
     * Gets the expiry date for this promotion.
     *
     * Used to generate warnings for soon-to-expire promotions
     * and to determine if the promotion is still valid.
     *
     * @return Expiry date/time (null if promotion never expires)
     */
    public LocalDateTime getExpiryDate() {
        return expiryDate;
    }

    /**
     * Sets the expiry date for this promotion.
     *
     * @param expiryDate When the promotion expires (null for no expiry)
     */
    public void setExpiryDate(LocalDateTime expiryDate) {
        this.expiryDate = expiryDate;
    }

    /**
     * Checks if this promotion is currently active.
     *
     * Active promotions can provide bonus points (if not expired).
     * Inactive promotions result in zero bonus regardless of other factors.
     *
     * @return true if promotion is active, false otherwise
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Sets the active status for this promotion.
     *
     * @param active true to activate promotion, false to deactivate
     */
    public void setActive(boolean active) {
        this.active = active;
    }
}