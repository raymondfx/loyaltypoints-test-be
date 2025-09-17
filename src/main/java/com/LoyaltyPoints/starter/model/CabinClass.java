package com.LoyaltyPoints.starter.model;

/**
 * Airline cabin class enumeration for seat categories.
 *
 * Defines the standard airline cabin classes used for flight bookings:
 * - ECONOMY: Basic economy class seating
 * - PREMIUM_ECONOMY: Enhanced economy with extra legroom and amenities
 * - BUSINESS: Business class with lie-flat seats and premium service
 * - FIRST: First class with private suites and luxury amenities
 *
 * While cabin class doesn't directly affect points calculation in the current
 * business rules, it's required for request validation and may influence
 * future point calculation enhancements.
 *
 * Usage in API:
 * - JSON field: "cabinClass"
 * - Valid values: "ECONOMY", "PREMIUM_ECONOMY", "BUSINESS", "FIRST"
 * - Case-insensitive validation
 */
public enum CabinClass {
    ECONOMY("ECONOMY"),                   // Standard economy seating
    PREMIUM_ECONOMY("PREMIUM_ECONOMY"),   // Enhanced economy with extras
    BUSINESS("BUSINESS"),                 // Business class premium seating
    FIRST("FIRST");                       // First class luxury seating

    private final String value;           // String representation for API

    /**
     * Constructor for enum values.
     *
     * @param value String representation used in JSON API
     */
    CabinClass(String value) {
        this.value = value;
    }

    /**
     * Gets the string representation of this cabin class.
     *
     * @return Cabin class name (e.g., "BUSINESS")
     */
    public String getValue() {
        return value;
    }

    /**
     * Converts string to CabinClass enum (case-insensitive).
     *
     * This method enables flexible API input handling, accepting
     * various case formats (e.g., "economy", "Business", "FIRST").
     *
     * @param value String representation (e.g., "economy", "BUSINESS")
     * @return Matching CabinClass enum
     * @throws IllegalArgumentException if cabin class is not recognized
     */
    public static CabinClass fromString(String value) {
        for (CabinClass cabinClass : CabinClass.values()) {
            if (cabinClass.value.equalsIgnoreCase(value)) {
                return cabinClass;
            }
        }
        throw new IllegalArgumentException("Invalid cabin class: " + value);
    }
}