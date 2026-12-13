# PixSpot: Real-Time Multiplayer Virtual Office & Arcade Engine

[![Live Demo](https://img.shields.io/badge/Live_App-pixspot.pages.dev-F38020?style=for-the-badge&logo=cloudflarepages&logoColor=white)](https://pixspot.pages.dev)
[![CI](https://github.com/0x-NaN/PixSpot/actions/workflows/ci.yml/badge.svg)](https://github.com/0x-NaN/PixSpot/actions/workflows/ci.yml)
![Frontend](https://img.shields.io/badge/Frontend-React_19_+_TS-61DAFB?style=for-the-badge&logo=react&logoColor=black)
![Backend](https://img.shields.io/badge/Backend-Spring_Boot_4.2-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![Runtime](https://img.shields.io/badge/Runtime-Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Database](https://img.shields.io/badge/Database-Neon_PostgreSQL-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![Cache](https://img.shields.io/badge/Cache-Upstash_Redis-DC382D?style=for-the-badge&logo=redis&logoColor=white)
![Benchmark](https://img.shields.io/badge/p95_Broadcast-31.7_ms-8A2BE2?style=for-the-badge)

**PixSpot** (internally **GameSaaS V1**) is a multiplayer virtual-office SaaS where teams create pixel-art rooms, invite collaborators, walk around together, chat in proximity, customize personal desks, and play in-room arcade games in real time.

Built as a backend-focused full-stack engineering showcase, the system centers on **JWT authentication**, **role-based room access**, **server-authoritative movement**, **Redis-backed live presence**, **STOMP fan-out**, **rate limiting**, **ops telemetry**, and **graceful room teardown**.

> **Live Deployment:** **[https://pixspot.pages.dev](https://pixspot.pages.dev)**  
> *Hosted on `Cloudflare Pages` + `Render` + `Neon` + `Upstash`, with an UptimeRobot monitor pinging `/api/health` every 5 minutes to keep the Render container warm. Click **Try Live Demo as Guest** for instant one-click entry.*

---

## 📸 Screenshots

| Real-Time Proximity Chat & Movement | Multiplayer Seating & Role Controls |
| :---: | :---: |
| ![Proximity Chat and Multiplayer Sync](readme_pics/hero-multiplayer_2.jpg) | ![Multiplayer Seating and Member Controls](readme_pics/hero-multiplayer.jpg) |

| Floor Builder & Live Sprite Previews | In-Room Arcade & Redis Leaderboards |
| :---: | :---: |
| ![Floor Builder and Sprite Previews](readme_pics/customization.jpg) | ![Arcade Cabinet and Leaderboard](readme_pics/arcade.jpg) |

| Owner Controls & Custom Office Layout |
| :---: |
| ![Owner Controls and Custom Office](readme_pics/SingleSolo.jpg) |

---

## ✨ Key Features

- Real-time presence and movement: bidirectional STOMP over WebSockets (`WSS`) backed by Redisson room state snapshots.
- Server-authoritative collision and guards: validates single-cardinal steps, grid bounds, cached furniture and wall collision masks, and a 95 ms per-user movement throttle.
- JWT auth with zero-friction guest mode: registered accounts with persistent rooms, plus one-click ephemeral guest sessions for the public `DEMO01` office.
- Tiered rooms and RBAC: `COZY` (`24×16`, up to 6 players) and `HALL` (`32×22`, up to 15 players) rooms with `OWNER`, `MANAGER`, and `MEMBER` permissions, 6-character invite codes, floor presets, and room cloning.
- Proximity social and inventory: 5-tile spatial chat bubbles, `/w` private whispers, friend requests, item gifting via `user_inventory`, Focus Shield zones, and `OfficeBot`.
- Interactive office customization: `[E]` seating on chairs, sofas, and beds; `[Q]` tabletop editor with camera dolly; live sprite preview thumbnails in the floor builder; and assigned personal desks with accessories and colored nameplates.
- Built-in arcade cabinets: playable `REFLEX`, `SNAKE` (*Byte Serpent*), and `TYPER` mini-games with live room leaderboards stored in Redis.
- Protected ops telemetry: real-time metrics for active sockets, players, rooms, dropped frames, JVM heap, HikariCP pool, and Redis latency, gated behind `X-Ops-Key`.

---

## 🏗️ System Architecture

```mermaid
flowchart LR
  subgraph Browser["Browser (Cloudflare Pages)"]
    UI["React 19 SPA<br/>Vite + TypeScript"]
    Canvas["HTML5 Canvas Renderer<br/>Pixel-Art Sprites"]
    Stomp["@stomp/stompjs Client"]
  end

  subgraph Backend["Spring Boot 4.2 / Java 21 (Render)"]
    Api["REST Controllers<br/>JWT + Bean Validation"]
    Ws["WebSocket / STOMP Broker<br/>Room Topics + User Queues"]
    Realtime["Presence & Collision Engine<br/>Rate Guards + Snapshots"]
    Ops["Ops Telemetry<br/>Sockets, Drops, Redis, JVM"]
  end

  Db[("Neon PostgreSQL 16<br/>Users, Rooms, Layouts, Inventory")]
  Redis[("Upstash Redis<br/>Live Coordinates, Presence, Arcade")]

  UI -->|HTTPS| Api
  Canvas --> Stomp
  Stomp <-->|WSS| Ws
  Api --> Db
  Ws --> Realtime
  Realtime --> Redis
  Ws --> Db
  Realtime --> Ops
  Api --> Ops
```

- **Hot move path (zero DB queries):** The client publishes a target tile over STOMP. The server validates room membership, rate limits, Manhattan step distance, and cached solid tiles, updates the player snapshot in Redis, and broadcasts the delta to `/topic/room.{roomId}` without hitting PostgreSQL.
- **Graceful room teardown:** When an owner deletes a room over REST, the server broadcasts a `CLOSED` event, removes room and membership rows in Postgres, purges Redis player and arcade keys, and evicts the in-memory collision map.

---

## 🛠️ Tech Stack

| Layer | Technologies |
| --- | --- |
| **Frontend** | React 19, TypeScript, Vite 8, `@stomp/stompjs`, HTML5 Canvas 2D, `driver.js` |
| **Backend** | Spring Boot 4.2, Java 21, Spring Security, Spring WebSocket/STOMP, Spring Data JPA |
| **Data & State** | PostgreSQL 16 (Neon), Redis / Redisson (Upstash) |
| **Auth & Security** | JJWT 0.12 (stateless JWTs and ephemeral guest claims), CORS origin allowlisting, HTML escaping |
| **CI & Testing** | GitHub Actions, JUnit 5, Mockito, Maven Wrapper, oxlint, Vite |
| **Infrastructure** | Cloudflare Pages (static edge), Render (Docker container), UptimeRobot keep-alive, Docker Compose (local dev) |

---

## ✅ Automated Testing & CI

GitHub Actions (`.github/workflows/ci.yml`) runs automated backend and frontend checks on every push and pull request to `main`:

- **Backend (`./mvnw test`):** Spins up ephemeral PostgreSQL 16 and Redis 7 service containers to verify Spring Boot context startup (`GamesaasApplicationTests`) alongside unit tests (`GameSocketControllerMovementTests`) covering single-cardinal steps, multi-tile teleport rejection, diagonal move rejection, grid boundary checks, solid-tile collision rejection, unjoined-room isolation, the 95 ms move throttle, and chat HTML-escaping and rate limits.
- **Frontend (`npm run lint` & `npm run build`):** Validates TypeScript types, oxlint rules, and the production Vite bundle.

---

## ⚡ Stress & Security Benchmark

A local concurrency harness tested **20 simultaneous STOMP sessions** (12 registered users in a `HALL` room and 8 guest sessions) sending valid single-cardinal moves at a 120 ms cadence over 5 seconds:

| Metric | Measured Result |
| --- | --- |
| Concurrent STOMP sessions | `20` |
| `HALL` presence convergence | `12 / 12` |
| Move latency samples | `770` |
| Average broadcast latency | `21.8 ms` |
| **p95 broadcast latency** | **`31.7 ms`** |
| Max broadcast latency | `36.5 ms` |
| Dropped over-rate move frames | `+10` (throttled) |
| Dropped over-rate chat frames | `+5` (throttled) |
| Multi-tile teleport attempt | Rejected |
| Chat rate guard (`5 / 10s`) | Enforced (`3 of 8` allowed) |
| Script / XSS chat payload | HTML-escaped before fan-out |
| Owner room delete | `204 No Content` + `CLOSED` broadcast |

*Note: Metrics reflect a localhost Docker loopback test harness rather than a production SLA. They validate end-to-end validation, Redis state updates, and STOMP fan-out under burst load.*

---

## 🔒 Security & Correctness

- **Stateless JWT and ephemeral guests:** Registered users authenticate via signed JWTs. Guest tokens grant access strictly to `DEMO01` without writing to the database.
- **Role-based room enforcement:** Floor editing, role promotions, and room deletion verify `OWNER` or `MANAGER` membership server-side.
- **Anti-cheat movement and rate guards:** Clients cannot skip tiles, leave map boundaries, or walk through solid props. Move packets are capped at 1 per 95 ms, and chat messages at 5 per 10 seconds.
- **XSS and secret hygiene:** Chat strings are HTML-escaped before broadcast, `/api/telemetry` returns `404` when `X-Ops-Key` is missing or invalid, and all production secrets are injected via environment variables.

---

## 🔌 API & Real-Time Surface

| Domain | Endpoints & STOMP Destinations |
| --- | --- |
| **Authentication** | `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/guest` |
| **Rooms & Membership** | `POST /api/rooms`, `POST /api/rooms/join`, `GET /api/rooms/me`, `GET /api/rooms/{id}` |
| **Room Administration** | `PATCH /api/rooms/{id}/members/{userId}/role`, `DELETE /api/rooms/{id}/members/me`, `DELETE /api/rooms/{id}` |
| **Layouts & Desks** | `PUT /api/rooms/{id}/layout`, `PUT /api/rooms/{id}/tables/{x}/{y}` |
| **Ops Telemetry** | `GET /api/telemetry` *(Header: `X-Ops-Key`)* |
| **STOMP App Inbound** | `/app/room.{roomId}.join`, `.move`, `.seat`, `.chat`, `.whisper`, `.arcade.score` |
| **STOMP Broadcast Topics** | `/topic/room.{roomId}`, `.chat`, `.arcade`, `.layout`, `.members` |
| **STOMP User Queues** | `/user/queue/whispers`, `/user/queue/friends` |

---

## 📁 Repository Layout

```text
.
├── .github/workflows/ci.yml  # GitHub Actions CI (Maven JUnit tests + Vite lint/build)
├── readme_pics/              # Portfolio screenshots embedded in README
│   ├── arcade.jpg
│   ├── customization.jpg
│   ├── hero-multiplayer.jpg
│   ├── hero-multiplayer_2.jpg
│   └── SingleSolo.jpg
├── frontend/                 # React 19 SPA, Canvas renderer, sprite previews, arcade UI
├── gamesaas/                 # Spring Boot 4.2 API, STOMP handlers, Redis services, JUnit tests, Dockerfile
├── db/schema.sql             # Production PostgreSQL schema definition
├── docker-compose.yml        # Local PostgreSQL 16 + Redis 7 services
├── render.yaml               # Render backend deployment spec
├── DEPLOYMENT.md             # Production environment and schema checklist
├── PROGRESS.md               # Build log, verification steps, and stress-test notes
└── README.md
```

---

## 🚀 Run Locally

### 1. Start PostgreSQL and Redis

```powershell
docker compose up -d
```

### 2. Run the Spring Boot Backend

```powershell
$env:APP_OPS_KEY = "dev-ops-key"   # optional; enables /api/telemetry locally
cd gamesaas
.\mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080` using local Postgres (`localhost:5433`), Redis (`localhost:6379`), and an ephemeral startup JWT secret when `APP_JWT_SECRET` is unset.

### 3. Run the Vite Frontend

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173` and click **Try Live Demo as Guest**, or register a new account.

---

## 🌐 Production Deployment

Deployed across **Cloudflare Pages + Render + Neon + Upstash** (see [DEPLOYMENT.md](DEPLOYMENT.md) for environment setup):

- **Cloudflare Pages:** Builds `frontend/` with `VITE_API_URL` and `VITE_WS_URL` compiled into the static bundle at `https://pixspot.pages.dev`.
- **Render & UptimeRobot:** Runs the multi-stage Maven/JRE container from `gamesaas/Dockerfile` under `SPRING_PROFILES_ACTIVE=prod`, kept warm via a 5-minute UptimeRobot check on `/api/health`.
- **Neon PostgreSQL:** Stores users, rooms, tile layouts, and inventory with `spring.jpa.hibernate.ddl-auto=validate`.
- **Upstash Redis:** Manages live room presence, player coordinates, and arcade high scores over TLS (`rediss://`).

---

## ⚠️ Known Limitations & Trade-Offs

- **Single-Instance STOMP Broker:** Real-time fan-out uses Spring's in-memory simple STOMP broker paired with Redis state snapshots. Scaling horizontally across multiple backend containers would require an external STOMP relay (such as RabbitMQ) or Redis Pub/Sub cross-node broadcasting.
- **Session Reconnection & History:** Transient WebSocket disconnects auto-reconnect and rehydrate live player positions from Redis, but missed room chat messages are not replayed from persistent storage.
- **Free-Tier Hosting Constraints:** Render's free container spins down after 15 minutes of inactivity (~30–50s JVM spin-up when idle); an UptimeRobot monitor pings `/api/health` every 5 minutes to keep the container warm during active demo periods.
- **Ephemeral `DEMO01` State:** Guest sessions bypass PostgreSQL persistence by design; layout edits in the shared demo room reset upon container restart rather than persisting like registered user rooms.

---

## 🎨 Texture Pack Credits

Pixel-art environment and furniture sprites are adapted from six itch.io asset packs. All credit belongs to their respective creators. Standalone assets from this repository may not be extracted or redistributed.

| Pack | Creator | Link | License Notes |
| --- | --- | --- | --- |
| Cozy Interior - 165+ Pixel Art Furniture Assets | Sleepless Poetry | [itch.io](https://sleepless-poetry.itch.io/cozy-interior-165-pixel-art-furniture-assets) | Commercial and non-commercial use; no resale or redistribution. |
| Cozy Interior - Demo Assets | Sleepless Poetry | [itch.io](https://sleepless-poetry.itch.io/cozy-interior-165-pixel-art-furniture-assets) | Demo archive from the same pack. |
| Office Pixel Art - Free v1.0 | Imersa Studios | [itch.io](https://imersastudios.itch.io/office-pixel-art) | Credit: *"Office Pixel Art by Imersa Studios"*. No resale, AI training, or NFT use. |
| Modern Office Tileset 16x16 - Free Sample | Rubber Studio | [itch.io](https://rubberstudio.itch.io/modern-office-tileset-16x16) | Commercial and non-commercial use; no resale or redistribution. |
| Modern Interior Tileset - Apartment Pack | SOMETHING | [itch.io](https://a-something.itch.io/dev-essentials-modern-interiors) | Free pack; refer to pack page for current terms. |
| Interior - Cozy Cottage Tileset (Free Sample) | antarcticbees | [itch.io](https://antarcticbees.itch.io/interiors-cozy-cottage-tileset) | Credit requested; no resale or redistribution. |