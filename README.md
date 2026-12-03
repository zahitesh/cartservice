# Shopping Cart & Checkout Service (`cartservice`)

A Spring Boot microservice responsible for persistent user shopping carts in **MongoDB**, real-time pricing and stock verification against `productcatalougeservice`, TTL response caching, asynchronous Kafka cart-event publishing (`cart.events`), and checkout orchestration with `ordermanagementservice`.

Built with **Java 21**, **Spring Boot 4.2.0**, **Spring Data MongoDB**, and **Spring Kafka**.

---

## Table of Contents

- [Features](#features)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Data Model & Persistence](#data-model--persistence)
- [Pricing & Checkout Rules](#pricing--checkout-rules)
- [Configuration & Environment Variables](#configuration--environment-variables)
- [Security & User Isolation](#security--user-isolation)
- [Running Locally](#running-locally)
- [API Endpoints Summary](#api-endpoints-summary)
- [cURL Examples](#curl-examples)
  - [Public Catalog Proxy](#public-catalog-proxy)
  - [Cart Operations (Authenticated)](#cart-operations-authenticated)
  - [Checkout & Order Retrieval (Authenticated)](#checkout--order-retrieval-authenticated)
- [Kafka Event Schema (`cart.events`)](#kafka-event-schema-cartevents)
- [Error Response Format](#error-response-format)

---

## Features

- **MongoDB Document Store**: Stores per-user carts in MongoDB (`carts` collection) with embedded item snapshots (`productId`, `sku`, `productName`, `unitPrice`, `originalUnitPrice`, `availableStock`, `quantity`).
- **Live Catalog Synchronization**: Fetches authoritative pricing, product details, and live inventory from `productcatalougeservice` on cart reads, item additions, quantity updates, and checkout. Supports fallback item payload fields if the catalog service is temporarily unavailable.
- **In-Memory TTL Cart Cache**: `CartCacheService` caches `CartResponseDto` responses in memory (`app.cache.ttl-seconds=300` by default) to avoid redundant MongoDB and catalog round trips, automatically invalidating/updating on mutations and checkout.
- **Pricing Engine**: Computes item subtotal, total product savings, free shipping above `$100.00` (otherwise `$9.99` flat shipping), `8%` tax, and grand total.
- **Multi-Method Checkout Orchestration**: Validates delivery addresses and payment instruments (`CREDIT_CARD`, `DEBIT_CARD`, `UPI`, `NET_BANKING`, `WALLET`, `BUY_NOW_PAY_LATER`, `CASH_ON_DELIVERY`), forwards order creation to `ordermanagementservice` (`POST /api/v1/orders` with `requestPaymentProcessing=true`), clears the user cart, and evicts the cache.
- **Kafka Domain Events**: Publishes `CART_ITEM_ADDED`, `CART_ITEM_UPDATED`, `CART_ITEM_REMOVED`, and `CART_CLEARED` events to `cart.events` partitioned by `userId`.
- **JWT & User-Resource Ownership Enforcement**: `ServiceJwtAuthFilter` verifies HMAC-SHA256 JWT tokens and rejects cross-user access (`403 Forbidden`) unless the caller has `ROLE_ADMIN` or presents `X-Internal-Service-Secret`.

---

## Tech Stack

| Component | Technology |
|---|---|
| Language & Runtime | Java 21 |
| Framework | Spring Boot 4.2.0 (`spring-boot-starter-webmvc`, `data-mongodb`, `kafka`, `validation`) |
| Primary Database | MongoDB (`cartservice` database) |
| Messaging | Apache Kafka (`cart.events`) |
| HTTP Clients | Spring `RestClient` (`ProductCatalogClient`, `OrderManagementClient`) |
| Build Tool | Gradle (`./gradlew`) |
| Utilities | Lombok |

---

## Project Structure

```text
cartservice/
├── build.gradle
├── settings.gradle
├── gradlew
└── src/main/
    ├── java/com/hitesh/cartservice/
    │   ├── CartserviceApplication.java
    │   ├── cache/
    │   │   └── CartCacheService.java
    │   ├── client/
    │   │   ├── OrderManagementClient.java
    │   │   └── ProductCatalogClient.java
    │   ├── config/
    │   │   ├── CartProperties.java
    │   │   ├── OrderManagementProperties.java
    │   │   ├── ProductCatalogProperties.java
    │   │   └── WebConfig.java
    │   ├── controller/
    │   │   ├── CartController.java
    │   │   ├── CatalogProxyController.java
    │   │   └── CheckoutController.java
    │   ├── dto/
    │   │   ├── AddToCartRequest.java
    │   │   ├── CartItemDto.java
    │   │   ├── CartResponseDto.java
    │   │   ├── CartSummaryDto.java
    │   │   ├── CatalogPageDto.java
    │   │   ├── CatalogProductDto.java
    │   │   ├── CheckoutRequest.java
    │   │   ├── DeliveryAddressRequest.java
    │   │   ├── OrderItemDto.java
    │   │   ├── OrderResponseDto.java
    │   │   ├── PaymentRequest.java
    │   │   └── UpdateCartItemRequest.java
    │   ├── exception/
    │   │   ├── ApiErrorResponse.java
    │   │   ├── EmptyCartException.java
    │   │   ├── ExternalServiceException.java
    │   │   ├── GlobalExceptionHandler.java
    │   │   ├── InsufficientStockException.java
    │   │   ├── InvalidPaymentException.java
    │   │   └── ResourceNotFoundException.java
    │   ├── kafka/
    │   │   ├── CartEvent.java
    │   │   └── CartEventProducer.java
    │   ├── mapper/
    │   │   └── CartMapper.java
    │   ├── model/
    │   │   ├── Cart.java
    │   │   ├── CartItem.java
    │   │   ├── DeliveryAddress.java
    │   │   ├── Order.java
    │   │   ├── OrderItem.java
    │   │   ├── OrderPricing.java
    │   │   ├── OrderStatus.java
    │   │   ├── PaymentDetails.java
    │   │   └── PaymentMethod.java
    │   ├── repository/
    │   │   ├── CartRepository.java
    │   │   └── OrderRepository.java
    │   ├── security/
    │   │   ├── ServiceAuthProperties.java
    │   │   └── ServiceJwtAuthFilter.java
    │   └── service/
    │       ├── CartService.java
    │       ├── CheckoutService.java
    │       └── PricingService.java
    └── resources/
        └── application.properties
```

---

## Data Model & Persistence

- **`Cart` (MongoDB collection)**
  - `id` (`String`, Mongo ObjectId)
  - `userId` (`String`, unique indexed lookup key)
  - `currency` (`String`, default `USD`)
  - `items` (`List<CartItem>` — `productId`, `sku`, `productName`, `productSlug`, `brand`, `imageUrl`, `unitPrice`, `originalUnitPrice`, `currency`, `availableStock`, `quantity`, `addedAt`, `updatedAt`)
  - `createdAt`, `updatedAt` (`Instant`)
- **`Order` (Fallback MongoDB collection)**
  - Used for local fallback lookups via `OrderRepository` when querying historical records if `ordermanagementservice` is unavailable.

---

## Pricing & Checkout Rules

- **Free Shipping Threshold**: Subtotal `>= 100.00` unlocks `$0.00` shipping; orders below `$100.00` incur a `$9.99` flat shipping fee (`app.cart.free-shipping-threshold` / `app.cart.flat-shipping-fee`).
- **Tax Rate**: Default `8%` (`app.cart.tax-rate=0.08`).
- **Supported `PaymentMethod` Enum Values**:
  `CREDIT_CARD`, `DEBIT_CARD`, `UPI`, `NET_BANKING`, `WALLET`, `BUY_NOW_PAY_LATER`, `CASH_ON_DELIVERY`.
- **Checkout Pipeline**:
  1. Verifies cart is non-empty.
  2. Re-validates live product stock & prices against `productcatalougeservice`.
  3. Validates payment fields (`cardNumber`/`cardLast4` + expiry for cards, `upiId` format, `bankName`, `walletProvider`, `bnplProvider`, or COD).
  4. Calculates `OrderPricing` and submits the order synchronously to `ordermanagementservice` (`/api/v1/orders` with `X-Internal-Service-Secret`).
  5. Clears the MongoDB cart and evicts `CartCacheService`.

---

## Configuration & Environment Variables

Configured in `src/main/resources/application.properties`:

| Environment Variable | Property | Default | Description |
|---|---|---|---|
| `SERVER_PORT` | `server.port` | `8081` | Service HTTP port |
| `MONGODB_URI` | `spring.mongodb.uri` | `mongodb://admin:secretpassword@localhost:27017/cartservice?authSource=admin` | MongoDB connection string |
| `PRODUCT_CATALOG_BASE_URL` | `app.product-catalog.base-url` | `http://localhost:8082` | Product Catalog Service URL |
| `USER_MANAGEMENT_BASE_URL` | `app.user-management.base-url` | `http://localhost:8083` | User Management Service URL |
| `ORDER_MANAGEMENT_BASE_URL` | `app.order-management.base-url` | `http://localhost:8085` | Order Management Service URL |
| `CART_TAX_RATE` | `app.cart.tax-rate` | `0.08` | Checkout tax rate multiplier |
| `CART_FREE_SHIPPING_THRESHOLD` | `app.cart.free-shipping-threshold` | `100.00` | Subtotal required for free shipping |
| `CART_FLAT_SHIPPING_FEE` | `app.cart.flat-shipping-fee` | `9.99` | Flat shipping fee below threshold |
| `KAFKA_BOOTSTRAP_SERVERS` | `spring.kafka.bootstrap-servers` | `localhost:9092` | Kafka broker address(es) |
| `TOPIC_CART_EVENTS` | `app.kafka.topics.cart-events` | `cart.events` | Kafka topic for cart events |
| `CART_CACHE_ENABLED` | `app.cache.enabled` | `true` | Enable in-memory TTL cart cache |
| `CART_CACHE_TTL_SECONDS` | `app.cache.ttl-seconds` | `300` | Cache TTL in seconds |
| `SECURITY_REQUIRE_AUTH` | `app.security.require-auth` | `true` | Enforce JWT / internal secret auth |
| `JWT_SECRET` | `app.security.jwt-secret` | `scaler-ecomm-super-secret-jwt-key-2026` | HMAC-SHA256 JWT signing secret |
| `INTERNAL_SERVICE_SECRET` | `app.security.internal-service-secret` | `scaler-ecomm-internal-secret-2026` | Trusted internal service header secret |

---

## Security & User Isolation

`ServiceJwtAuthFilter` protects every endpoint except public catalog proxy reads:

- **Public Routes**: `OPTIONS /**` and `GET /api/v1/catalog/**`.
- **Authenticated Routes**: All `/api/v1/carts/**`, `/api/v1/checkout`, and `/api/v1/orders/**` endpoints require either:
  - `Authorization: Bearer <HS256_JWT>` — the filter also checks `sub` or `email` matches the `{userId}` path segment / `X-User-Id` header / `userId` query param (unless `ROLE_ADMIN` is present in `roles`), returning `403 Forbidden` otherwise.
  - **OR** `X-Internal-Service-Secret: scaler-ecomm-internal-secret-2026` for trusted internal microservice calls or local testing.

---

## Running Locally

### Prerequisites

- **Java 21**
- **MongoDB** running on `localhost:27017`
- **Apache Kafka** running on `localhost:9092`
- **Dependent Services** (for full end-to-end cart/checkout flows):
  - `productcatalougeservice` on `http://localhost:8082`
  - `ordermanagementservice` on `http://localhost:8085`

### Start Dependencies (Example via Docker)

```bash
docker run -d --name cart-mongo \
  -e MONGO_INITDB_ROOT_USERNAME=admin \
  -e MONGO_INITDB_ROOT_PASSWORD=secretpassword \
  -p 27017:27017 \
  mongo:7
```

### Build & Run

```bash
# Build executable JAR
./gradlew clean bootJar

# Start on port 8081
./gradlew bootRun
```

---

## API Endpoints Summary

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/catalog/products` | Public | Proxy browse/search catalog products (`q`, `page`, `size`) |
| `GET` | `/api/v1/carts/{userId}` | Required | Get user cart (cache-backed, synced with catalog) |
| `POST` | `/api/v1/carts/{userId}/items` | Required | Add item by `productId` or `productSlug` (auto-creates cart) |
| `PUT` | `/api/v1/carts/{userId}/items/{productId}` | Required | Update item quantity (`0` removes item) |
| `DELETE` | `/api/v1/carts/{userId}/items/{productId}` | Required | Remove item from cart |
| `DELETE` | `/api/v1/carts/{userId}` | Required | Clear all items from cart |
| `POST` | `/api/v1/carts/{userId}/checkout` | Required | Checkout a user's cart and create order |
| `GET` | `/api/v1/carts/{userId}/orders` | Required | List orders placed by `userId` |
| `POST` | `/api/v1/checkout` | Required | Alternate checkout endpoint (`request.userId` or `X-User-Id` header) |
| `GET` | `/api/v1/orders/{orderNumber}` | Required | Retrieve order details by order number |
| `GET` | `/api/v1/orders` | Required | List orders by `userId` query param or `X-User-Id` header |

---

## cURL Examples

Set shared variables before running the commands below (use either `Authorization: Bearer <JWT>` from `usermanagementservice` or `X-Internal-Service-Secret`):

```bash
BASE_URL="http://localhost:8081"
USER_ID="user-123"
INTERNAL_SECRET="scaler-ecomm-internal-secret-2026"
```

### Public Catalog Proxy

#### 1. Browse Products via Cart Catalog Proxy
```bash
curl -sS "${BASE_URL}/api/v1/catalog/products?q=laptop&page=0&size=8"
```

---

### Cart Operations (Authenticated)

#### 2. Get User Cart
```bash
curl -sS "${BASE_URL}/api/v1/carts/${USER_ID}" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"
```

#### 3. Add Item to Cart
When `productcatalougeservice` is running, providing `productId` (or `productSlug`) and `quantity` is sufficient:

```bash
curl -i -X POST "${BASE_URL}/api/v1/carts/${USER_ID}/items" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}" \
  -d '{
    "productId": 1,
    "quantity": 2
  }'
```

Adding with optional fallback snapshot fields (if catalog service is unreachable):

```bash
curl -i -X POST "${BASE_URL}/api/v1/carts/${USER_ID}/items" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}" \
  -d '{
    "productId": 1,
    "productSlug": "aura-anc-wireless-headphones",
    "sku": "AUD-WH1000-01",
    "productName": "Aura ANC Wireless Headphones",
    "brand": "SoundWave",
    "unitPrice": 299.99,
    "originalUnitPrice": 349.99,
    "currency": "USD",
    "quantity": 1
  }'
```

#### 4. Update Cart Item Quantity
Setting `quantity` to `0` deletes the item from the cart.

```bash
curl -sS -X PUT "${BASE_URL}/api/v1/carts/${USER_ID}/items/1" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}" \
  -d '{"quantity": 3}'
```

#### 5. Remove Single Item from Cart
```bash
curl -sS -X DELETE "${BASE_URL}/api/v1/carts/${USER_ID}/items/1" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"
```

#### 6. Clear Entire Cart
```bash
curl -sS -X DELETE "${BASE_URL}/api/v1/carts/${USER_ID}" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"
```

---

### Checkout & Order Retrieval (Authenticated)

#### 7. Checkout User Cart (Card Payment)
```bash
curl -i -X POST "${BASE_URL}/api/v1/carts/${USER_ID}/checkout" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}" \
  -d '{
    "deliveryAddress": {
      "fullName": "Hitesh Jha",
      "phoneNumber": "+919876543210",
      "email": "hitesh@example.com",
      "addressLine1": "221B Residency Road",
      "addressLine2": "Suite 4B",
      "city": "Bengaluru",
      "state": "Karnataka",
      "postalCode": "560025",
      "country": "India",
      "deliveryInstructions": "Leave at security desk"
    },
    "payment": {
      "method": "CREDIT_CARD",
      "cardHolderName": "Hitesh Jha",
      "cardLast4": "4242",
      "cardBrand": "VISA",
      "expiryMonth": 12,
      "expiryYear": 2028,
      "preferredGateway": "STRIPE"
    },
    "orderNotes": "Handle with care"
  }'
```

#### 8. Alternate Checkout Endpoint (`/api/v1/checkout` with UPI)
```bash
curl -i -X POST "${BASE_URL}/api/v1/checkout" \
  -H "Content-Type: application/json" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}" \
  -H "X-User-Id: ${USER_ID}" \
  -d '{
    "userId": "user-123",
    "deliveryAddress": {
      "fullName": "Hitesh Jha",
      "phoneNumber": "+919876543210",
      "email": "hitesh@example.com",
      "addressLine1": "221B Residency Road",
      "city": "Bengaluru",
      "state": "Karnataka",
      "postalCode": "560025",
      "country": "India"
    },
    "payment": {
      "method": "UPI",
      "upiId": "hitesh@okicici",
      "preferredGateway": "RAZORPAY"
    }
  }'
```

#### 9. List Orders for User
```bash
# Via carts resource
curl -sS "${BASE_URL}/api/v1/carts/${USER_ID}/orders" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"

# Via orders query endpoint
curl -sS "${BASE_URL}/api/v1/orders?userId=${USER_ID}" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"
```

#### 10. Get Single Order by Order Number
```bash
curl -sS "${BASE_URL}/api/v1/orders/ORD-20261203-ABC123" \
  -H "X-Internal-Service-Secret: ${INTERNAL_SECRET}"
```

#### Optional: Authenticate with a User Bearer JWT
```bash
curl -sS "${BASE_URL}/api/v1/carts/${USER_ID}" \
  -H "Authorization: Bearer <YOUR_HS256_JWT_TOKEN>"
```

---

## Kafka Event Schema (`cart.events`)

Every cart mutation emits a JSON `CartEvent` message keyed by `userId`:

```json
{
  "eventId": "c1a9f1d0-6d7b-4f82-9b14-2c1d9e0f4a11",
  "eventType": "CART_ITEM_ADDED",
  "userId": "user-123",
  "productId": 1,
  "productName": "Aura ANC Wireless Headphones",
  "quantity": 2,
  "unitPrice": 299.99,
  "totalCartQuantity": 2,
  "estimatedTotal": 599.98,
  "currency": "USD",
  "occurredAt": "2026-12-03T09:50:12.451Z"
}
```

Supported `eventType` values: `CART_ITEM_ADDED`, `CART_ITEM_UPDATED`, `CART_ITEM_REMOVED`, `CART_CLEARED`.

---

## Error Response Format

| HTTP Status | Trigger |
|---|---|
| `400 Bad Request` | Empty cart on checkout, invalid payment payload, invalid JSON/enum, or validation errors (`fieldErrors` map) |
| `401 Unauthorized` | Missing or expired JWT token and missing internal secret |
| `403 Forbidden` | JWT `sub`/`email` does not match requested `{userId}` (for non-admin users) |
| `404 Not Found` | Cart item, user cart, or order number not found |
| `409 Conflict` | Requested quantity exceeds available stock |
| `503 Service Unavailable` | Downstream `productcatalougeservice` or `ordermanagementservice` unavailable |
