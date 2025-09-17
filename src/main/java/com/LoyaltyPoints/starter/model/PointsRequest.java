package com.LoyaltyPoints.starter.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

/**
 * Request model for loyalty points calculation.
 *
 * This immutable data class represents the input for points calculation:
 * - fareAmount: The ticket price (required, must be > 0)
 * - currency: 3-letter currency code (required, e.g., "USD", "EUR")
 * - cabinClass: Seat class (required, e.g., "ECONOMY", "BUSINESS")
 * - customerTier: Loyalty tier (required, e.g., "SILVER", "GOLD")
 * - promoCode: Promotional code (optional, e.g., "SUMMER25")
 *
 * Example JSON:
 * {
 *   "fareAmount": 1234.50,
 *   "currency": "USD",
 *   "cabinClass": "ECONOMY",
 *   "customerTier": "SILVER",
 *   "promoCode": "SUMMER25"
 * }
 */
public class PointsRequest {
    @JsonProperty("fareAmount")  // Ticket price (BigDecimal for precision)
    private BigDecimal fareAmount;

    @JsonProperty("currency")    // 3-letter currency code
    private String currency;

    @JsonProperty("cabinClass")  // Seat class level
    private String cabinClass;

    @JsonProperty("customerTier") // Loyalty tier level
    private String customerTier;

    @JsonProperty("promoCode")   // Optional promotional code
    private String promoCode;

    /**
     * Default constructor for JSON deserialization.
     */
    public PointsRequest() {
    }

    /**
     * Constructor with all fields for testing and programmatic creation.
     *
     * @param fareAmount Ticket price
     * @param currency Currency code
     * @param cabinClass Seat class
     * @param customerTier Loyalty tier
     * @param promoCode Promotional code (can be null)
     */
    public PointsRequest(BigDecimal fareAmount, String currency, String cabinClass,
                        String customerTier, String promoCode) {
        this.fareAmount = fareAmount;
        this.currency = currency;
        this.cabinClass = cabinClass;
        this.customerTier = customerTier;
        this.promoCode = promoCode;
    }

    public BigDecimal getFareAmount() {
        return fareAmount;
    }

    public void setFareAmount(BigDecimal fareAmount) {
        this.fareAmount = fareAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getCabinClass() {
        return cabinClass;
    }

    public void setCabinClass(String cabinClass) {
        this.cabinClass = cabinClass;
    }

    public String getCustomerTier() {
        return customerTier;
    }

    public void setCustomerTier(String customerTier) {
        this.customerTier = customerTier;
    }

    public String getPromoCode() {
        return promoCode;
    }

    public void setPromoCode(String promoCode) {
        this.promoCode = promoCode;
    }
}