# StockLock — Concurrency-Safe Inventory & Flash-Sale Platform

StockLock is a full-stack inventory management and flash-sale reservation platform built with **Java 25**, **Spring Boot 4.1.2**, **PostgreSQL (Neon)**, **React 19**, **TypeScript**, and **Tailwind CSS**, localized for the Indian market (`INR ₹`, `en-IN`, `Asia/Kolkata` IST).

---

## Architecture

```mermaid
flowchart LR
    U["Customer / Seller Browser"] -->|"HTTPS (React 19 + Vite)"| FE["Cloudflare Pages / Vite"]
    FE -->|"REST API + JWT Bearer"| BE["Spring Boot 4.1.2 (Java 25)"]
    BE -->|"HikariCP + Pessimistic/Optimistic Locking"| DB[("Neon PostgreSQL 16+ (Flyway V1-V4)")]
    BE -->|"Signed Multipart Upload / Destroy (invalidate=true)"| CL["Cloudinary CDN"]
    U -->|"Fast Image Delivery"| CL
    SCHED["Expiration Scheduler (60s)"] -->|"Expires PENDING Holds"| DB
```

---

## Key Features

- **Role-Based Authentication & Security:** Stateless JWT (`JJWT`), `BCrypt(12)` password hashing, `CUSTOMER` and `SELLER` roles, strict ownership checks, and CORS configuration.
- **Seller Catalog & Inventory Engine:** Create/edit/activate/deactivate products, initialize & adjust inventory (`onHand`, `reserved`, `available`), and upload/replace/delete product images via Cloudinary.
- **Concurrency-Safe Flash-Sale Engine:**
  - Campaign lifecycle: `DRAFT` → `SCHEDULED` → `ACTIVE` → `ENDED` / `CANCELLED`.
  - Pessimistic row-level locking (`SELECT ... FOR UPDATE`) and database `CHECK` constraints prevent overselling and negative inventory.
  - Per-customer purchase limits enforced atomically via `flash_sale_customer_counters`.
  - Idempotent reservation creation (`idempotencyKey`) prevents duplicate holds on retries.
  - Background scheduler automatically expires unconfirmed `PENDING` holds and releases stock back to the pool.
- **India Localization:** `INR (₹)` currency formatting (`en-IN`), Indian number grouping, `DD/MM/YYYY` dates, and 24-hour `Asia/Kolkata` (IST) timestamps.

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 25, Spring Boot 4.1.2, Spring Security 7, Spring Data JPA / Hibernate 7, Flyway, Maven, JJWT |
| **Database** | PostgreSQL (Neon serverless in production, PostgreSQL 16 Testcontainers & H2 in tests) |
| **Image Storage** | Cloudinary Free CDN (backend-validated JPEG/PNG/WebP magic bytes, max 2 MB, `invalidate=true`) |
| **Frontend** | React 19, Vite 6, TypeScript 5.8, Tailwind CSS v4, React Router 7, Lucide Icons |

---

## Workflows

- **Customer:** Browse active catalog (`/products`) with PostgreSQL-safe search/category/sort → inspect live stock (`/products/:id`) → browse active flash drops (`/flash-sales`) → reserve limited stock (`/flash-sales/:id`) → confirm or cancel pending holds (`/reservations`).
- **Seller:** Register/sign in → view live KPIs (`/seller`) → manage products, inventory & Cloudinary images (`/seller/products`, including device upload & mobile camera capture) → create, schedule, activate, end, or cancel flash-sale campaigns (`/seller/campaigns`).

---

## Local Setup

### Prerequisites
- Java 25 JDK
- Maven 3.9+
- Node.js 20+ & npm
- PostgreSQL database (or Neon connection strings)
- Free Cloudinary account (optional for basic startup; required for image uploads)

### 1. Backend (`D:\StockLock\backend`)
1. Copy `backend/.env.example` to `backend/.env` and fill in your values.
2. Start the backend:
   ```powershell
   cd backend
   mvn spring-boot:run
   ```
   Flyway automatically validates and applies `V1`–`V4` migrations on startup.
   Health endpoints:
   - `http://localhost:8080/api/v1/health`
   - `http://localhost:8080/actuator/health`

### 2. Frontend (`D:\StockLock\frontend`)
1. Copy `frontend/.env.example` to `frontend/.env` (`VITE_API_BASE_URL=http://localhost:8080`).
2. Install dependencies and start Vite:
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
   Open `http://localhost:5173`.

---

## Environment Variables

### Backend (`backend/.env` or container environment)
| Variable | Description |
| :--- | :--- |
| `DATABASE_URL` | Pooled PostgreSQL JDBC URL (used by Hibernate/HikariCP) |
| `DATABASE_URL_DIRECT` | Direct (unpooled) PostgreSQL JDBC URL (used by Flyway migrations) |
| `JWT_SECRET` | Base64-encoded secret (>= 32 bytes) for signing JWT tokens |
| `FRONTEND_ORIGIN` | Allowed CORS origin for the deployed frontend (defaults to `http://localhost:5173`) |
| `PORT` | HTTP server port (optional; defaults to `8080`) |
| `CLOUDINARY_CLOUD_NAME` | Cloudinary cloud name for product image storage |
| `CLOUDINARY_API_KEY` | Cloudinary API key (server-side only) |
| `CLOUDINARY_API_SECRET` | Cloudinary API secret (server-side only; never exposed to frontend) |

### Frontend (`frontend/.env` or build environment)
| Variable | Description |
| :--- | :--- |
| `VITE_API_BASE_URL` | Base URL of the StockLock backend API (e.g., `http://localhost:8080`) |

---

## Database & Flyway Migrations

- `V1__create_initial_schema.sql`: `app_users`, `products`, `inventory` tables and non-negative stock constraints.
- `V2__enforce_case_insensitive_email_uniqueness.sql`: Case-insensitive unique email index.
- `V3__create_flash_sale_schema.sql`: `flash_sale_campaigns`, `flash_sale_customer_counters`, `flash_sale_reservations`, accounting invariants, and partial pending-expiration index.
- `V4__add_product_image_public_id.sql`: Adds nullable `image_public_id` to `products` for Cloudinary asset replacement/deletion.

---

## Testing & Build Commands

```powershell
# Backend full regression (includes H2 + PostgreSQL 16 Testcontainers suites)
cd backend
mvn clean test

# Frontend typecheck and production build
cd frontend
npm run typecheck
npm run build
```

---

## Docker Build & Run (Backend)

```powershell
cd backend
docker build -t stocklock-backend:local .
docker run --rm -p 8080:8080 --env-file .env stocklock-backend:local
```

---

## Proposed Deployment Architecture & Free-Tier Limitations

- **Frontend:** Cloudflare Pages Free (`frontend/public/_redirects` handles SPA deep links) with `VITE_API_BASE_URL` pointing to the backend URL.
- **Backend:** Containerized Spring Boot on a free PaaS (e.g., Render Free Web Service via `backend/Dockerfile`).
- **Database & Images:** Existing Neon PostgreSQL Free + Cloudinary Free CDN.
- **Known Free-Tier Limitations:**
  - **512 MB RAM Limit:** `backend/Dockerfile` uses `-XX:+UseSerialGC -XX:MaxRAMPercentage=65.0 -Xss512k` to fit within 512 MB; sustained heavy concurrency may still face memory pressure compared to a 1 GB+ instance.
  - **Cold Starts:** Free backend instances spin down after inactivity (15 minutes on Render Free), causing a ~30–60s cold start on the first request; Neon serverless also scales to zero after 5 minutes idle (~1–2s wake).
  - **Cloudinary Free Quota:** 25 monthly credits shared across storage, bandwidth, and transformations.

---

## Current Project Status

- **Backend:** Phases 1–5B + P0 (PostgreSQL search fix) + P1/P1.1 (Cloudinary upload & CDN invalidation) complete (`212/212` tests passing across 30 classes).
- **Frontend:** Storefront, Seller Dashboard, India localization (`INR ₹`, `en-IN`, `Asia/Kolkata`), P4/P4.1/P4.2 responsive & navigation fixes complete (`typecheck` & `build` passing).
- **Demo Data:** 8 Indian-market demo products and 4 flash-sale campaigns (3 `ACTIVE`, 1 `SCHEDULED`) seeded in Neon.
- **Next:** Ready for GitHub push and production deployment.
