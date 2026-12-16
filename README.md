# Music Box Hà Nội

A platform for finding and booking music box rooms (mini karaoke booths) in Hanoi. AI turns public sources such as price photos and fanpage posts into structured data, and an admin reviews it before publishing.

## Features

**Users**
- Browse venues on a map and in a list, find venues near the current location
- Filter by hourly price, group size, time window and venues open now
- Search with a natural sentence in the search box, e.g. "6 người dưới 200k ở Cầu Giấy tối nay"; the app turns it into filters that can be adjusted
- See price tables by day group, time slot and room type; every price shows its source and confirmation date
- See free slots, book one or several rooms at once, follow and cancel bookings

**Venue owners**
- Claim a venue with proof documents
- Manage venue details, opening hours, rooms and prices
- Confirm or reject bookings, record walk-in guests, block time slots
- Get new-booking notifications in the app, by Web Push, Telegram and email
- Submit new posts (or share straight from the Facebook app on Android); the system extracts the changes and the owner confirms them line by line
- Ask for the venue's information to be removed

**Admins**
- Add sources (price photos, posts, venue lists); venue fanpages are collected automatically twice a day
- Review AI-generated proposals side by side with their source
- Review claims and removal requests, follow and retry failed jobs

## Key technical points

- **AI always has a human reviewer.** Every AI result goes one way: source → job → proposal → review → official data. The worker connects to the database with a role that cannot write official tables, so even buggy code cannot skip the review step.
- **Double booking is prevented in the database.** A booking stores its time as a `tstzrange` with an exclusion constraint; of two simultaneous requests for the same slot, only one succeeds.
- **Job queue in PostgreSQL.** `FOR UPDATE SKIP LOCKED` plus `LISTEN/NOTIFY`. Workers renew running jobs and use a unique claim token to finish or retry them. Handlers still need to tolerate repeated delivery after a crash.
- **Sentence search: rules first, AI second.** A rule parser understands group size, price, ward, date and time; the language model is called only for what the rules could not understand (3-second limit, cache, rate limit). AI output is checked against an allow list and turned into the usual filters, never into SQL; on error or timeout the rest is searched as keywords.
- **Geo search.** PostGIS for nearby venues, `pg_trgm` and `unaccent` for accent-insensitive name search. Overnight opening hours, 24-hour venues and price slots crossing midnight are handled by SQL functions (`venue_open_at`, `venue_open_during`, `price_rule_overlaps`).

### Review and booking behavior

- Fetch `GET /api/admin/proposals/approve-all/preview` before submitting `POST /api/admin/proposals/approve-all`. Send the preview's `items` array unchanged as `{"items":[{"id":123,"fingerprint":"…"}]}` and use the same optional `type` filter. Each batch contains up to 500 eligible proposals. The API rechecks the entries and reports changed or ineligible rows.
- A booking uses the price valid at the time of use. Charges split at rate changes and local midnight. Extending a booking preserves existing charges and prices only the added time.
- With both `from` and `to`, venue search requires one online room with capacity, prices and availability for the full interval. Set `availableOnly=false` to search by opening hours without checking room availability.
- When upgrading, stop the old worker, let the API run Flyway migrations V10 through V12, then start the updated worker and frontend together with the updated API.

## Tech stack

| Part | Technology |
|---|---|
| Frontend | Next.js 16, TypeScript, Tailwind CSS, PWA, Leaflet + MapLibre (OpenFreeMap tiles, OpenStreetMap data) |
| Backend | Spring Boot 4, Java 21, Spring AI (Gemini) |
| Database | PostgreSQL 16, PostGIS, Flyway |
| File storage | S3-compatible storage (SeaweedFS in development) |
| Notifications | Web Push (VAPID), Telegram Bot API, SMTP |
| Deployment (planned) | Docker Compose, Nginx |

## Architecture

```
Browser ── Nginx ──┬── Frontend (Next.js)
                   └── API Server (Spring Boot, profile api)
                             │
                PostgreSQL + PostGIS ── S3 storage
                             │
                   Worker (Spring Boot, profile worker)
                             │
          Gemini · Geocoding · Apify / Graph API · Web Push · Telegram
```

The backend is one codebase run as two processes:
- **API Server** (`api`): all business logic, creates jobs when new sources arrive, the only process that writes official data.
- **Worker** (`worker`): takes jobs from the queue, calls AI and external services, writes results as proposals waiting for review, sends notifications, runs scheduled jobs.

## Project structure

```
.
├── backend/                     Spring Boot
│   └── src/main/
│       ├── java/vn/musicbox/    source code by module
│       └── resources/db/migration/   Flyway migrations
├── frontend/                    Next.js
├── database/
│   ├── seed/                    sample data, development only
│   ├── scripts/                 backup, restore (planned)
│   └── diagrams/                entity relationship diagrams (planned)
├── deploy/
│   ├── db/                      database roles
│   ├── s3/                      S3 storage config for development
│   └── nginx/                   reverse proxy config (planned)
└── docker-compose.yml
```

### Backend modules (`vn.musicbox`)

| Module | Responsibility |
|---|---|
| `identity` | sign up, log in, JWT, profile |
| `venue` | venues, chains, opening hours, room types, events |
| `pricing` | price tables, booking price calculation |
| `search` | filters, nearby search, natural sentence search |
| `owner` | venue claims, owner portal |
| `ingestion` | sources, file upload, fanpage collection |
| `review` | proposals, review, owner confirmation of changes |
| `booking` | rooms, free slots, bookings |
| `notification` | in-app notifications, Web Push, Telegram, email |
| `job` | job queue, worker, scheduled jobs |
| `llm` | prompts, result types, language model calls |
| `shared` | config, error handling, file storage, audit log |

Conventions:
- A module only calls the `service` layer of another module.
- `llm` is called only from `search` and from the worker's job handlers.
- Use a new Flyway migration for each schema change. Keep applied migrations unchanged.

## Running locally

Docker runs only the infrastructure (database, S3 storage, Adminer, Mailpit); the backend and frontend run directly on the machine so they reload on code changes. The commands below are for the Windows Command Prompt (cmd), run from the project folder.

Requirements: Docker Desktop, JDK 21, Node.js 22.

**1. Infrastructure**

```bat
copy .env.example .env
docker compose up -d
```

**2. Backend**: open two cmd windows in the `backend` folder, one per process. Start the API Server first.

API Server:

```bat
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=api,dev"
```

Worker:

```bat
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=worker,dev"
```

On first start the API Server creates the schema with Flyway; the `dev` profile also loads the sample data in `database/seed`. With `dev`, the worker also stores the fanpage profile pictures in `database/seed/avatars` (listed in `avatars.csv`) when it starts; a picture the worker fetched later is kept.

The worker needs `GEMINI_API_KEY` in `.env` (from Google AI Studio) to read images and posts. Without it, AI jobs fail on the Jobs page and everything else still works. The default model is `gemini-3.6-flash`; change it with `GEMINI_MODEL`. For development only `GEMINI_API_KEY` is needed (setting `JWT_SECRET` is recommended too). VAPID, Telegram and Apify keys are optional; the other variables in `.env.example` have defaults.

**Switching the model provider:** job handlers only call `LlmGateway`. `SpringAiLlmGateway` holds the shared part (prompts, images, JSON parsing), and the provider-specific part lives in an `LlmProvider` class (currently `GeminiProvider`). To add another provider (OpenAI, Anthropic...), add the matching Spring AI starter to `pom.xml`, write an `LlmProvider` class in `llm/provider`, then set `LLM_PROVIDER` (e.g. `openai`).

**3. Frontend** (a third cmd window)

```bat
cd frontend
npm install
npm run dev
```

| Process | Address |
|---|---|
| Frontend | http://localhost:3000 (forwards `/api/*` to the API Server) |
| API Server | http://localhost:8080, health check: http://localhost:8080/api/health |
| Worker | no HTTP port |
| PostgreSQL | `localhost:5433` (user `musicbox`, password `musicbox_dev`) |
| Adminer | http://localhost:8081 |
| S3 API | http://localhost:8333 |
| Mailpit (test inbox) | http://localhost:8025, SMTP `localhost:1025` |

Sample accounts (password `matkhau123`): `admin@example.com`, `chuquan@example.com`, `khach@example.com`.

The app's interface is in Vietnamese; menu names below are given as they appear on screen.

**Try the AI pipeline:** log in as `admin@example.com`, open **Quản trị → Nguồn** (Admin → Sources), pick a venue and upload a price photo. A few seconds later (about 8–10 seconds with Gemini Flash) the source shows "Có thông tin mới" (new information) with a **Duyệt** (Review) button. The review page puts the original photo next to the proposed price table and highlights new or changed prices; they can be edited before approval. After approval the venue page shows the new prices with their source and post date. The **Tác vụ** (Jobs) page lists failed jobs and can retry them.

**Try sentence search:** type in the search box on the home page, e.g. `6 người dưới 200k ở Cầu Giấy`, `nhóm 10 người tối mai từ 8h đến 10h`, `quán rẻ đang mở gần tôi`. The conditions found in the sentence become ordinary filters: open **Bộ lọc** (Filters) to see, change or clear them. Common sentences are handled by the rules at once; harder ones go to Gemini. Typing a venue name still searches by name. The API Server needs `GEMINI_API_KEY` for the AI part; without it the parts not understood are searched as keywords.

**Try fanpage collection:** create an Apify account, put its API token in `APIFY_TOKEN` in `.env` and restart the worker. Open **Quản trị → Fanpage** and click **Thu thập ngay** (Collect now) for a venue; one run takes about 1–3 minutes. The worker reads only the page's own posts (never comments): the last 14 days on the first run, then posts newer than the previous run. Each post becomes a source and goes through the same post-reading pipeline as a manual upload; posts with prices or promotions become proposals on the **Đề xuất** (Proposals) page. After approval the venue page shows "Từ fanpage · chưa được quán xác nhận" (from the fanpage, not confirmed by the venue) with a link to the original post. With a token set, the worker collects automatically at 07:30 and 19:30 every day. Pages visible only to logged-in Facebook users (age-restricted or limited audience) cannot be collected; their posts are added by hand on the Sources page.

**Try the owner flow:**
- Log in as `chuquan@example.com` (already owner of the sample venue) and open **Quán của tôi** (My venues):
  - edit details, opening hours (overnight and 24-hour slots supported), rooms and prices. New prices apply on their effective date in Hanoi. Saving again for the same future date replaces that scheduled list.
  - **Gửi bài mới** (Submit a post): paste a post or upload a price photo. The worker reads it and compares it with the data on display.
    - Nothing new: the owner gets a notification and has nothing else to do.
    - Changes found: a proposal waits for the owner. The **Xác nhận thay đổi** (Confirm changes) page lists each "old → new" line to accept, edit or drop. Accepted lines are published, marked as confirmed by the owner. If the venue data changed in the meantime, the page compares again before saving.
  - After 3 days without confirmation the owner gets one reminder; after 7 days the proposal moves to the admin queue (the `owner_follow_up` job runs hourly).
- Other users claim a venue from its page ("Bạn là chủ quán này?"), attaching a photo or PDF as proof. Admins review claims in **Quản trị → Nhận quán** (Claims) and removal requests in **Quản trị → Yêu cầu gỡ** (Removal requests).
- Every in-app notification is also emailed. In development emails land in Mailpit (http://localhost:8025). Leave `SMTP_HOST` empty to skip email.

**Try booking:**
- Log in as `khach@example.com`, open the sample venue page and click **Đặt phòng** (Book). Pick a day, then click consecutive 30-minute cells in a room's row; up to 5 rooms can be booked together, each with its own time. The summary beside the grid shows the times and the estimated price; enter a phone number and click **Đặt phòng ngay** (Book now). A booking that crosses a price change is priced for each part.
- A booking starts as pending and holds the slot for 15 minutes; each account can have at most 2 pending requests (rooms booked together count as one). If two people book the same cell, only one succeeds; the other is told someone just booked it and the grid reloads.
- The owner (`chuquan@example.com`) opens **Quán của tôi → Lịch đặt** (Schedule): confirm or reject pending bookings; click a booking block to see the phone number and price, extend or cancel; click a free cell to record a walk-in guest or block the slot.
- The `booking_tick` job runs every minute: it reminds the owner when a booking has been pending for 10 minutes, cancels bookings not confirmed within 15 minutes, and marks past bookings as completed. Guests see their bookings in **Đơn của tôi** (My bookings).

**Push notifications and Telegram** (turned on in **Tài khoản → Nhận thông báo**, Account → Notifications; a channel without configuration is skipped and the others keep working):
- Web Push: generate a VAPID key pair, put it in `VAPID_PUBLIC_KEY` and `VAPID_PRIVATE_KEY` in `.env`, then restart the API Server and the worker.

  ```bat
  npx web-push generate-vapid-keys
  ```

  Chrome and Edge on desktop receive notifications at `http://localhost:3000`. Phones need HTTPS (use a tunnel as in the PWA section below); on iPhone (iOS 16.4 or later) the site must be added to the Home Screen and opened from there.
- Telegram: send `/newbot` to @BotFather to create a bot, put the token in `TELEGRAM_BOT_TOKEN` and the bot name (without `@`) in `TELEGRAM_BOT_USERNAME`. The worker receives messages by long polling, so no public address is needed. On the Account page click **Kết nối Telegram** (Connect Telegram); Telegram opens the bot, press **Start** and it is done.

**PWA and sharing from Android:** the site has a manifest and a service worker, so it can be installed as an app. On Android, once installed, "Music Box" appears in the Share menu: sharing a post or photo from Facebook opens the **Gửi bài mới** page already filled in. Browsers only allow installing over HTTPS (except `localhost`), so to try it on a phone expose the frontend over HTTPS, for example with Cloudflare Tunnel (or `ngrok http 3000`):

```bat
cloudflared tunnel --url http://localhost:3000
```

Open the HTTPS address in Chrome on Android, choose **Install app**, then share a post from the Facebook app and pick Music Box.

When `JWT_SECRET` is empty, the `dev` profile generates a random signing key, so users must log in again after every API Server restart. To keep sessions, set a fixed key in `.env`. This prints a random 32-byte key to paste into `JWT_SECRET`:

```bat
powershell -NoProfile -Command "$b=New-Object byte[] 32; [Security.Cryptography.RNGCryptoServiceProvider]::new().GetBytes($b); [Convert]::ToBase64String($b)"
```

To rebuild the database from scratch (deletes all data), run this, then start the API Server again so Flyway recreates the schema:

```bat
docker compose down -v && docker compose up -d
```

### Tests

The backend tests need Docker: Testcontainers starts PostgreSQL + PostGIS.

```bat
cd backend
.\mvnw.cmd test
cd ..\frontend
npm run lint && npm run build
```

### Browser tests

Run these commands from the repository root with Docker running, JDK 21, Node.js and port 3197 available. Install Chromium once and again after upgrading Playwright.

```bat
cd frontend
npm ci
npx playwright install chromium
cd ..\backend
.\mvnw.cmd test "-Dtest=BrowserE2eIT"
```

This opt-in test uses a disposable PostGIS database, a Spring HTTP server on a random local port and an isolated Next.js dev server. It exercises registration and search, conflicting reservations, owner confirmation, cancellation, extensions across a rate change, availability filters and admin approval. Playwright saves failure screenshots under `frontend/test-results/`.
