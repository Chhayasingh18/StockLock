# StockLock — P4 Full Interactive Regression Report

**Executed:** 2026-12-05 (IST)  
**Environment:** Backend (`http://localhost:8080`, PID `39672`), Frontend (`http://localhost:5173`, PID `18512`), Neon PostgreSQL (Flyway `V4`), Cloudinary CDN.

---

## 1. Preflight Results
- **Git Status:** `On branch main` (`No commits yet`; untracked `.gitignore`, `backend/`, `frontend/`, `p2-demo-catalog-execution-report.md`). **PASS**
- **Running Processes & Health:**
  - Backend `PID 39672` (`GET /api/v1/health` → `200 UP`, `GET /actuator/health` → `200 UP`). **PASS**
  - Frontend `PID 18512` (`http://localhost:5173` → `200 OK`). **PASS**
- **Frontend Typecheck & Build:** `npm run typecheck` (`0` errors) and `npm run build` (`vite build` in `7.17s`). **PASS**
- **Data Integrity:** Zero database resets, zero P2 re-seeds; all 8 approved demo products and 4 campaigns preserved. **PASS**

---

## 2. Customer Storefront Regression (Browser + Live API)
- **Homepage (`/`) at `1440x900`, `768x1024`, `390x844` (Guest):** 3 Live Flash Sales and 4 Featured Products render with INR (`₹`) prices, 2 Cloudinary images + `"No image"` fallbacks, `0` console/network errors, `0` horizontal overflow. **PASS**
- **Logged-in Customer Homepage Hero CTA (`/` at `1440x900` & `390x844`):** `"My Reservations"` button renders white text on a white background (invisible label). **FAIL** *(Bug #1)*
- **Products Catalog (`/products`):** 9 products loaded, search (`Keyboard`), category filter, Apply, and all 4 sort options work (`HTTP 200`, `0` failed requests). Minor: category placeholder slightly clips at `768px`. **PASS**
- **Product Detail (`/products/:id`):** Tested both with Cloudinary image (`boAt Rockerz 550`, `₹1,999.00`) and without image (`Milton Flask`, `"No image"` fallback). **PASS**
- **Flash Sales List (`/flash-sales`) & Active Detail (`/flash-sales/:id`):** 3 ACTIVE drops render with `productImageUrl`, `₹` pricing, IST `DD/MM/YYYY, HH:mm` dates. **PASS**
- **Scheduled Campaign Visibility (`/flash-sales/48eff61d-...`):** Browser shows `"Flash sale not available"`; API returns `HTTP 404`. **PASS**
- **Customer `/reservations` (`1440x900`, `768x1024`, `390x844`):** Reservations list & detail modal render cleanly with IST `DD/MM/YYYY, HH:mm` timestamps and `0` horizontal overflow. **PASS**
- **Customer Tablet Navbar (`768x1024`):** Logged-in navbar wraps `Flash Sales` / `My Reservations` and clips the `CUSTOMER` badge and `Sign out` button off the right edge. **FAIL** *(Bug #2)*
- **Interactive UI Clicks on Customer Registration (`/register/customer`) & UI Reserve/Confirm/Cancel Buttons:** Verified at API level (see Section 6); not re-clicked in browser UI. **BLOCKED (Browser subagent step budget / scope)**

---

## 3. Seller Dashboard Regression (Browser + Live API)
- **Seller Login & `/seller` Overview (`demo.seller@stocklock.in`):** Verified `Products: 8`, `Flash Campaigns: 4` (`3 currently ACTIVE`), `Flash Units Sold: 0`, `Pending Holds: 0`, `0` horizontal overflow, `0` console/network errors at `1440x900`, `768x1024`, `390x844`. **PASS**
- **`/seller/products`:** All 8 demo products render with `₹` prices, 4 Cloudinary thumbnails, 4 fallback icons. Read-only Inventory modal (`boAt Rockerz 550`: `60 / 15 / 45`) and Edit modal (`Replace Image`, `Take Photo`, `Remove` / `Choose Image`) verified. Minor: `+ New Product` wraps onto 2 lines at `768px`, and mobile `390px` requires horizontal scrolling inside the table card. **PASS**
- **`/seller/campaigns`:** All 4 campaigns (`3 ACTIVE`, `1 SCHEDULED`) render with INR prices and IST dates. **PASS**

---

## 4. Authentication & Authorization Results (Live API + Browser)
- **Unauthenticated Route Guards (`/reservations`, `/seller`):** Redirect cleanly to `/login` in browser. **PASS**
- **Guest API Restrictions (`/auth/me`, `/seller/products`, `/customer/reservations`):** All return `HTTP 401`. **PASS**
- **Invalid JWT (`/auth/me`):** Returns `HTTP 401`. **PASS**
- **Customer → Seller APIs (`/seller/products`):** Returns `HTTP 403`. **PASS**
- **Seller → Customer APIs (`/customer/reservations`):** Returns `HTTP 403`. **PASS**
- **Cross-Seller Ownership (`Seller 1` accessing `Demo Seller`'s product & campaign):** Both return `HTTP 403`. **PASS**

---

## 5. Image Upload & CDN Results (Disposable Test Product `E2E-IMG-TEST-01`)
- **Spoofed MIME/Bytes Validation:** Rejected with `HTTP 400`. **PASS**
- **Oversized (`> 2 MB`) Validation:** Rejected with `HTTP 400`. **PASS**
- **Multipart Upload #1, Replacement #2, & Deletion:** Upload #1 `HTTP 200` → Replace #2 `HTTP 200` → Delete `HTTP 200` (`imageUrl: null`). **PASS**
- **4 Approved Demo Product Images on Cloudinary CDN:** All 4 verified `HTTP 200` (`image/jpeg`) in browser and API. **PASS**

---

## 6. Flash-Sale & Reservation Results (Disposable Campaign on `E2E-IMG-TEST-01`)
- **Create → Schedule → Activate → End Campaign:** `201` / `200` (`ENDED`, `sold=1`, `released=3`). **PASS**
- **Reservation Create (`201`) → Idempotent Replay (`200`, same ID) → Confirm (`200`, `CONFIRMED`) → Cancel (`200`, `CANCELLED`):** All **PASS**.
- **Live 10-Minute Scheduler Expiration against Neon:** Covered by 5 automated Postgres tests (`FlashSaleBulkExpirationPostgresTest`), not waited out live for 10 minutes. **BLOCKED (Time constraint)**

---

## 7. API / Backend Automated Test Results (`mvn clean test`, Java 25)
- **Result:** **BUILD SUCCESS** (`06:29 min`) — **PASS**
- **Test Classes:** `30`
- **Tests Run:** `212`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- Includes PostgreSQL 16 Testcontainers suites (`ProductSearchPostgresTest`, `FlywayV3MigrationPostgresTest`, `FlywayV4MigrationPostgresTest`, `FlashSale*PostgresTest`), Auth, Inventory, Product Image, Scheduler, and Security tests.

---

## 8. Responsive Testing Results (`1440x900`, `768x1024`, `390x844`)
- **Desktop (`1440x900`):** Clean across all pages, except **Bug #1** (`My Reservations` hero button contrast when logged in as customer). **PASS (with Bug #1)**
- **Tablet (`768x1024`):** Clean on public/seller pages, except **Bug #2** (logged-in customer navbar clips `CUSTOMER` badge & `Sign out`), plus minor `+ New Product` button wrapping and category placeholder clipping. **FAIL (Bug #2)**
- **Mobile (`390x844`):** `0` body horizontal overflow across storefront & seller pages (seller tables scroll horizontally inside `overflow-x-auto` card containers). **PASS (with Bug #1)**

---

## 9. Confirmed Bugs (With Severity & Exact Files)

1. **HIGH / MEDIUM — Logged-in Customer Homepage `"My Reservations"` Hero Button Invisible Text**
   - **File:** [StorefrontHomePage.tsx](file:///D:/StockLock/frontend/src/pages/storefront/StorefrontHomePage.tsx#L97-L105)
   - **Reproduction:** Log in as a Customer (`e2e.customer.20261202@stocklock.test`), navigate to `http://localhost:5173/`.
   - **Expected:** White button with dark slate text (`"My Reservations"`).
   - **Actual:** Renders as a solid white rectangle (white text on white background) because `Button` `variant="secondary"` (`bg-slate-900 text-white`) overrides `className="bg-white text-slate-900"` in Tailwind v4 cascade.
   - **Fix:** Use `!bg-white !text-slate-900 hover:!bg-slate-100` (matching the `!` override pattern used on `"Browse Catalog"`).

2. **MEDIUM — Logged-in Top Navbar Clips on Tablet (`768px`)**
   - **File:** [StorefrontLayout.tsx](file:///D:/StockLock/frontend/src/components/layout/StorefrontLayout.tsx#L55-L88)
   - **Reproduction:** Log in as a Customer, open `/reservations` at `768x1024`.
   - **Expected:** All nav links, user badge, and `Sign out` button fit cleanly or collapse into the mobile menu toggle.
   - **Actual:** `md:flex` tries to fit logo, 3 nav links, long email, `CUSTOMER` badge, and `Sign out` on `768px`, wrapping links and clipping `CUSTOMER` + `Sign out` off the right edge.
   - **Fix:** Change desktop navbar breakpoint from `md:flex` / `md:hidden` to `lg:flex` / `lg:hidden` (1024px) and add `whitespace-nowrap` on nav links.

3. **LOW — Minor Tablet Button Wrap & Filter Placeholder Clipping**
   - **Files:** [SellerProductsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerProductsPage.tsx) (`New Product` button missing `whitespace-nowrap`), [ProductsPage.tsx](file:///D:/StockLock/frontend/src/pages/storefront/ProductsPage.tsx) (category input width at `768px`).

---

## 10. Tests Blocked by Environment / Tool Limitations
- Interactive browser click-through of Customer Registration (`/register/customer`), Customer Reserve/Confirm/Cancel UI buttons, and Seller Product/Campaign UI modals (verified via live APIs & automated backend tests instead).
- Live 10-minute Neon wait for `ReservationExpirationScheduler` (verified via PostgreSQL Testcontainers `FlashSaleBulkExpirationPostgresTest`).

---

## 11. Overall Assessment & Recommended Next Step
- **Assessment:** Backend (`212/212` tests, P0, P1, P1.1, P2 data) is **solid**. Frontend has **2 concrete UI bugs** caught by P4 (`"My Reservations"` hero button contrast + `768px` tablet navbar clipping).
- **Recommended Next Step:** With your approval, fix the 2 confirmed UI bugs (+ minor `whitespace-nowrap` on `New Product`) in a quick **P4.1 UI Bugfix** pass, verify `npm run typecheck` + `npm run build` + browser check, and then move to **GitHub & Production Deployment Preparation**.
