# StockLock — P3 India Localization, Usability & Visual Consistency Audit

**Executed:** 2026-12-05 (IST) — **STRICTLY READ-ONLY**  
**Scope:** Complete customer storefront, seller dashboard, formatting utilities, accessibility, responsiveness, and missing demo product image plan.

---

## 1. Already Correct (Verified)
- **INR Currency (`en-IN` / `₹`):** [format.ts](file:///D:/StockLock/frontend/src/utils/format.ts#L1-L16) formats prices using `Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', minimumFractionDigits: 2, maximumFractionDigits: 2 })` (e.g., `₹1,999.00`, `₹8,499.00`). No `USD`, `en-US`, or `$` currency strings remain in UI components.
- **IST Date & 24-Hour Time (`Asia/Kolkata`):** `formatDateTime` in [format.ts](file:///D:/StockLock/frontend/src/utils/format.ts#L18-L32) uses `'en-IN'`, `timeZone: 'Asia/Kolkata'`, `DD/MM/YYYY`, and `hour12: false` (`DD/MM/YYYY, HH:mm`). Backend persists UTC `Instant` / `TIMESTAMPTZ` values.
- **Real Data & No Dummy Actions:** All storefront stock badges, reservation countdowns, seller KPI cards, and campaign accounting bars are derived from live API responses. Destructive actions (`Deactivate`, `Cancel`, `End`) require `ConfirmDialog` confirmation.
- **Responsive & Accessibility Baseline:** P4.1 and P4.2 fixes verified at `1440x900`, `768x1024`, and `390x844` with `0` console errors, `0` failed requests, proper `<label htmlFor>` associations, and visible focus rings.

---

## 2. Confirmed Issues (Read-Only Findings)

| # | Severity | Issue & Evidence | Affected Files / Screens | Recommended Minimal Fix |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **Low** | **USD-scale default campaign price (`'19.99'`):** Create Campaign modal pre-fills `campaignPrice` with `'19.99'`. | [SellerCampaignsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerCampaignsPage.tsx#L64) | Change default to `'999.00'` (or empty `''` with `placeholder="999.00"`). |
| **2** | **Low** | **`formatNumber()` (`en-IN`) unused for quantities & KPIs:** Counts (`availableQuantity`, `onHandQuantity`, `totalProducts`, `soldQuantity`, etc.) render raw numbers without Indian digit grouping. | [SellerOverviewPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerOverviewPage.tsx), [SellerProductsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerProductsPage.tsx), [SellerCampaignsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerCampaignsPage.tsx), [ProductDetailPage.tsx](file:///D:/StockLock/frontend/src/pages/storefront/ProductDetailPage.tsx), [FlashSaleCard.tsx](file:///D:/StockLock/frontend/src/components/storefront/FlashSaleCard.tsx), [FlashSaleDetailPage.tsx](file:///D:/StockLock/frontend/src/pages/storefront/FlashSaleDetailPage.tsx) | Wrap displayed counts/quantities with `formatNumber(...)`. |
| **3** | **Low** | **Campaign `datetime-local` inputs lack timezone hint:** `Starts At` and `Ends At` do not indicate that browser local time (IST) is expected. | [SellerCampaignsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerCampaignsPage.tsx#L530-L545) | Update labels to `"Starts At (Local / IST)"` and `"Ends At (Local / IST)"`. |
| **4** | **Low** | **Seller Campaigns mobile table scroll (`390px`):** Campaigns list uses `overflow-x-auto` table on mobile rather than `sm:hidden` mobile cards like `SellerProductsPage`. | [SellerCampaignsPage.tsx](file:///D:/StockLock/frontend/src/pages/seller/SellerCampaignsPage.tsx#L272-L285) | Add `sm:hidden` mobile card list matching `SellerProductsPage` (optional). |
| **5** | **Low** | **Minor `ProductsPage` category input width at `768px` & `imgError` prop reset:** Category placeholder slightly clips at `768px`; `imgError` does not reset if `imageUrl` updates in-place. | [ProductsPage.tsx](file:///D:/StockLock/frontend/src/pages/storefront/ProductsPage.tsx), [ProductCard.tsx](file:///D:/StockLock/frontend/src/components/storefront/ProductCard.tsx), [FlashSaleCard.tsx](file:///D:/StockLock/frontend/src/components/storefront/FlashSaleCard.tsx) | Slightly widen/adjust filter grid at `sm:`/`md:`; reset `imgError` when URL changes. |

---

## 3. Missing Demo Product Images Plan (Stage 2)
Four P2 demo products currently display the clean `"No image"` / `<Package />` fallback:
1. `Anker 65W GaN II USB-C Fast Charger (India Plug)` (`IN-ACC-001`, `43802663-ce47-4ea8-922d-76916aa5bb2b`)
2. `Portronics Toad Ergo Vertical Wireless Mouse` (`IN-ACC-002`, `2e10bfc0-0723-4035-a2c5-8a379b60a39a`) — *also linked to active campaign `Portronics Toad Ergo Work-From-Home Drop`*
3. `Milton Thermosteel Flip Lid Flask (1000 ml)` (`IN-HOM-001`, `d5e9c5c5-8be7-4cc6-9d0f-7547102ac0ac`)
4. `Agaro Imperial 15-Bar Espresso Coffee Maker` (`IN-HOM-002`, `ef951f3d-24ba-4197-a5d3-11f0a1f7939e`)

**Approved Upload Workflow (when images are available):**
- Prepare 4 clean, unbranded neutral-grey studio product JPEGs (`800px` max, `~30–100 KB`, well under the `2 MB` limit) matching the 4 existing Cloudinary assets.
- Upload each via `POST /api/v1/seller/products/{id}/image` (or Seller Dashboard UI `Choose Image`) as `demo.seller@stocklock.in`, and verify `HTTP 200` on both the Cloudinary CDN URL and `PublicCampaignResponse.productImageUrl` (for `IN-ACC-002`).
- *Note:* Built-in `gemini-3.1-flash-image` quota resets on `2026-12-12`; until then, user-provided local product images can be uploaded immediately via the Seller UI or API.

---

## 4. Next Step
Awaiting your approval on whether to implement the **minimal P3 polish fixes (#1–#3 / #5 above)** and/or upload the 4 missing images before moving to **GitHub & Production Deployment Preparation**.
