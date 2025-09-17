# Codebase Implementation Context

## Project Overview
**Loyalty Points Quote Service** - A Vert.x-based HTTP microservice that calculates loyalty points for flight booking requests with comprehensive resilience patterns, observability, and testing.

---

## Architecture & Design Patterns

### 1. **Service Layer Architecture**
- **MainVerticle.java:28** - Entry point using Vert.x Verticle pattern
- **Clean Architecture** with separated concerns:
  - **Handler Layer** (`PointsHandler`) - HTTP request processing
  - **Service Layer** (`LoyaltyPointsService`) - Business logic orchestration
  - **External Services** (`FxService`, `PromoService`) - Third-party integrations
  - **Model Layer** - Immutable domain objects

### 2. **Dependency Injection (DI)**
- **Constructor-based DI** throughout the application
- **Manual DI** in `MainVerticle.java:144-145`:
  ```java
  LoyaltyPointsService loyaltyPointsService = new LoyaltyPointsService(fxService, promoService);
  PointsHandler pointsHandler = new PointsHandler(loyaltyPointsService, meterRegistry);
  ```
- **Service Dependencies**:
  - `LoyaltyPointsService` depends on `FxService` and `PromoService`
  - `PointsHandler` depends on `LoyaltyPointsService` and `MeterRegistry`
- **No IoC Container** - Lightweight manual dependency wiring

### 3. **Domain Modeling**
- **Immutable POJOs** for all domain models
- **Enum-based Business Rules** in `CustomerTier.java:17-21`
- **Value Objects** with validation and business logic encapsulation

---

## Test Design & Strategy

### 1. **Component Testing Approach**
- **Integration Testing** with `TestMainVerticle.java:40` - End-to-end testing of entire service
- **WireMock Test Doubles** for external service simulation:
  - FX Service: `setupFxMock()` at line 506
  - Promo Service: `setupPromoMock()` at line 542
- **Test Isolation** with `@BeforeEach` setup and `@AfterEach` cleanup

### 2. **Test Coverage Strategy**
- **12 comprehensive test scenarios** covering:
  - Happy path calculations
  - Tier bonus combinations (SILVER, GOLD, PLATINUM)
  - Currency conversion scenarios
  - Business rule validation (50K points cap)
  - Error handling and resilience patterns
  - Edge cases and validation failures

### 3. **Test Framework Stack**
- **JUnit 5** with `@ExtendWith(VertxExtension.class)`
- **AssertJ** for fluent assertions
- **WireMock** for external service stubbing
- **Vert.x Test Context** for async testing

---

## Stubbing & Mocking Strategies

### 1. **External Service Stubbing**
- **WireMock Servers** running on ports 9001 (FX) and 9002 (Promo)
- **Deterministic Responses** for consistent test outcomes:
  ```java
  // FX Service Mock
  setupFxMock("EUR", "USD", "1.1");

  // Promo Service Mock
  setupPromoMock("SUMMER25", "0.25", "2025-09-30T23:59:59", true);
  ```

### 2. **Resilience Testing**
- **Timeout Simulation** with 6-second delays (`setupPromoMockTimeout`)
- **Failure Simulation** with 500 errors (`setupFxMockFailure`)
- **Retry Logic Verification** through multiple failed attempts

### 3. **Test Data Management**
- **Fallback Data** in services for offline testing
- **Cache Pre-population** with default exchange rates and promo codes
- **Test-specific Configuration** overriding service URLs

---

## Observability & Monitoring

### 1. **Structured Logging**
- **Logback Configuration** in `src/main/resources/logback.xml:1`
- **Rolling File Appender** with 10MB files, 30-day retention
- **Log Levels**: INFO for application, WARN for Netty noise reduction
- **Request Correlation** with X-Request-ID headers in `PointsHandler.java:254`

### 2. **Metrics Collection**
- **Micrometer + Prometheus** integration
- **Business Metrics**:
  - `points_request_duration` - Request processing time
  - `points_request_success` - Successful calculations counter
  - `points_request_error` - Failed calculations counter
- **Metrics Endpoint** at `/metrics` for Prometheus scraping

### 3. **Health Checks**
- **Health Endpoint** at `/health` returning service status
- **Load Balancer Integration** with JSON status response
- **Service Identification** in health check payload

### 4. **Request Tracing**
- **Correlation IDs** for end-to-end request tracking
- **Error Context** in exception handling with request correlation
- **Audit Trail** through comprehensive logging at key decision points

---

## Code Quality & Standards

### 1. **Code Quality Tools**
- **JaCoCo** for test coverage reporting (configured in `pom.xml:143`)
- **Maven Surefire** for test execution
- **No Static Analysis** tools (Checkstyle, SpotBugs, PMD) configured
- **IntelliJ IDEA** configuration present in `.idea/` directory

### 2. **Coding Standards**
- **Java 17** language features (switch expressions, records)
- **Immutable Objects** pattern throughout domain models
- **Builder Pattern** absence - using constructors for simplicity
- **Defensive Programming** with comprehensive input validation

### 3. **Error Handling**
- **Exception Translation** from technical to business exceptions
- **Graceful Degradation** with fallback mechanisms
- **Client-friendly Errors** with standardized error responses
- **Internal Error Masking** to prevent information leakage

---

## Documentation Strategy

### 1. **Inline Documentation**
- **Extensive JavaDoc** comments (75+ documentation blocks across 11 files)
- **Business Rule Documentation** explaining tier multipliers, caps, and warnings
- **Architecture Decision Records** embedded in class-level comments
- **API Contract Examples** in request/response model documentation

### 2. **Documentation Depth**
- **Class-level**: Purpose, responsibilities, integration points
- **Method-level**: Business logic, side effects, error conditions
- **Field-level**: Business constraints and validation rules
- **Test Documentation**: Scenario descriptions and validation strategies

### 3. **README Documentation**
- **Comprehensive README.md** with API examples, architecture highlights
- **Configuration Guide** with environment variables and defaults
- **Testing Instructions** with coverage metrics and validation approach
- **Operational Runbooks** for deployment and monitoring

---

## Resilience Patterns

### 1. **FX Service Resilience** (`FxService.java:30`)
- **Retry Logic**: 3 attempts with 1-second delay
- **Timeout**: 5-second request timeout
- **Caching**: In-memory exchange rate cache
- **Fallback**: Default rates when service unavailable

### 2. **Promo Service Resilience** (`PromoService.java:35`)
- **Timeout**: 5-second request timeout
- **Fallback**: Default promo codes with built-in multipliers
- **Cache**: In-memory promotional code cache
- **Warning System**: Expiry notifications for customer experience

### 3. **Circuit Breaker Pattern**
- **Implicit Implementation** through timeout + fallback combination
- **Graceful Degradation** maintaining service availability
- **State Recovery** through cache warming and retry mechanisms

---

## Business Logic Implementation

### 1. **Points Calculation Pipeline** (`LoyaltyPointsService.java:63`)
```
Request Validation → Currency Conversion → Points Calculation → Business Rules → Response
```

### 2. **Business Rules Engine**
- **Base Points**: USD amount truncated to integer
- **Tier Bonuses**: NONE(0%), SILVER(15%), GOLD(30%), PLATINUM(50%)
- **Promotional Bonuses**: Variable multipliers with expiry tracking
- **Points Cap**: 50,000 maximum with warning generation
- **Currency Support**: 10 major currencies with FX conversion

### 3. **Validation Framework**
- **Multi-field Validation** with accumulated error messages
- **Business Rule Validation** for supported currencies and tiers
- **Positive Amount Validation** preventing negative point calculations
- **Enum Validation** for cabin classes and customer tiers

---

## Key Implementation Highlights

1. **Async-First Design** using Vert.x Futures throughout the stack
2. **Immutable Domain Models** preventing accidental state mutations
3. **Constructor-based DI** for clear dependency relationships
4. **Comprehensive Test Coverage** with resilience pattern validation
5. **Production-Ready Observability** with metrics, logging, and health checks
6. **Graceful Error Handling** with fallback mechanisms
7. **Extensive Documentation** explaining business rules and architecture decisions
8. **Clean Architecture** with proper separation of concerns
9. **Resilience by Design** with timeouts, retries, and circuit breaking
10. **Business-Focused API** with clear request/response contracts
