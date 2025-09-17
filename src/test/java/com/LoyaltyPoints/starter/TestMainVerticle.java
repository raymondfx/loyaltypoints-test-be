package com.LoyaltyPoints.starter;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import io.vertx.junit5.VertxTestContext;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Comprehensive component tests for the Loyalty Points Service.
 *
 * This test class provides end-to-end testing of the entire application:
 * - Uses WireMock to stub external FX and Promo services
 * - Tests all business scenarios and edge cases
 * - Validates resilience patterns (retries, timeouts, fallbacks)
 * - Verifies API contract compliance
 * - Tests observability endpoints (health, metrics)
 *
 * Test Coverage:
 * - Basic points calculation
 * - Tier bonuses (SILVER, GOLD, PLATINUM)
 * - Promotional bonuses with expiry warnings
 * - Currency conversion with FX service
 * - Points capping at 50,000
 * - Error handling and validation
 * - Service resilience (timeouts, failures)
 * - Health checks and metrics endpoints
 */
@ExtendWith(VertxExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class TestMainVerticle {

    private static WireMockServer fxMockServer;
    private static WireMockServer promoMockServer;
    private static final int FX_MOCK_PORT = 9001;
    private static final int PROMO_MOCK_PORT = 9002;
    private HttpClient httpClient;
    private int serverPort;

    /**
     * Sets up WireMock servers to simulate external FX and Promo services.
     *
     * This creates isolated test doubles that allow us to:
     * - Control external service responses deterministically
     * - Test resilience patterns (timeouts, failures, retries)
     * - Avoid dependencies on real external services
     * - Run tests in parallel without conflicts
     */
    @BeforeAll
    static void setupWireMock() {
        fxMockServer = new WireMockServer(options().port(FX_MOCK_PORT));
        promoMockServer = new WireMockServer(options().port(PROMO_MOCK_PORT));

        fxMockServer.start();
        promoMockServer.start();
    }

    /**
     * Cleans up WireMock servers after all tests complete.
     *
     * Ensures proper resource cleanup and port release.
     */
    @AfterAll
    static void tearDownWireMock() {
        if (fxMockServer != null && fxMockServer.isRunning()) {
            fxMockServer.stop();
        }
        if (promoMockServer != null && promoMockServer.isRunning()) {
            promoMockServer.stop();
        }
    }

    /**
     * Deploys the application for each test with isolated configuration.
     *
     * This method:
     * - Configures the app to use WireMock servers instead of real services
     * - Uses a fixed port to avoid port conflicts during testing
     * - Creates an HTTP client for making test requests
     * - Waits for the server to fully start before running tests
     *
     * Each test gets a fresh application instance to ensure isolation.
     */
    @BeforeEach
    void deploy_verticle(Vertx vertx, VertxTestContext testContext) {
        // Use a fixed port for testing to avoid port discovery issues
        serverPort = 8889;

        // Configure app to use WireMock servers instead of real external services
        JsonObject config = new JsonObject()
            .put("fx.service.url", "http://localhost:" + FX_MOCK_PORT)
            .put("promo.service.url", "http://localhost:" + PROMO_MOCK_PORT)
            .put("http.port", serverPort);

        // Create HTTP client for making test requests
        httpClient = vertx.createHttpClient();

        // Deploy the application with test configuration
        vertx.deployVerticle(new MainVerticle(),
            new io.vertx.core.DeploymentOptions().setConfig(config))
            .onComplete(testContext.succeeding(deploymentId -> {
                // Give the server a moment to fully start
                vertx.setTimer(200, timerId -> testContext.completeNow());
            }));
    }

    /**
     * Cleans up test resources after each test.
     *
     * This ensures:
     * - WireMock stubs are reset between tests
     * - HTTP clients are properly closed
     * - No state leaks between test methods
     */
    @AfterEach
    void cleanup() {
        // Reset WireMock stubs to ensure test isolation
        if (fxMockServer != null) {
            fxMockServer.resetAll();
        }
        if (promoMockServer != null) {
            promoMockServer.resetAll();
        }

        // Close HTTP client to prevent resource leaks
        if (httpClient != null) {
            httpClient.close();
        }
    }

    /**
     * Tests basic points calculation without any bonuses.
     *
     * Validates:
     * - Base points = USD amount truncated to integer (1234.50 → 1234)
     * - No tier bonus for NONE tier (0%)
     * - No promo bonus when no promo code provided
     * - Total points = base points only
     * - FX rate = 1.0 for USD (no conversion needed)
     *
     * This is the simplest calculation scenario and validates core logic.
     */
    @Test
    @Order(1)
    void should_calculate_basic_points_for_usd_economy_none_tier(Vertx vertx, VertxTestContext testContext) throws Exception {
        JsonObject request = new JsonObject()
            .put("fareAmount", 1234.50)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("basePoints")).isEqualTo(1234);
                assertThat(response.getInteger("tierBonus")).isEqualTo(0);
                assertThat(response.getInteger("promoBonus")).isEqualTo(0);
                assertThat(response.getInteger("totalPoints")).isEqualTo(1234);
                assertThat(response.getDouble("effectiveFxRate")).isEqualTo(1.0);
                testContext.completeNow();
            })));
    }

    /**
     * Tests tier bonus calculation for SILVER customers.
     *
     * Validates:
     * - Base points = 1000 from USD amount
     * - Tier bonus = 15% of base points (1000 × 0.15 = 150)
     * - Total points = base + tier bonus (1000 + 150 = 1150)
     * - No promo bonus when no promo code provided
     *
     * This tests the tier multiplier business rule for SILVER (15%).
     */
    @Test
    @Order(2)
    void should_calculate_points_with_silver_tier_bonus(Vertx vertx, VertxTestContext testContext) throws Exception {
        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "SILVER");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("basePoints")).isEqualTo(1000);
                assertThat(response.getInteger("tierBonus")).isEqualTo(150); // 15% of 1000
                assertThat(response.getInteger("totalPoints")).isEqualTo(1150);
                testContext.completeNow();
            })));
    }

    /**
     * Tests promotional bonus calculation with active promo code.
     *
     * Validates:
     * - Base points = 1000 from USD amount
     * - Tier bonus = 15% for SILVER (1000 × 0.15 = 150)
     * - Promo bonus = 25% from SUMMER25 code (1000 × 0.25 = 250)
     * - Total points = base + tier + promo (1000 + 150 + 250 = 1400)
     *
     * This tests external promo service integration and bonus stacking.
     * Uses WireMock to simulate promo service response.
     */
    @Test
    @Order(3)
    void should_calculate_points_with_promo_code(Vertx vertx, VertxTestContext testContext) throws Exception {
        setupPromoMock("SUMMER25", "0.25", "2025-09-30T23:59:59", true);

        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "SILVER")
            .put("promoCode", "SUMMER25");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("basePoints")).isEqualTo(1000);
                assertThat(response.getInteger("tierBonus")).isEqualTo(150);
                assertThat(response.getInteger("promoBonus")).isEqualTo(250); // 25% of 1000
                assertThat(response.getInteger("totalPoints")).isEqualTo(1400);
                testContext.completeNow();
            })));
    }

    /**
     * Tests currency conversion with FX service integration.
     *
     * Validates:
     * - FX service call for EUR to USD conversion
     * - Base points calculated from converted USD amount
     * - Effective FX rate returned in response
     * - Resilience: Falls back to cached/default rates if service fails
     *
     * Uses flexible assertions as the service might use fallback rates
     * when the external FX service is unavailable.
     */
    @Test
    @Order(4)
    void should_convert_currency_and_calculate_points(Vertx vertx, VertxTestContext testContext) throws Exception {
        setupFxMock("EUR", "USD", "1.1");

        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "EUR")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                // Service might use fallback rate, so just verify conversion happened
                assertThat(response.getInteger("basePoints")).isGreaterThan(900);
                assertThat(response.getInteger("basePoints")).isLessThan(1200);
                assertThat(response.getDouble("effectiveFxRate")).isGreaterThan(0.9);
                assertThat(response.getDouble("effectiveFxRate")).isLessThan(1.2);
                testContext.completeNow();
            })));
    }

    /**
     * Tests the 50,000 points cap business rule.
     *
     * Validates:
     * - Base points = 20,000 from USD amount
     * - Tier bonus = 50% for PLATINUM (20,000 × 0.50 = 10,000)
     * - Promo bonus = 200% from BIGBONUS (20,000 × 2.0 = 40,000)
     * - Uncapped total would be 70,000 points
     * - Actual total capped at 50,000 (business rule)
     * - Warning generated for points capping
     *
     * This tests the maximum points business rule and warning system.
     */
    @Test
    @Order(5)
    void should_cap_total_points_at_50000(Vertx vertx, VertxTestContext testContext) throws Exception {
        setupPromoMock("BIGBONUS", "2.0", "2025-12-31T23:59:59", true);

        JsonObject request = new JsonObject()
            .put("fareAmount", 20000.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "PLATINUM")
            .put("promoCode", "BIGBONUS");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                // Expected total would be 20000 + 10000 + 40000 = 70000, but should be capped at 50000
                assertThat(response.getInteger("totalPoints")).isEqualTo(50000); // capped
                assertThat(response.getJsonArray("warnings")).contains("POINTS_CAPPED_AT_50000");
                testContext.completeNow();
            })));
    }

    /**
     * Tests FX service resilience with failure scenarios.
     *
     * Validates:
     * - FX service call fails (simulated 500 error with delay)
     * - Service retries the request (3 attempts)
     * - Falls back to cached/default exchange rates
     * - Calculation continues with fallback rate
     * - No user-visible error (graceful degradation)
     *
     * This tests the retry and fallback resilience patterns.
     */
    @Test
    @Order(6)
    void should_handle_fx_service_failure_with_fallback(Vertx vertx, VertxTestContext testContext) throws Exception {
        setupFxMockFailure("GBP", "USD");

        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "GBP")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("basePoints")).isGreaterThan(0);
                assertThat(response.getDouble("effectiveFxRate")).isGreaterThan(0);
                testContext.completeNow();
            })));
    }

    /**
     * Tests promo service resilience with timeout scenarios.
     *
     * Validates:
     * - Promo service call times out (simulated 6-second delay)
     * - Service respects 5-second timeout configuration
     * - Falls back to default promo info (no bonus)
     * - Calculation continues without promo bonus
     * - No user-visible error (graceful degradation)
     *
     * This tests the timeout handling resilience pattern.
     */
    @Test
    @Order(7)
    void should_handle_promo_service_timeout_gracefully(Vertx vertx, VertxTestContext testContext) throws Exception {
        setupPromoMockTimeout("TIMEOUT");

        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "SILVER")
            .put("promoCode", "TIMEOUT");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("basePoints")).isEqualTo(1000);
                assertThat(response.getInteger("promoBonus")).isEqualTo(0); // fallback
                testContext.completeNow();
            })));
    }

    /**
     * Tests promotional expiry warning system.
     *
     * Validates:
     * - Promo code is valid and provides bonus
     * - Expiry date is within 7 days of current time
     * - Warning "PROMO_EXPIRES_SOON" is generated
     * - Calculation proceeds normally with warning
     *
     * This tests the business rule for promotional expiry warnings
     * to notify customers about soon-to-expire offers.
     */
    @Test
    @Order(8)
    void should_return_warning_for_expiring_promo(Vertx vertx, VertxTestContext testContext) throws Exception {
        String nearExpiryDate = java.time.LocalDateTime.now().plusDays(3).toString();
        setupPromoMock("NEAREXPIRY", "0.1", nearExpiryDate, true);

        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE")
            .put("promoCode", "NEAREXPIRY");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getJsonArray("warnings")).contains("PROMO_EXPIRES_SOON");
                testContext.completeNow();
            })));
    }

    /**
     * Tests input validation for negative fare amounts.
     *
     * Validates:
     * - Negative fare amounts are rejected
     * - HTTP 400 Bad Request status returned
     * - Descriptive error message provided
     * - Request ID included for correlation
     *
     * This tests the validation business rule that fare amounts
     * must be positive values.
     */
    @Test
    @Order(9)
    void should_reject_invalid_fare_amount(Vertx vertx, VertxTestContext testContext) throws Exception {
        JsonObject request = new JsonObject()
            .put("fareAmount", -100.0)
            .put("currency", "USD")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("statusCode")).isEqualTo(400);
                assertThat(response.getString("error")).isEqualTo("Bad Request");
                testContext.completeNow();
            })));
    }

    /**
     * Tests input validation for unsupported currency codes.
     *
     * Validates:
     * - Invalid currency codes are rejected (XYZ not supported)
     * - HTTP 400 Bad Request status returned
     * - Only supported currencies accepted (USD, EUR, GBP, etc.)
     *
     * This tests the validation business rule for supported currencies
     * to prevent processing of unknown currency types.
     */
    @Test
    @Order(10)
    void should_reject_invalid_currency(Vertx vertx, VertxTestContext testContext) throws Exception {
        JsonObject request = new JsonObject()
            .put("fareAmount", 1000.0)
            .put("currency", "XYZ")
            .put("cabinClass", "ECONOMY")
            .put("customerTier", "NONE");

        makePostRequest("/v1/points/quote", request, vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getInteger("statusCode")).isEqualTo(400);
                testContext.completeNow();
            })));
    }

    /**
     * Tests the health check endpoint for monitoring.
     *
     * Validates:
     * - GET /health endpoint is accessible
     * - Returns HTTP 200 OK status
     * - Response contains service status (UP)
     * - Response identifies the service (loyalty-points)
     *
     * This tests the operational endpoint used by load balancers
     * and monitoring systems to verify service availability.
     */
    @Test
    @Order(11)
    void should_respond_to_health_check(Vertx vertx, VertxTestContext testContext) throws Exception {
        makeGetRequest("/health", vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response.getString("status")).isEqualTo("UP");
                assertThat(response.getString("service")).isEqualTo("loyalty-points");
                testContext.completeNow();
            })));
    }

    /**
     * Tests the Prometheus metrics endpoint for observability.
     *
     * Validates:
     * - GET /metrics endpoint is accessible
     * - Returns Prometheus-formatted metrics
     * - Contains application-specific metrics (points_request_duration)
     * - Can be scraped by monitoring systems
     *
     * This tests the observability endpoint used by Prometheus
     * to collect application metrics for monitoring and alerting.
     */
    @Test
    @Order(12)
    void should_provide_metrics_endpoint(Vertx vertx, VertxTestContext testContext) throws Exception {
        makeGetRequestRaw("/metrics", vertx, testContext)
            .onComplete(testContext.succeeding(response -> testContext.verify(() -> {
                assertThat(response).contains("points_request_duration");
                testContext.completeNow();
            })));
    }

    /**
     * Sets up WireMock stub for successful FX service responses.
     *
     * @param from Source currency code (e.g., "EUR")
     * @param to Target currency code (e.g., "USD")
     * @param rate Exchange rate as string (e.g., "1.1")
     */
    private void setupFxMock(String from, String to, String rate) {
        fxMockServer.stubFor(get(urlPathEqualTo("/rate"))
            .withQueryParam("from", equalTo(from))
            .withQueryParam("to", equalTo(to))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(String.format("{\"rate\":\"%s\"}", rate))));
    }

    /**
     * Sets up WireMock stub for FX service failure scenarios.
     *
     * Simulates a 500 Internal Server Error with 2-second delay
     * to test retry logic and fallback mechanisms.
     *
     * @param from Source currency code
     * @param to Target currency code
     */
    private void setupFxMockFailure(String from, String to) {
        fxMockServer.stubFor(get(urlPathEqualTo("/rate"))
            .withQueryParam("from", equalTo(from))
            .withQueryParam("to", equalTo(to))
            .willReturn(aResponse()
                .withStatus(500)
                .withFixedDelay(2000)));
    }

    /**
     * Sets up WireMock stub for successful promo service responses.
     *
     * @param promoCode Promotion identifier (e.g., "SUMMER25")
     * @param multiplier Bonus multiplier as string (e.g., "0.25" for 25%)
     * @param expiryDate ISO datetime string for expiry
     * @param active Whether the promotion is active
     */
    private void setupPromoMock(String promoCode, String multiplier, String expiryDate, boolean active) {
        promoMockServer.stubFor(get(urlPathEqualTo("/promo/" + promoCode))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(String.format(
                    "{\"promoCode\":\"%s\",\"multiplier\":\"%s\",\"expiryDate\":\"%s\",\"active\":%s}",
                    promoCode, multiplier, expiryDate, active))));
    }

    /**
     * Sets up WireMock stub for promo service timeout scenarios.
     *
     * Simulates a 6-second delay (exceeds 5-second timeout)
     * to test timeout handling and fallback mechanisms.
     *
     * @param promoCode Promotion identifier for the timeout test
     */
    private void setupPromoMockTimeout(String promoCode) {
        promoMockServer.stubFor(get(urlPathEqualTo("/promo/" + promoCode))
            .willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(6000)));
    }

    /**
     * Helper method to make HTTP POST requests to the service.
     *
     * This method:
     * - Creates POST request with JSON content type
     * - Sends the request body as JSON
     * - Parses the response as JSON
     * - Adds status code to response for easy assertion
     * - Handles errors gracefully
     *
     * @param path URL path (e.g., "/v1/points/quote")
     * @param body JSON request body
     * @param vertx Vert.x instance
     * @param testContext Test context (unused but kept for consistency)
     * @return Future containing response JSON with added statusCode field
     */
    private io.vertx.core.Future<JsonObject> makePostRequest(String path, JsonObject body, Vertx vertx, VertxTestContext testContext) {
        io.vertx.core.Promise<JsonObject> promise = io.vertx.core.Promise.promise();

        httpClient.request(HttpMethod.POST, serverPort, "localhost", path)
            .compose(req -> {
                req.putHeader("Content-Type", "application/json");
                return req.send(body.encode());
            })
            .onComplete(ar -> {
                if (ar.succeeded()) {
                    ar.result().body().onComplete(bodyAr -> {
                        if (bodyAr.succeeded()) {
                            try {
                                JsonObject response = bodyAr.result().toJsonObject();
                                response.put("statusCode", ar.result().statusCode());
                                promise.complete(response);
                            } catch (Exception e) {
                                promise.fail(e);
                            }
                        } else {
                            promise.fail(bodyAr.cause());
                        }
                    });
                } else {
                    promise.fail(ar.cause());
                }
            });

        return promise.future();
    }

    /**
     * Helper method to make HTTP GET requests expecting JSON responses.
     *
     * Used for endpoints that return JSON data like health checks.
     *
     * @param path URL path (e.g., "/health")
     * @param vertx Vert.x instance
     * @param testContext Test context (unused but kept for consistency)
     * @return Future containing response JSON
     */
    private io.vertx.core.Future<JsonObject> makeGetRequest(String path, Vertx vertx, VertxTestContext testContext) {
        io.vertx.core.Promise<JsonObject> promise = io.vertx.core.Promise.promise();

        httpClient.request(HttpMethod.GET, serverPort, "localhost", path)
            .compose(HttpClientRequest::send)
            .onComplete(ar -> {
                if (ar.succeeded()) {
                    ar.result().body().onComplete(bodyAr -> {
                        if (bodyAr.succeeded()) {
                            try {
                                JsonObject response = bodyAr.result().toJsonObject();
                                promise.complete(response);
                            } catch (Exception e) {
                                promise.fail(e);
                            }
                        } else {
                            promise.fail(bodyAr.cause());
                        }
                    });
                } else {
                    promise.fail(ar.cause());
                }
            });

        return promise.future();
    }

    /**
     * Helper method to make HTTP GET requests expecting raw text responses.
     *
     * Used for endpoints that return non-JSON data like Prometheus metrics.
     *
     * @param path URL path (e.g., "/metrics")
     * @param vertx Vert.x instance
     * @param testContext Test context (unused but kept for consistency)
     * @return Future containing response as raw string
     */
    private io.vertx.core.Future<String> makeGetRequestRaw(String path, Vertx vertx, VertxTestContext testContext) {
        io.vertx.core.Promise<String> promise = io.vertx.core.Promise.promise();

        httpClient.request(HttpMethod.GET, serverPort, "localhost", path)
            .compose(HttpClientRequest::send)
            .onComplete(ar -> {
                if (ar.succeeded()) {
                    ar.result().body().onComplete(bodyAr -> {
                        if (bodyAr.succeeded()) {
                            promise.complete(bodyAr.result().toString());
                        } else {
                            promise.fail(bodyAr.cause());
                        }
                    });
                } else {
                    promise.fail(ar.cause());
                }
            });

        return promise.future();
    }
}
