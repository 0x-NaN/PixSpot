# PixSpot

**PixSpot** (internally **GameSaaS V1**) is a multiplayer virtual-office SaaS: users create pixel-art rooms, invite teammates, walk around together, chat in proximity, customize desks and tables, and play arcade games in real time.

The project is a full-stack portfolio build focused on the backend and real-time systems behind the product: JWT auth, role-based room access, server-authoritative movement, Redis-backed presence, STOMP broadcast fan-out, rate limiting, telemetry, and graceful room teardown.

## Status

- Local V1 is complete and verified.
- 20-socket multiplayer/security stress run passed.
- Production hosting is the remaining step; see [DEPLOYMENT.md](DEPLOYMENT.md).

## Highlights

- **Multiplayer presence and movement** over STOMP/WebSocket with Redisson-backed room state.
- **Server-authoritative collision**: single-cardinal steps, grid bounds, furniture/wall collision, and a 95 ms move guard.
- **JWT auth + guest demo**: registered accounts, persistent rooms, and a one-click DB-less guest session for `DEMO01`.
- **Room system**: `COZY` (24x16, up to 6) and `HALL` (32x22, up to 15) tiers, `OWNER` / `MANAGER` / `MEMBER` roles, invite codes, floor templates, and room cloning.
- **Social systems**: proximity chat, `/w` whispers, friends, goodie gifting with `user_inventory`, personal desk zones, Focus Shield, and `OfficeBot`.
- **Room interactions**: `E` seating on chairs/sofas/beanbags, `Q` hub-table editor with camera dolly, tabletop items, assigned-desk customization with colored nameplates, and browser-local day/night windows.
- **Arcade**: `REFLEX`, `SNAKE`, and `TYPER` with room leaderboards.
- **Ops telemetry**: socket counts, active players/rooms, dropped frames, JVM heap, Hikari pool, and Redis stats behind `X-Ops-Key`.
- **Low-latency local benchmark**: 20 concurrent sockets, 770 move samples, **31.7 ms p95** broadcast latency.

## Architecture

```mermaid
flowchart LR
  subgraph Browser["Browser"]
    UI["React 19 SPA<br/>Vite + TypeScript"]
    Canvas["Canvas room renderer<br/>pixel-art textures"]
    Stomp["STOMP client"]
  end

  subgraph Backend["Spring Boot 4.2 / Java 21"]
    Api["REST API<br/>JWT + validation"]
    Ws["WebSocket / STOMP<br/>room topics + user queues"]
    Realtime["Presence + collision<br/>rate guards + snapshots"]
    Ops["Telemetry<br/>sockets, drops, Redis, JVM"]
  end

  Db[("PostgreSQL 16<br/>users, rooms, layouts, inventory")]
  Redis[("Redis 7<br/>live players, arcade, presence")]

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

**Move path:** the browser publishes a target tile, the server checks the socket's joined room, rate limit, grid bounds, Manhattan distance, and cached collision state, then updates the player snapshot in Redis and broadcasts the room event. The hot move path does **not** query PostgreSQL.

**Room teardown:** the owner deletes the room over REST; the server broadcasts `CLOSED`, deletes memberships and the room row, clears Redis player/arcade keys, and drops the collision cache.

## Tech Stack

| Layer | Stack |
| --- | --- |
| Frontend | React 19, TypeScript, Vite 8, `@stomp/stompjs`, Canvas 2D, `driver.js` |
| Backend | Spring Boot 4.2, Java 21, Spring Security, Spring WebSocket/STOMP, JPA, Validation |
| Data | PostgreSQL 16, Redis 7, Redisson |
| Auth | JWT (JJWT 0.12), registered accounts + ephemeral guest tokens |
| Tooling | Maven Wrapper, oxlint, Vite build, Playwright/Edge smoke tests |
| Local infra | Docker Compose (Postgres on `5433`, Redis on `6379`) |

## Repository Layout

```text
.
|-- frontend/                 React SPA, canvas renderer, room UI, arcade
|-- gamesaas/                 Spring Boot API, WebSocket handlers, services
|-- assets/                   Source texture archives and sprite preparation scripts
|-- db/schema.sql             Production PostgreSQL schema dump
|-- docker-compose.yml        Local PostgreSQL + Redis
|-- render.yaml               Render backend Blueprint
|-- netlify.toml              Netlify frontend build and SPA fallback
|-- DEPLOYMENT.md             Production environment and schema checklist
|-- PROGRESS.md               Build, verification, and stress-test log
`-- README.md
```

## Run Locally

### 1. Start infrastructure

```powershell
docker compose up -d
```

### 2. Start the backend

```powershell
$env:APP_OPS_KEY = "dev-ops-key"   # optional; enables /api/telemetry locally
cd gamesaas
.\mvnw.cmd spring-boot:run
```

The API starts on `http://localhost:8080`. Local defaults are Postgres `localhost:5433`, Redis `localhost:6379`, and an ephemeral JWT key generated at startup when `APP_JWT_SECRET` is unset.

### 3. Start the frontend

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173` and choose **Try Live Demo as Guest**, or register an account.

## Verification

```powershell
cd frontend
npm run lint
npm run build

cd ..\gamesaas
.\mvnw.cmd -DskipTests compile
```

Current local results:

- `npm run lint`: clean.
- `npm run build`: passed, 56 Vite modules.
- Maven compile: passed.
- 20-socket stress/security run: passed.

## Stress Benchmark

A temporary localhost harness exercised 20 concurrent STOMP sessions: 12 registered accounts in a `HALL` room plus 8 guest sessions, with valid single-cardinal moves at a 120 ms cadence for 5 seconds.

| Metric | Result |
| --- | ---: |
| Concurrent STOMP sessions | 20 |
| HALL presence convergence | 12 / 12 |
| Move latency samples | 770 |
| Average broadcast latency | 21.8 ms |
| **p95 broadcast latency** | **31.7 ms** |
| Max broadcast latency | 36.5 ms |
| Peak active sockets | 20 |
| Dropped move frames | +10 |
| Dropped chat frames | +5 |
| Multi-tile teleport | rejected |
| Chat guard | 3 of 8 allowed |
| XSS payload | HTML-escaped |
| Owner room delete | `204` + `CLOSED` broadcast |

This is a local Docker/loopback benchmark, not a production SLA. The value is the measured end-to-end path: client publish, server validation, Redis-backed snapshot update, and STOMP fan-out to connected clients.

## Security and Correctness

- JWT-signed sessions for registered users; guest sessions are ephemeral and never persisted as users.
- Room access is checked against room membership; guests are special-cased only for the shared demo room.
- Movement is server-authoritative: the client cannot teleport, skip tiles, leave the grid, or walk through cached solid tiles.
- Move frames are throttled to one per 95 ms per user; chat/whispers are limited to 5 per 10 seconds per user.
- Chat content is HTML-escaped before broadcast.
- Room deletion and role changes require the appropriate room role.
- Telemetry requires `X-Ops-Key`; missing or invalid keys return `404`.
- Production secrets are environment-only: JWT key, ops key, database credentials, Redis URL, and exact CORS origins.

## API and Real-Time Surface

| Area | Endpoint / destination |
| --- | --- |
| Auth | `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/guest` |
| Rooms | `POST /api/rooms`, `POST /api/rooms/join`, `GET /api/rooms/me`, `GET /api/rooms/{id}` |
| Room admin | `PATCH /api/rooms/{id}/members/{userId}/role`, `DELETE /api/rooms/{id}/members/me` |
| Layout | `PUT /api/rooms/{id}/layout`, `PUT /api/rooms/{id}/tables/{x}/{y}` |
| Telemetry | `GET /api/telemetry` with `X-Ops-Key` |
| STOMP app | `/app/room.{roomId}.join`, `.move`, `.seat`, `.chat`, `.whisper`, `.arcade.score` |
| STOMP topics | `/topic/room.{roomId}`, `.chat`, `.arcade`, `.layout`, `.members` |
| User queues | `/user/queue/whispers`, `/user/queue/friends` |

## Production

The deployment checklist lives in [DEPLOYMENT.md](DEPLOYMENT.md). The selected stack is **Netlify + Render + Neon + Upstash**:

- Netlify builds the Vite frontend with `netlify.toml`; set `VITE_API_URL` and `VITE_WS_URL` before build.
- Render runs the Spring Boot API from `gamesaas/Dockerfile` using `render.yaml`, with `SPRING_PROFILES_ACTIVE=prod`.
- Neon PostgreSQL schema is applied from `db/schema.sql` before enabling `ddl-auto: validate`.
- Upstash Redis uses a `rediss://` URL for TLS.
- Set exact frontend origins in `APP_ALLOWED_ORIGINS`; use independent `APP_JWT_SECRET` and `APP_OPS_KEY`.
- Post-deploy smoke test over HTTPS/WSS, including guest entry and a two-client move/chat check.

## Texture Pack Credits

The room art uses six itch.io texture archives. All credit belongs to the original creators. The assets are included only as part of this project; do not extract or redistribute them as standalone assets.

| Pack | Creator | Link | Notes |
| --- | --- | --- | --- |
| Cozy Interior - 165+ Pixel Art Furniture Assets | Sleepless Poetry | [itch.io](https://sleepless-poetry.itch.io/cozy-interior-165-pixel-art-furniture-assets) | Commercial and non-commercial use; no resale/redistribution. |
| Cozy Interior - Demo Assets | Sleepless Poetry | [itch.io](https://sleepless-poetry.itch.io/cozy-interior-165-pixel-art-furniture-assets) | Demo archive from the same pack. |
| Office Pixel Art - Free v1.0 | Imersa Studios | [itch.io](https://imersastudios.itch.io/office-pixel-art) | Credit required: "Office Pixel Art by Imersa Studios". No resale/redistribution, AI training, or NFT use. |
| Modern Office Tileset 16x16 - Free Sample | Rubber Studio | [itch.io](https://rubberstudio.itch.io/modern-office-tileset-16x16) | Commercial and non-commercial use; no resale/redistribution. |
| Modern Interior Tileset - Apartment Pack / Free Modern Pack (Dev Essentials) | SOMETHING | [itch.io](https://a-something.itch.io/dev-essentials-modern-interiors) | Free pack; see the pack page for current terms. |
| Interior - Cozy Cottage Tileset (Free Sample) | antarcticbees | [itch.io](https://antarcticbees.itch.io/interiors-cozy-cottage-tileset) | Credit requested; no resale/redistribution. |

If you fork or redistribute this repository, review each pack's license and replace any assets that cannot be shipped with your distribution.

## Notes

- Local development uses Hibernate `ddl-auto: update`; production uses `validate` and explicit schema migrations.
- The demo room layout is seeded from `gamesaas/src/main/resources/demo-layout.json`; existing demo rows need a manual layout update as described in `DEPLOYMENT.md`.
- `PROGRESS.md` records the implementation and verification history, including the 20-socket benchmark and cleanup checks.
