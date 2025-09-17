package com.LoyaltyPoints.starter;

import com.LoyaltyPoints.starter.handler.PointsHandler;
import com.LoyaltyPoints.starter.service.FxService;
import com.LoyaltyPoints.starter.service.LoyaltyPointsService;
import com.LoyaltyPoints.starter.service.PromoService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheus.PrometheusConfig;
import io.micrometer.prometheus.PrometheusMeterRegistry;
import io.vertx.core.Future;
import io.vertx.core.VerticleBase;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.LoggerHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Main Verticle for the Loyalty Points Service.
 *
 * This is the entry point of the application that:
 * - Initializes external services (FX and Promo services)
 * - Sets up HTTP routing and middleware
 * - Configures observability (metrics and logging)
 * - Manages the application lifecycle
 */
public class MainVerticle extends VerticleBase {
    private static final Logger logger = LoggerFactory.getLogger(MainVerticle.class);

    // External services for currency conversion and promo validation
    private FxService fxService;
    private PromoService promoService;

    // Metrics registry for Prometheus monitoring
    private MeterRegistry meterRegistry;

    /**
     * Starts the Verticle and initializes the HTTP server.
     *
     * This method:
     * 1. Initializes external service clients (FX and Promo services)
     * 2. Creates HTTP router with all endpoints and middleware
     * 3. Starts the HTTP server with compression support
     *
     * @return Future that completes when the server is ready
     */
    @Override
    public Future<?> start() {
        logger.info("Starting Loyalty Points Service");

        // Initialize all external services and metrics
        initializeServices();

        // Create router with all endpoints and middleware
        Router router = createRouter();

        // Get server port from configuration (default: 8888)
        int port = config().getInteger("http.port", 8888);

        // Configure HTTP server with compression support for better performance
        HttpServerOptions options = new HttpServerOptions()
            .setPort(port)
            .setCompressionSupported(true);

        // Start the HTTP server and bind it to the router
        return vertx.createHttpServer(options)
            .requestHandler(router)
            .listen()
            .onSuccess(server -> {
                logger.info("Loyalty Points Service started on port {}", server.actualPort());
            })
            .onFailure(throwable -> {
                logger.error("Failed to start server", throwable);
            });
    }

    /**
     * Gracefully stops the Verticle and cleans up resources.
     *
     * This method closes all external service connections to prevent resource leaks.
     *
     * @return Future that completes when cleanup is done
     */
    @Override
    public Future<?> stop() {
        logger.info("Stopping Loyalty Points Service");

        // Close FX service HTTP client to prevent resource leaks
        if (fxService != null) {
            fxService.close();
        }

        // Close Promo service HTTP client to prevent resource leaks
        if (promoService != null) {
            promoService.close();
        }

        return Future.succeededFuture();
    }

    /**
     * Initializes all external services and monitoring components.
     *
     * This method creates instances of:
     * - FxService for currency conversion with retry logic
     * - PromoService for promotional code validation with timeout handling
     * - MeterRegistry for Prometheus metrics collection
     */
    private void initializeServices() {
        // Get service URLs from configuration with sensible defaults
        String fxServiceUrl = config().getString("fx.service.url", "http://localhost:9001");
        String promoServiceUrl = config().getString("promo.service.url", "http://localhost:9002");

        // Initialize services with resilience patterns
        this.fxService = new FxService(vertx, fxServiceUrl);
        this.promoService = new PromoService(vertx, promoServiceUrl);

        // Initialize Prometheus metrics registry for monitoring
        this.meterRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        logger.info("Services initialized - FX: {}, Promo: {}", fxServiceUrl, promoServiceUrl);
    }

    /**
     * Creates and configures the HTTP router with all endpoints and middleware.
     *
     * Router setup includes:
     * - Request logging for observability
     * - Request body parsing for JSON payloads
     * - Business endpoints for points calculation
     * - Operational endpoints for health checks and metrics
     *
     * @return Configured router ready to handle requests
     */
    private Router createRouter() {
        Router router = Router.router(vertx);

        // Global middleware for all routes
        router.route().handler(LoggerHandler.create());  // Log all HTTP requests
        router.route().handler(BodyHandler.create());    // Parse request bodies

        // Initialize business logic service with dependency injection
        LoyaltyPointsService loyaltyPointsService = new LoyaltyPointsService(fxService, promoService);
        PointsHandler pointsHandler = new PointsHandler(loyaltyPointsService, meterRegistry);

        // Main business endpoint - calculate loyalty points
        router.post("/v1/points/quote").handler(pointsHandler);

        // Health check endpoint for load balancers and monitoring
        router.get("/health").handler(context -> {
            context.response()
                .setStatusCode(200)
                .putHeader("Content-Type", "application/json")
                .end("{\"status\":\"UP\",\"service\":\"loyalty-points\"}");
        });

        // Metrics endpoint for Prometheus scraping
        router.get("/metrics").handler(context -> {
            String metrics = ((PrometheusMeterRegistry) meterRegistry).scrape();
            context.response()
                .setStatusCode(200)
                .putHeader("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
                .end(metrics);
        });

        return router;
    }
}
