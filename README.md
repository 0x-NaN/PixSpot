# PixSpot

**Live App:** [pixspot.pages.dev](https://pixspot.pages.dev) *(hosted on free tiers; initial load typically takes 30–50s when the Render container wakes from sleep — click **Try Live Demo as Guest** for instant entry without registering)*

**PixSpot** (internally **GameSaaS V1**) is a multiplayer virtual-office SaaS: users create pixel-art rooms, invite teammates, walk around together, chat in proximity, customize desks and tables, and play arcade games in real time.

The project is a full-stack portfolio build focused on the backend and real-time systems behind the product: JWT auth, role-based room access, server-authoritative movement, Redis-backed presence, STOMP broadcast fan-out, rate limiting, telemetry, and graceful room teardown.

## Status

- Live in production at **[https://pixspot.pages.dev](https://pixspot.pages.dev)** (`Cloudflare Pages` + `Render` + `Neon PostgreSQL` + `Upstash Redis`).
- 20-socket local multiplayer and security stress run passed (**31.7 ms p95** broadcast latency).

## Screenshots

| Real-Time Proximity Chat & Movement | Multiplayer Seating & Role Controls |
| :---: | :---: |
| ![Proximity Chat and Multiplayer Sync](readme_pics/hero-multiplayer_2.jpg) | ![Multiplayer Seating and Member Controls](readme_pics/hero-multiplayer.jpg) |

| Floor Builder & Live Sprite Previews | In-Room Arcade & Redis Leaderboards |
| :---: | :---: |
| ![Floor Builder and Sprite Previews](readme_pics/customization.jpg) | ![Arcade Cabinet and Leaderboard](readme_pics/arcade.jpg) |

| Owner Controls & Custom Office |
| :---: |
| ![Owner Controls and Custom Office](readme_pics/SingleSolo.jpg) |

## Highlights

- **Multiplayer presence and movement** over STOMP/WebSocket with Redisson-backed room state.
- **Server-authoritative collision**: single-cardinal steps, grid bounds, furniture/wall collision, and a 95 ms move guard.
- **JWT auth + guest demo**: registered accounts, persistent rooms, and a one-click DB-less guest session for `DEMO01`.
- **Room system**: `COZY` (24x16, up to 6) and `HALL` (32x22, up to 15) tiers, `OWNER` / `MANAGER` / `MEMBER` roles, invite codes, floor templates, and room cloning.
- **Social systems**: proximity chat, `/w` whispers, friends, goodie gifting with `user_inventory`, personal desk zones, Focus Shield, and `OfficeBot`.
- **Room interactions**: `E` seating on chairs/sofas/beds, `Q` hub-table editor with camera dolly, live sprite preview thumbnails in the floor builder, assigned-desk customization with colored nameplates, and browser-local day/night windows.
- **Arcade**: `REFLEX`, `SNAKE` (`Byte Serpent`), and `TYPER` with live room leaderboards.
- **Ops telemetry**: socket counts, active players/rooms, dropped frames, JVM heap, Hikari pool, and Redis stats behind `X-Ops-Key`.
- **Low-latency local benchmark**: 20 concurrent sockets, 770 move samples, **31.7 ms p95** broadcast latency.

## Architecture

```mermaid
flowchart LR
  subgraph Browser["Browser (Cloudflare Pages)"]
    UI["React 19 SPA<br/>Vite + TypeScript"]
    Canvas["Canvas room renderer<br/>pixel-art textures"]
    Stomp["STOMP client"]
  end

  subgraph Backend["Spring Boot 4.2 / Java 21 (Render)"]
    Api["REST API<br/>JWT + validation"]
    Ws["WebSocket / STOMP<br/>room topics + user queues"]
    Realtime["Presence + collision<br/>rate guards + snapshots"]
    Ops["Telemetry<br/>sockets, drops, Redis, JVM"]
  end

  Db[("Neon PostgreSQL 16<br/>users, rooms, layouts, inventory")]
  Redis[("Upstash Redis<br/>live players, arcade, presence")]

  UI -->|HTTPS| Api
  Canvas --> Stomp
  Stomp <-->|WSS| Ws
  Api --> Db
  Ws --> Realtime
  Realtime --> Redis
  Ws --> Db
  Realtime --> Ops
  Api --> Ops
