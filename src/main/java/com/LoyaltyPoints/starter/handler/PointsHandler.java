package com.LoyaltyPoints.starter.handler;

import com.LoyaltyPoints.starter.model.PointsRequest;
import com.LoyaltyPoints.starter.model.PointsResponse;
import com.LoyaltyPoints.starter.service.LoyaltyPointsService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.vertx.core.Handler;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * HTTP handler for loyalty points calculation endpoint.
 *
 * This handler:
 * - Processes POST /v1/points/quote requests
 * - Validates and parses JSON request bodies
 * - Delegates business logic to LoyaltyPointsService
 * - Handles success and error responses
 * - Records metrics for observability
 * - Provides request correlation with X-Request-ID headers
 *
 * HTTP Status Codes:
 * - 200: Successful points calculation
 * - 400: Invalid request (validation errors)
 * - 500: Internal server error
 */
public class PointsHandler implements Handler<RoutingContext> {
    private static final Logger logger = LoggerFactory.getLogger(PointsHandler.class);

    // Business logic service
    private final LoyaltyPointsService loyaltyPointsService;

    // Metrics for observability
    private final Timer requestTimer;           // Request duration
    private final Counter successCounter;       // Successful requests
    private final Counter errorCounter;         // Failed requests

    /**
     * Constructor with dependency injection.
     *
     * @param loyaltyPointsService Service for business logic
     * @param meterRegistry Registry for Prometheus metrics
     */
    public PointsHandler(LoyaltyPointsService loyaltyPointsService, MeterRegistry meterRegistry) {
        this.loyaltyPointsService = loyaltyPointsService;

        // Initialize metrics for monitoring
        this.requestTimer = Timer.builder("points_request_duration")
            .description("Duration of points calculation requests")
            .register(meterRegistry);
        this.successCounter = Counter.builder("points_request_success")
            .description("Number of successful points calculations")
            .register(meterRegistry);
        this.errorCounter = Counter.builder("points_request_error")
            .description("Number of failed points calculations")
            .register(meterRegistry);
    }

    /**
     * Handles HTTP requests for points calculation.
     *
     * Request flow:
     * 1. Start metrics timer
     * 2. Parse and validate JSON request body
     * 3. Convert to domain model
     * 4. Delegate to business service
     * 5. Handle success/failure responses
     * 6. Record metrics
     *
     * @param context Vert.x routing context containing request/response
     */
    @Override
    public void handle(RoutingContext context) {
        // Start timing the request for metrics
        Timer.Sample sample = Timer.start();

        logger.info("Processing points calculation request");

        try {
            // Parse JSON request body
            JsonObject requestBody = context.body().asJsonObject();

            // Validate that request body exists
            if (requestBody == null) {
                handleBadRequest(context, "Request body is required");
                return;
            }

            // Convert JSON to domain model
            PointsRequest pointsRequest = requestBody.mapTo(PointsRequest.class);

            // Delegate to business service and handle async result
            loyaltyPointsService.calculatePoints(pointsRequest)
                .onSuccess(response -> handleSuccess(context, response, sample))
                .onFailure(throwable -> handleFailure(context, throwable, sample));

        } catch (Exception e) {
            logger.error("Error processing request", e);
            handleFailure(context, e, sample);
        }
    }

    /**
     * Handles successful points calculation responses.
     *
     * This method:
     * 1. Serializes the response to JSON
     * 2. Sets appropriate HTTP headers (Content-Type, X-Request-ID)
     * 3. Sends 200 OK response with points data
     * 4. Records success metrics and request duration
     * 5. Logs successful calculation for observability
     *
     * @param context Vert.x routing context for the HTTP response
     * @param response Calculated points response from business service
     * @param sample Metrics timer sample for recording request duration
     */
    private void handleSuccess(RoutingContext context, PointsResponse response, Timer.Sample sample) {
        HttpServerResponse httpResponse = context.response();

        try {
            // Serialize response to JSON
            String responseJson = Json.encode(response);

            // Send successful response with appropriate headers
            httpResponse
                .setStatusCode(200)
                .putHeader("Content-Type", "application/json")
                .putHeader("X-Request-ID", getRequestId(context))  // For request correlation
                .end(responseJson);

            // Record success metrics
            successCounter.increment();
            sample.stop(requestTimer);

            logger.info("Successfully processed points calculation: totalPoints={}", response.getTotalPoints());

        } catch (Exception e) {
            // Handle JSON serialization errors
            logger.error("Error serializing response", e);
            handleInternalError(context, "Error processing response");
            errorCounter.increment();
            sample.stop(requestTimer);
        }
    }

    /**
     * Handles failed points calculation requests.
     *
     * This method distinguishes between different types of failures:
     * - IllegalArgumentException: Validation errors (400 Bad Request)
     * - Other exceptions: Internal server errors (500 Internal Server Error)
     *
     * All failures are recorded in metrics and logged appropriately.
     *
     * @param context Vert.x routing context for the HTTP response
     * @param throwable Exception that caused the failure
     * @param sample Metrics timer sample for recording request duration
     */
    private void handleFailure(RoutingContext context, Throwable throwable, Timer.Sample sample) {
        // Record failure metrics
        errorCounter.increment();
        sample.stop(requestTimer);

        // Handle different types of exceptions appropriately
        if (throwable instanceof IllegalArgumentException) {
            // Validation errors -> 400 Bad Request
            handleBadRequest(context, throwable.getMessage());
        } else {
            // Internal errors -> 500 Internal Server Error
            logger.error("Internal error processing points calculation", throwable);
            handleInternalError(context, "Internal server error");
        }
    }

    /**
     * Handles client errors (400 Bad Request).
     *
     * This method creates a standardized error response for validation
     * failures and other client-side errors. The response includes:
* - Error type and descriptive message
* - Timestamp for debugging
* - Request ID for correlation
*
* @param context Vert.x routing context for the HTTP response
* @param message Descriptive error message for the client
*/
private void handleBadRequest(RoutingContext context, String message) {
// Create standardized error response
JsonObject errorResponse = new JsonObject()
.put("error", "Bad Request")
.put("message", message)
.put("timestamp", System.currentTimeMillis())
.put("requestId", getRequestId(context));

// Send 400 Bad Request response
context.response()
.setStatusCode(400)
.putHeader("Content-Type", "application/json")
.putHeader("X-Request-ID", getRequestId(context))  // For request correlation
.end(errorResponse.encode());

logger.warn("Bad request: {}", message);
}

/**
* Handles server errors (500 Internal Server Error).
*
* This method creates a standardized error response for internal
* server failures, service unavailability, or unexpected exceptions.
* The response avoids exposing internal details to clients.
*
* @param context Vert.x routing context for the HTTP response
* @param message Generic error message (safe for external exposure)
*/
private void handleInternalError(RoutingContext context, String message) {
// Create standardized error response (no sensitive details)
JsonObject errorResponse = new JsonObject()
.put("error", "Internal Server Error")
.put("message", message)
.put("timestamp", System.currentTimeMillis())
.put("requestId", getRequestId(context));

// Send 500 Internal Server Error response
context.response()
.setStatusCode(500)
.putHeader("Content-Type", "application/json")
.putHeader("X-Request-ID", getRequestId(context))  // For request correlation
.end(errorResponse.encode());
}

/**
* Gets or generates a request ID for correlation tracking.
*
* This method:
* 1. Checks for existing X-Request-ID header from client
* 2. Generates a new UUID if no request ID is provided
* 3. Ensures every request has a unique identifier for logging
*
* Request IDs enable:
* - End-to-end request tracing across services
* - Correlation of logs across multiple components
* - Debugging assistance for client support
*
* @param context Vert.x routing context containing request headers
* @return Request ID (existing from header or newly generated UUID)
*/
private String getRequestId(RoutingContext context) {
// Try to get request ID from client-provided header
String requestId = context.request().getHeader("X-Request-ID");

// Generate new UUID if no request ID provided
if (requestId == null || requestId.isEmpty()) {
requestId = java.util.UUID.randomUUID().toString();
}

return requestId;
    }
}
