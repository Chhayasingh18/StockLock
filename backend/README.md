# StockLock Backend

## Overview
StockLock is an enterprise-grade inventory and flash-sale management platform designed for high-concurrency stock tracking and lock guarantees. This service represents the core Spring Boot backend foundation and persistence architecture.

## Technologies Used
- **Java**: 25 (OpenJDK / Temurin LTS)
- **Spring Boot**: 4.1.2
- **Spring MVC**: `spring-boot-starter-webmvc`
- **Spring Security**: `spring-boot-starter-security`, `spring-security-test`
- **Spring Data JPA / Hibernate**: `spring-boot-starter-data-jpa`
- **Database Migrations**: `spring-boot-starter-flyway`, `flyway-database-postgresql`
- **Database Drivers**: PostgreSQL (`postgresql`), H2 in-memory (`h2`)
- **JWT**: JJWT 0.13.0 (`jjwt-api`, `jjwt-impl`, `jjwt-jackson`) — HS256 signed tokens
- **Validation**: Jakarta Bean Validation (`spring-boot-starter-validation`)
- **Monitoring**: Spring Boot Actuator (`spring-boot-starter-actuator`)
- **Testing**: JUnit 5, Mockito, Spring Boot Test (`spring-boot-starter-test`, `spring-boot-starter-webmvc-test`)
- **Build Tool**: Apache Maven

## Database Architecture: Neon PostgreSQL

StockLock utilizes a cloud-native PostgreSQL database hosted on Neon.

### Dual-Connection Architecture (Pooled vs. Direct)

Neon provides two distinct connection endpoints, both leveraged by StockLock for specific responsibilities:

1. **Pooled Connection (`DATABASE_URL`) — Application Runtime**:
   - Routes through Neon's integrated PgBouncer connection pooler (`-pooler` endpoint).
   - Designed for short-lived, high-throughput application transactional queries, reducing TCP and TLS connection overhead across concurrent requests.
   - Used by the Spring Boot application `DataSource` and HikariCP pool.

2. **Direct Connection (`DATABASE_URL_DIRECT`) — Flyway Migrations**:
   - Connects directly to the PostgreSQL compute instance without intermediate connection pooling.
   - Flyway requires unpooled direct connections because schema migrations execute DDL transactions, advisory locks, and session-level locks that are incompatible with transaction-level connection poolers.
   - Used exclusively by Flyway for versioned migrations (`V1__create_initial_schema.sql`).

### Persistence and Migrations
- **Spring Data JPA & Hibernate**: Provides Object-Relational Mapping (ORM) and repository abstractions. In production, Hibernate schema validation (`ddl-auto: validate`) verifies that JPA entities accurately match the underlying database schema without modifying tables automatically.
- **Flyway**: Manages database versioning and evolutionary migrations deterministically from `classpath:db/migration`. Flyway executes before Hibernate validation runs.

## Initial Database Schema (V1)
- `app_users`: User accounts with UUID primary key, unique email, BCrypt hash storage, and role constraints (`CUSTOMER`, `SELLER`, `ADMIN`).
- `products`: Product catalog linked to seller (`app_users`), with unique SKU per seller constraint, price formatting (`NUMERIC(12,2)`), and active flags.
- `inventory`: Inventory tracking with one-to-one relationship to `products` via `@MapsId`, optimistic locking version (`@Version`), and quantity check constraints (`on_hand_quantity >= reserved_quantity >= 0`).

## Prerequisites
- JDK 25 installed and configured on your `PATH` (or via `JAVA_HOME`).
- Apache Maven 3.9+ installed and accessible via `mvn`.
- A configured Neon PostgreSQL database with pooled and direct JDBC connection strings.

## Environment Configuration
Copy the template file to create your local `.env`:
```bash
cp .env.example .env
```
Populate `.env` with your secure Neon JDBC connection strings:
- `DATABASE_URL`: Pooled connection string (`jdbc:postgresql://...-pooler...`)
- `DATABASE_URL_DIRECT`: Direct unpooled connection string (`jdbc:postgresql://...`)
- `JWT_SECRET`: Base64-encoded HMAC-SHA256 signing secret (minimum 32 raw bytes). Generate with:
  ```bash
  openssl rand -base64 32
  ```
- `FRONTEND_ORIGIN` *(optional)*: Deployed frontend URL allowed by CORS (defaults to `http://localhost:5173`).

> **Security Note**: `backend/.env` is strictly excluded from Git tracking via `.gitignore`. Never commit or expose real database credentials or the JWT secret.

## How to Build and Run

### Run Automated Tests (H2 In-Memory)
The automated test suite runs completely offline using an in-memory H2 database in PostgreSQL compatibility mode with Flyway disabled:
```bash
mvn clean test
```

### Build Executable JAR
```bash
mvn clean package
```

### Start the Application Locally (with Neon)
When starting the application, Spring Boot imports the local `.env` file via `spring.config.import`:
```bash
mvn spring-boot:run
```

Or run the packaged JAR directly:
```bash
java -jar target/stocklock-backend-0.0.1-SNAPSHOT.jar
```

The application starts on port `8080`.

## Available Endpoints

### 1. Application Health Check
- **URL**: `GET http://localhost:8080/api/v1/health`
- **Description**: Returns application health, status, and dynamic UTC timestamp.
- **Sample Response** (`200 OK`):
  ```json
  {
    "application": "StockLock",
    "status": "UP",
    "timestamp": "2026-11-16T10:00:00.000Z"
  }
  ```

### 2. Spring Boot Actuator Health Endpoint
- **URL**: `GET http://localhost:8080/actuator/health`
- **Description**: Spring Boot standard system liveness check.
- **Sample Response** (`200 OK`):
  ```json
  {
    "status": "UP"
  }
  ```

### 3. Spring Boot Actuator Info Endpoint
- **URL**: `GET http://localhost:8080/actuator/info`
- **Description**: Basic application metadata.

### 4. Customer Registration
- **URL**: `POST http://localhost:8080/api/v1/auth/register/customer`
- **Access**: Public
- **Request Body**:
  ```json
  {
    "fullName": "Alice Customer",
    "email": "alice@example.com",
    "password": "Password123!"
  }
  ```
- **Response** (`201 Created`):
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "tokenType": "Bearer",
    "expiresInSeconds": 1800,
    "user": {
      "id": "123e4567-e89b-12d3-a456-426614174000",
      "email": "alice@example.com",
      "fullName": "Alice Customer",
      "role": "CUSTOMER"
    }
  }
  ```

### 5. Seller Registration
- **URL**: `POST http://localhost:8080/api/v1/auth/register/seller`
- **Access**: Public
- **Request Body**: Same schema as customer registration.
- **Response** (`201 Created`): Returns `AuthResponse` with `role: "SELLER"`.

### 6. User Login
- **URL**: `POST http://localhost:8080/api/v1/auth/login`
- **Access**: Public
- **Request Body**:
  ```json
  {
    "email": "alice@example.com",
    "password": "Password123!"
  }
  ```
- **Response** (`200 OK`): Returns `AuthResponse` with JWT token and user profile summary.

### 7. Current Authenticated User Profile
- **URL**: `GET http://localhost:8080/api/v1/auth/me`
- **Access**: Authenticated (`Authorization: Bearer <accessToken>`)
- **Response** (`200 OK`):
  ```json
  {
    "id": "123e4567-e89b-12d3-a456-426614174000",
    "email": "alice@example.com",
    "fullName": "Alice Customer",
    "role": "CUSTOMER"
  }
  ```

### 8. Public Product Catalog Listing
- **URL**: `GET http://localhost:8080/api/v1/products`
- **Access**: Public
- **Query Parameters**:
  - `name` / `search` *(optional)*: Case-insensitive search within product name.
  - `category` *(optional)*: Exact category filter.
  - `page` *(optional, default 0)*: Zero-based page index.
  - `size` *(optional, default 20)*: Page size.
  - `sort` *(optional, default `createdAt,desc`)*: Sort property and direction (e.g. `price,asc`).
- **Response** (`200 OK`):
  ```json
  {
    "content": [
      {
        "id": "8fa8b712-4c22-4e9b-b9f1-0a56e3b5e001",
        "sellerId": "123e4567-e89b-12d3-a456-426614174000",
        "sellerName": "Acme Electronics",
        "sku": "KB-MECH-01",
        "name": "Mechanical Keyboard RGB",
        "description": "Ergonomic clicky mechanical keyboard",
        "category": "Electronics",
        "price": 89.99,
        "imageUrl": "https://images.example.com/keyboard.jpg",
        "active": true,
        "createdAt": "2026-11-16T12:00:00Z",
        "updatedAt": "2026-11-16T12:00:00Z"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1,
    "first": true,
    "last": true
  }
  ```

### 9. Public Product Detail
- **URL**: `GET http://localhost:8080/api/v1/products/{id}`
- **Access**: Public
- **Response** (`200 OK`): Returns `ProductResponse` for active products. Returns `404 Not Found` for nonexistent or inactive products.

### 10. Seller Product Creation
- **URL**: `POST http://localhost:8080/api/v1/seller/products`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Request Body**:
  ```json
  {
    "sku": "MOUSE-WL-01",
    "name": "Wireless Ergonomic Mouse",
    "description": "Precision optical sensor mouse",
    "category": "Electronics",
    "price": 29.99,
    "imageUrl": "https://images.example.com/mouse.jpg"
  }
  ```
- **Response** (`201 Created`): Returns `ProductResponse` with seller ID bound to the authenticated user.

### 11. Seller Product Listing
- **URL**: `GET http://localhost:8080/api/v1/seller/products`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Response** (`200 OK`): Returns paginated list of all products (both active and inactive) owned by the calling seller.

### 12. Seller Product Detail
- **URL**: `GET http://localhost:8080/api/v1/seller/products/{id}`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Response** (`200 OK`): Returns `ProductResponse` if owned by caller. Returns `403 Forbidden` if owned by another seller.

### 13. Seller Product Update
- **URL**: `PUT http://localhost:8080/api/v1/seller/products/{id}`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Request Body**: Same schema as product creation. Ownership and ID cannot be modified.
- **Response** (`200 OK`): Returns updated `ProductResponse`.

### 14. Seller Product Status Toggle
- **URL**: `PATCH http://localhost:8080/api/v1/seller/products/{id}/status`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Request Body**:
  ```json
  {
    "active": false
  }
  ```
- **Response** (`200 OK`): Returns updated `ProductResponse` with modified `active` flag.

### 15. Seller Product Soft-Deactivation
- **URL**: `DELETE http://localhost:8080/api/v1/seller/products/{id}`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Behavior**: Sets `active = false` without physical database deletion, preserving foreign key and inventory integrity.
- **Response** (`204 No Content`)

### 16. Public Customer Stock Availability
- **URL**: `GET http://localhost:8080/api/v1/products/{productId}/stock`
- **Access**: Public (Unauthenticated)
- **Response** (`200 OK`):
  ```json
  {
    "productId": "8fa8b712-4c22-4e9b-b9f1-0a56e3b5e001",
    "availableQuantity": 85,
    "inStock": true
  }
  ```
- **Security**: Only returns stock for active products. Never leaks warehouse on-hand or reserved counts to customers.

### 17. Seller Initialize Inventory
- **URL**: `POST http://localhost:8080/api/v1/seller/products/{productId}/inventory`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Request Body**:
  ```json
  {
    "onHandQuantity": 100
  }
  ```
- **Response** (`201 Created`):
  ```json
  {
    "productId": "8fa8b712-4c22-4e9b-b9f1-0a56e3b5e001",
    "onHandQuantity": 100,
    "reservedQuantity": 0,
    "availableQuantity": 100,
    "updatedAt": "2026-11-16T12:00:00Z"
  }
  ```
- **Error Cases**: Returns `409 Conflict` if inventory is already initialized. Returns `403 Forbidden` if product belongs to another seller.

### 18. Seller Get Inventory
- **URL**: `GET http://localhost:8080/api/v1/seller/products/{productId}/inventory`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Response** (`200 OK`): Returns `InventoryResponse` with on-hand, reserved, and calculated available quantities.

### 19. Seller Adjust Inventory (Restock / Shrinkage)
- **URL**: `POST http://localhost:8080/api/v1/seller/products/{productId}/inventory/adjust`
- **Access**: Authenticated (`ROLE_SELLER`)
- **Concurrency**: Employs `PESSIMISTIC_WRITE` row-level database locking to guarantee atomic verification and updates.
- **Request Body**:
  ```json
  {
    "adjustmentQuantity": 50,
    "reason": "Restock from distributor shipment #77"
  }
  ```
- **Rules**:
  - Positive values restock; negative values record shrinkage. Zero is rejected (`400 Bad Request`).
  - Reductions that would drop on-hand below reserved stock are rejected (`409 Conflict`).
- **Response** (`200 OK`): Returns updated `InventoryResponse`.

## Security Architecture

- **Password Hashing**: BCrypt with strength `12`. Passwords and password hashes are never serialized or returned in any API response.
- **Authentication**: Stateless JWT using JJWT 0.13.0 with HMAC-SHA256 (`HS256`), signed using a secret validated at startup (minimum 256 bits).
- **Session Policy**: `SessionCreationPolicy.STATELESS` with CSRF disabled for Bearer token REST clients.
- **Role Escalation Protection**: Fixed endpoints for `CUSTOMER` and `SELLER` self-registration; `ADMIN` accounts cannot be provisioned via public registration APIs.
- **Account Status Enforcement**: `JwtAuthenticationFilter` validates user status (`enabled == true`) on every authenticated request, immediately revoking access if an account is disabled.
- **Anti-Enumeration Protection**: Generic authentication error messages (`Invalid email or password`) prevent email harvesting.
- **Case-Insensitive Email Integrity**: Enforced via PostgreSQL functional unique index (`LOWER(email)`) in Flyway migration `V2`.

## Package Architecture

```
com.stocklock
│
├── StockLockApplication.java       # Spring Boot bootstrap & entry point
│
├── auth                            # Authentication & registration module
│   ├── AuthController.java         # Public auth and /me REST controller
│   ├── AuthService.java            # Registration, login, and user profile service
│   ├── dto
│   │   ├── ApiErrorResponse.java   # Standardized error payload
│   │   ├── AuthResponse.java       # JWT token and user summary payload
│   │   ├── LoginRequest.java       # Login credentials DTO
│   │   ├── RegisterCustomerRequest.java # Customer registration DTO
│   │   ├── RegisterSellerRequest.java   # Seller registration DTO
│   │   └── UserSummaryResponse.java     # Sanitized user representation
│   └── exception
│       ├── EmailAlreadyExistsException.java # 409 Conflict
│       ├── InvalidCredentialsException.java # 401 Unauthorized
│       └── GlobalExceptionHandler.java      # Centralized exception handling
│
├── config                          # Configuration components
│   ├── JwtProperties.java          # Validated JWT configuration properties
│   └── SecurityConfig.java         # Security filter chain, BCrypt, and CORS
│
├── security                        # Security infrastructure
│   ├── CustomUserDetailsService.java # Spring Security user details loader
│   ├── JwtAuthenticationFilter.java  # Per-request JWT validation filter
│   ├── JwtTokenProvider.java        # JJWT 0.13.0 token generation & verification
│   └── UserPrincipal.java           # Spring Security UserDetails implementation
│
├── health                          # Health inspection module
│   ├── HealthController.java       # REST controller exposing /api/v1/health
│   ├── HealthService.java          # Service layer creating health status payload
│   └── dto
│       └── HealthResponse.java     # Immutable record representing the API contract
│
├── user                            # User domain module
│   ├── entity
│   │   ├── UserAccount.java        # User account JPA entity (maps to app_users)
│   │   └── UserRole.java           # User role enumeration (CUSTOMER, SELLER, ADMIN)
│   └── repository
│       └── UserAccountRepository.java # User persistence repository
│
├── product                         # Product catalog domain module
│   ├── controller
│   │   ├── ProductController.java  # Public customer catalog controller
│   │   └── SellerProductController.java # Authenticated seller product controller
│   ├── service
│   │   └── ProductService.java     # Product lifecycle & ownership business logic
│   ├── dto
│   │   ├── CreateProductRequest.java # Product creation validation DTO
│   │   ├── UpdateProductRequest.java # Product update validation DTO
│   │   ├── UpdateProductStatusRequest.java # Status toggle DTO
│   │   ├── ProductResponse.java    # Sanitized product representation
│   │   └── PagedResponse.java      # Generic paginated response envelope
│   ├── exception
│   │   ├── ProductNotFoundException.java # 404 Not Found
│   │   └── DuplicateSkuException.java    # 409 Conflict
│   ├── entity
│   │   └── Product.java            # Product JPA entity (maps to products)
│   └── repository
│       └── ProductRepository.java    # Product persistence repository with query filters
│
└── inventory                       # Inventory domain module
    ├── entity
    │   └── Inventory.java          # Inventory JPA entity with optimistic locking
    └── repository
        └── InventoryRepository.java # Inventory persistence repository
```

