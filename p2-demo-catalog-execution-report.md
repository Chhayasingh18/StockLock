# StockLock — P2 Indian Demo Catalog Execution Report

**Executed:** 2026-12-05 (IST)  
**Environment:** Local Backend (`http://localhost:8080`, PID `39672`), Local Frontend (`http://localhost:5173`, PID `18512`), Neon PostgreSQL (Flyway `V4`), Cloudinary CDN.

---

## 1. Demo Seller Account
- **Seller Name:** `BharatTech & Lifestyle India`
- **Email:** `demo.seller@stocklock.in`
- **Seller ID:** `ba10591c-e35a-4e87-84d0-19cc4a9fec9a`
- *(Password omitted from this file for security; provided separately in the session response.)*

---

## 2. Created Products, Inventory & Images (8/8 Active)

| SKU | Category | Product Name | Price (INR) | Initial Stock | Image Status | Product ID |
| :--- | :--- | :--- | ---: | ---: | :--- | :--- |
| `IN-AUD-001` | Audio | boAt Rockerz 550 Over-Ear Wireless Headphones | ₹1,999.00 | 60 (15 allocated) | Cloudinary JPEG (`HTTP 200`, `37.8 KB`) | `ab13dcd2-2424-4ddd-93fd-21e052d6fe99` |
| `IN-AUD-002` | Audio | Noise Buds VS104 ANC True Wireless Earbuds | ₹1,499.00 | 80 | Cloudinary JPEG (`HTTP 200`, `30.4 KB`) | `9b4a66d8-a23c-49a2-a12e-c4cbad6db61e` |
| `IN-ELC-001` | Electronics | Keychron K2 V2 Wireless Mechanical Keyboard | ₹8,499.00 | 35 (10 allocated) | Cloudinary JPEG (`HTTP 200`, `49.2 KB`) | `6a2fdfe6-3f8d-4aee-98c8-5428ffb56dc8` |
| `IN-ELC-002` | Electronics | Amazfit GTS 4 Mini Smart Watch | ₹6,999.00 | 45 | Cloudinary JPEG (`HTTP 200`, `34.3 KB`) | `6df7d31a-160e-403f-b0e2-0fe601c38d73` |
| `IN-ACC-001` | Accessories | Anker 65W GaN II USB-C Fast Charger (India Plug) | ₹2,799.00 | 75 | `null` (Pending seller upload; UI fallback) | `43802663-ce47-4ea8-922d-76916aa5bb2b` |
| `IN-ACC-002` | Accessories | Portronics Toad Ergo Vertical Wireless Mouse | ₹999.00 | 100 (20 allocated) | `null` (Pending seller upload; UI fallback) | `2e10bfc0-0723-4035-a2c5-8a379b60a39a` |
| `IN-HOM-001` | Home & Kitchen | Milton Thermosteel Flip Lid Flask (1000 ml) | ₹1,099.00 | 90 | `null` (Pending seller upload; UI fallback) | `d5e9c5c5-8be7-4cc6-9d0f-7547102ac0ac` |
| `IN-HOM-002` | Home & Kitchen | Agaro Imperial 15-Bar Espresso Coffee Maker | ₹9,499.00 | 25 | `null` (Pending seller upload; UI fallback) | `ef951f3d-24ba-4197-a5d3-11f0a1f7939e` |

---

## 3. Created Flash-Sale Campaigns (3 ACTIVE, 1 SCHEDULED)

| Campaign Name | Product SKU | Status | Campaign Price (INR) | Allocated / Remaining | Limit / User | Campaign ID |
| :--- | :--- | :--- | ---: | ---: | ---: | :--- |
| boAt Rockerz 550 Flash Drop | `IN-AUD-001` | `ACTIVE` | ₹1,299.00 | 15 / 15 | 2 | `77af4f16-1aa6-4dd1-8881-613bccbf26ef` |
| Keychron K2 V2 Creator Flash Sale | `IN-ELC-001` | `ACTIVE` | ₹6,499.00 | 10 / 10 | 1 | `b5bfaf2f-b719-41fa-ac98-2401a22a45a1` |
| Portronics Toad Ergo Work-From-Home Drop | `IN-ACC-002` | `ACTIVE` | ₹599.00 | 20 / 20 | 3 | `bc6d1727-8cb2-4cda-98bc-dee0027870f8` |
| Amazfit GTS 4 Mini Upcoming Drop | `IN-ELC-002` | `SCHEDULED` | ₹4,999.00 | 0 / 0 | 2 | `48eff61d-315a-4c6b-92f1-847778bdfb6e` |

---

## 4. Verification Summary
- **Public Catalog (`GET /api/v1/products`):** `totalElements = 9` (`8` new demo products + `1` preserved `E2E Mechanical Keyboard Pro`).
- **Public Active Campaigns (`GET /api/v1/flash-sales/campaigns`):** `totalElements = 3` (only the 3 `ACTIVE` campaigns are publicly visible; `SCHEDULED` campaign is excluded).
- **Cloudinary Images:** All 4 uploaded images returned `HTTP 200` with `Content-Type: image/jpeg` and appear in both product and campaign DTOs.
- **Preserved Records:** Existing E2E accounts, products, inventories, and campaigns were left untouched.
