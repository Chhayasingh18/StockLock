# StockLock — P5 GitHub & Production Deployment Readiness Audit

**Executed:** 2026-12-05 (IST) — **STRICTLY READ-ONLY**  
**Workspace:** `D:\StockLock` (`backend/`, `frontend/`, `.gitignore`)

---

## 1. GitHub Readiness
- **Git Status:** Branch `main`, `No commits yet`; `.gitignore`, `backend/`, `frontend/`, and phase reports are untracked.
- **`.gitignore` & `.env.example`:** Verified present. `git check-ignore -v backend/.env frontend/.env` confirms both `.env` files are ignored by `.gitignore` (line 17). Both `backend/.env.example` and `frontend/.env.example` exist.
- **Missing Before GitHub Push:**
  - `README.md` does **not** exist yet (`Test-Path README.md = False`).
  - Architecture diagram, local setup guide, env-var reference, API overview, and test/build commands need to be documented in `README.md`.
  - Phase markdown reports (`p2-*.md`, `p3-*.md`, `p4-*.md`, `p4.1-*.md`, `p4.2-*.md`, `p5-*.md`) at root should be organized (or excluded) before the initial portfolio commit.

---

## 2. Secret & Security Audit
- **Source Secret Scan:** Scanned `backend/src`, `frontend/src`, `pom.xml`, and `package.json` for Neon hostnames/passwords, Cloudinary cloud names/keys, JWT secrets, and E2E/demo passwords — **0 matches found**.
- **Security Config ([SecurityConfig.java](file:///D:/StockLock/backend/src/main/java/com/stocklock/config/SecurityConfig.java)):**
  - Stateless JWT (`BCrypt(12)`), role-based access (`SELLER`, `CUSTOMER`), strict CORS (`allowedOrigins` from `FRONTEND_ORIGIN`), `401`/`403` JSON handlers, and Actuator limited to `health,info` with `show-details: never`.
  - **Safe for initial Git commit:** Yes (once `README.md` is added).

---

## 3. Backend Deployment Readiness
- **Env-Var Compatibility:** [application.yml](file:///D:/StockLock/backend/src/main/resources/application.yml) uses `${DATABASE_URL}`, `${DATABASE_URL_DIRECT}`, `${JWT_SECRET}`, `${FRONTEND_ORIGIN}`, and `${CLOUDINARY_*}` with `optional:file:./.env[.properties]`, so cloud container env vars work without a `.env` file.
- **Gaps Found:**
  1. `server.port: 8080` is static instead of `port: ${PORT:8080}` (Render and other PaaS providers inject `PORT` dynamically).
  2. `backend/Dockerfile` is **missing** — required for reliable **Java 25** (`eclipse-temurin:25`) builds on Render/container hosts.
  3. **Heap/Memory Tuning:** Render Free has **512 MB RAM**, so Docker `ENTRYPOINT` should cap JVM memory (e.g., `-XX:MaxRAMPercentage=70.0` or `-Xmx320m`) to prevent OOM kills.

---

## 4. Frontend Deployment Readiness
- **API Base URL:** `frontend/src/api/client.ts` uses `import.meta.env.VITE_API_BASE_URL` at build time.
- **Build:** `npm run typecheck` and `npm run build` pass (`dist/` ~400 KB JS + 47 KB CSS).
- **Gap Found:** Missing SPA fallback routing rule (`frontend/public/_redirects` for Cloudflare Pages/Netlify or `vercel.json` for Vercel) so refreshing deep links (`/products/:id`, `/flash-sales/:id`, `/seller`) does not return `404`.

---

## 5. Database & Migration Readiness
- **Neon PostgreSQL:** Already live on Flyway **V4** (`V1–V4` validated), `jpa.hibernate.ddl-auto: validate`, `flyway.clean-disabled: true`, Hikari `maximum-pool-size: 5`, `minimum-idle: 0` (well-tuned for Neon serverless).
- **Data:** 8 Indian demo products, 8 inventories, 4 campaigns (3 `ACTIVE`, 1 `SCHEDULED`), and preserved E2E records are intact.

---

## 6. Cloudinary Readiness
- **Cloudinary Free Plan:** `25 monthly credits`, `$0`, no credit card required, server-side signed uploads + `invalidate=true` deletion active. Zero secrets in frontend bundle.

---

## 7. Hosting Options, Free-Tier Limitations & Billing Risks

| Layer | Option A *(Recommended)* | Option B | Billing & Sleep Risk |
| :--- | :--- | :--- | :--- |
| **Frontend** | **Cloudflare Pages Free** (`$0`, unlimited static bandwidth, commercial use allowed, `500` builds/mo) | **Vercel Hobby** (`$0`, `100 GB`/mo bandwidth, **non-commercial personal use only**) | Zero billing risk on Cloudflare Pages Free. |
| **Backend** | **Render Free Web Service + Docker** (`$0`, **no credit card required**, `750 hrs/mo`, `512 MB RAM`) | **Koyeb Free** (`$0`, `512 MB RAM`, **requires credit card + `$29` pre-auth hold**) | Render sleeps after **15 min** inactivity (~`1 min` cold start); suspends instead of billing if caps hit (no card on file). |
| **Database** | **Neon PostgreSQL Free** *(Keep existing)* (`1 GB/project`, `100 CU-hrs/mo`, no card) | Render Free Postgres *(Avoid: deleted after 30 days)* | Neon scales to zero after 5 min idle (~1–2s wake). |
| **Images** | **Cloudinary Free** *(Keep existing)* (`25 credits/mo`, no card) | Neon `BYTEA` *(Avoid: bloats 1 GB DB limit)* | Zero billing risk (no card on file). |

---

## 8. Missing Product Image Plan
4 P2 demo products (`Anker 65W GaN II Charger`, `Portronics Toad Ergo Mouse`, `Milton Thermosteel Flask`, `Agaro Espresso Coffee Maker`) currently use the `"No image"` fallback (`imageUrl: null`). Built-in `gemini-3.1-flash-image` quota resets `2026-12-12`; until then, user-supplied studio JPEGs (`<= 2 MB`) can be uploaded via `POST /api/v1/seller/products/{id}/image` or the Seller UI.

---

## 9. Blockers & Risks
1. **No `backend/Dockerfile` & `${PORT:8080}`:** Blocks Java 25 cloud deployment until added.
2. **No SPA `_redirects` / rewrite config:** Deep-link page refreshes will 404 on static hosting until added.
3. **Cold Starts (Render Free ~1 min + Neon ~1–2s):** First request after 15 min idle will be slow; UI already shows loading spinners, and `README.md` should note this honestly.
4. **No `README.md`:** Needed before sharing GitHub repo in portfolio/interviews.

---

## 10. Recommended Deployment Architecture
- **Frontend:** Cloudflare Pages (`VITE_API_BASE_URL=https://<render-app>.onrender.com`, with `public/_redirects`: `/* /index.html 200`).
- **Backend:** Render Free Web Service using `backend/Dockerfile` (`eclipse-temurin:25-jre-alpine`, `-XX:MaxRAMPercentage=70.0`, `PORT=${PORT:8080}`).
- **Database:** Existing **Neon PostgreSQL** (`V4`, `DATABASE_URL` + `DATABASE_URL_DIRECT`).
- **Images:** Existing **Cloudinary Free** (`CLOUDINARY_*` env vars on Render).
- **Total Monthly Cost:** **₹0 / $0** (no credit card required for Render, Cloudflare Pages, Neon, or Cloudinary).

---

## 11. Exact Next Action
With your approval, execute **P5.1 – Production Config & Documentation Prep**:
1. Add `server.port: ${PORT:8080}` in `application.yml`, create `backend/Dockerfile` (Java 25 multi-stage + 512 MB RAM-safe JVM flags), and add `frontend/public/_redirects` for SPA routing.
2. Create a clean, interview-ready `README.md` with architecture diagram (Mermaid), tech stack, env-var setup, and test/run commands.
3. Verify Docker build / `mvn clean test` / `npm run typecheck && npm run build` before initializing GitHub commits.
