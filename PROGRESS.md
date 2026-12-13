# GameSaaS — Build Progress Log

Living context/record for the project. I'll append to this as we complete more checkpoints.

**Last updated:** 2026-12-11
**Repo root:** `C:\Users\asmit\Desktop\game_SaaS`
**Backend module:** `C:\Users\asmit\Desktop\game_SaaS\gamesaas`

---

## 1. What this project is

A Spring Boot REST + WebSocket backend for a game SaaS (users register/login with JWT, create and join "rooms", and move around a grid live with other players).

**Stack**
- Java 21, Spring Boot 4.2.0 (Maven, `mvnw`)
- Spring Web MVC, Spring Data JPA / Hibernate, Spring Security + JJWT 0.12.6, Bean Validation
- Spring WebSocket (STOMP), Redisson 3.45.1 (Redis client)
- Lombok
- PostgreSQL 16 (Docker), Redis 7 (Docker — live presence/positions)
- Base package: `com.example.gamesaas`

**Ports**
- App: `8080`
- Postgres: host `5433` → container `5432` (see gotchas — native PG uses 5432)
- Redis: `6379`
- Vite dev: `5173`
- WebSocket endpoint: `ws://localhost:8080/ws`

---

## 2. Environment / infra notes (IMPORTANT gotchas)

1. A **native Windows PostgreSQL 17 service** (`postgresql-x64-17`) occupies host port `5432`. To avoid conflict, the Docker Postgres is mapped to host **5433** (`docker-compose.yml`) and `application.yaml` points at `localhost:5433`. Leave it on 5433 while the native service runs.
2. **Docker Desktop stops on its own** between sessions. It must be running before starting the app, or DB connection fails.
3. Postgres credentials: user `gamesaas_user` / password `gamesaas_password` / db `gamesaas_db`. Env vars only apply on first volume init — if the password ever mismatches, fix in-container with `ALTER USER gamesaas_user WITH PASSWORD 'gamesaas_password';`.
4. `application.yaml`: the `app.jwt.*` block must be **top-level**, NOT nested under `spring:` — otherwise `@Value("${app.jwt.secret}")` fails to resolve and the app won't boot.
5. `SecurityConfig` must `permitAll()` on **`/error`**; otherwise Spring Security secures the error forward and all `ResponseStatusException` statuses (404/409) are masked as **403**.
6. Running `docker exec -it ... psql` from this shell fails (no TTY) — drop `-it` and use `docker exec ...`.
7. **Changing a DB-backed enum stored as string (e.g. `HOST` → `OWNER`) is NOT auto-migrated by `ddl-auto: update`.** Hibernate leaves the old `CHECK (role IN (...))` constraint in place, so new values violate it. Migrate manually: drop the old check constraint, `UPDATE` the rows, re-add the constraint. Also, new NOT-NULL columns added to a non-empty table need DB defaults.
8. **WebSocket handshake can't carry the `Authorization` header.** `SecurityConfig` must `permitAll()` `/ws/**`; JWT auth happens on the STOMP `CONNECT` frame (native header) in `StompAuthChannelInterceptor`.
9. **Redisson `JsonJacksonCodec` + final records.** The codec enables `@class` type info for *non-final* types only. A final `record` is written without `@class`, but a `RMap` with untyped values decodes to `Object` and *demands* `@class` → `InvalidTypeIdException` on read (aborts broadcasts). Fix: `PlainJsonJacksonCodec` (override `initTypeInclusion` to a no-op) + normalize plain `Map` values back to `PlayerState` in `SocketDtos`.
10. **STOMP SUBSCRIBE room guard must parse only the numeric prefix.** `/topic/room.{id}.chat` also starts with `/topic/room.`, so `Long.parseLong("1.chat")` threw and Spring closed the socket (subscribing to chat silently killed the connection). Parse up to the next `.` (fixed in `StompAuthChannelInterceptor`).
11. **`convertAndSendToUser` needs `Principal.getName()` = username.** With `UsernamePasswordAuthenticationToken(user, ...)` and `User` *not* implementing `Principal`, routing falls back to `user.toString()`. `User` now `implements java.security.Principal` → `getName()` returns the username.
12. **(Checkpoint 6B)** **Node headless STOMP: `webSocketFactory` is called with no arguments.** `@stomp/stompjs` does `webSocketFactory()` (not `webSocketFactory(url)`), so a factory like `(url) => new WebSocket(url)` throws `Invalid URL`. Close over the URL instead: `webSocketFactory: () => new WebSocket("ws://localhost:8080/ws")`. Node 22+ ships a global `WebSocket`, so no `ws` package is needed.
13. **(Checkpoint 6B addendum)** **`room_members.room_id` has an FK to `rooms(id)`.** Deleting a room directly throws `DataIntegrityViolationException`; `RoomService.deleteRoom` calls `roomMemberRepository.deleteByRoom(room)` first inside `@Transactional`, then `roomRepository.delete(room)`, then clears `room:{id}:players`, `room:{id}:arcade` and the blocked-tile cache.
14. **(Checkpoint 7)** **`StompAuthChannelInterceptor` must NOT inject `RoomService` (circular bean dependency).** `WebSocketConfig` → `StompAuthChannelInterceptor` → `RoomService` → `SimpMessagingTemplate` → `DelegatingWebSocketMessageBrokerConfiguration` → `WebSocketConfig` prevents Spring Boot from starting. `StompAuthChannelInterceptor` injects `RoomRepository` directly to resolve `RoomService.DEMO_CODE` (`"DEMO01"`), and `RoomService` guards `getRoom`/`getMyRooms`/`listMembers`/`leaveRoom`/`deleteRoom` against transient `GUEST` `User` instances so Hibernate never sees an unsaved entity.

---

## 3. Configuration snapshot

`docker-compose.yml` (repo root)
- `postgres:16-alpine`, container `gamesaas-postgres`, `5433:5432`, named volume `postgres_data`
- `redis:7-alpine`, container `gamesaas-redis`, `6379:6379`

`gamesaas/src/main/resources/application.yaml`
- datasource: `jdbc:postgresql://localhost:5433/gamesaas_db`, user/pass as above
- jpa: `ddl-auto: update` (temp), `show-sql: true`, formatted SQL
- `app.jwt.secret` (Base64, ≥256-bit) + `app.jwt.expiration-ms: 86400000` (24h)
- `server.port: 8080`
- `management.endpoints.web.exposure.include: health,info,metrics` (`spring-boot-starter-actuator`)

Redis / WebSocket (`config/`)
- `RedisConfig`: `RedissonClient` → single server `redis://localhost:6379`, `PlainJsonJacksonCodec`
- `WebSocketConfig`: `@EnableWebSocketMessageBroker`; endpoint `/ws` (origin patterns `localhost`/`127.0.0.1`/`http://*:5173`); simple broker `/topic` + `/queue`; app prefix `/app`; user prefix `/user`; inbound `StompAuthChannelInterceptor`

Security (`config/SecurityConfig.java`)
- CSRF disabled, stateless sessions
- CORS via **origin patterns** `http://localhost:5173`, `http://127.0.0.1:5173`, `http://*:5173` (methods GET/POST/PUT/PATCH/DELETE/OPTIONS; headers Authorization, Content-Type; credentials allowed)
- `permitAll`: `/api/health`, `/api/auth/**`, `/error`, `/ws/**`, `/actuator/**`
- everything else: authenticated
- `JwtAuthenticationFilter` registered before `UsernamePasswordAuthenticationFilter`
- `BCryptPasswordEncoder` bean

---

## 4. API endpoints

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | `/api/health` | public | `{status, userCount}` |
| POST | `/api/auth/register` | public | `{username,password}` → `201` UserResponse |
| POST | `/api/auth/login` | public | `{username,password}` → `200` `{token, user}` |
| POST | `/api/auth/guest` | public | 30-min synthetic `GUEST` JWT (negative `guestId`, zero `users` rows) + `Public Demo Office` (`code: null`) *(7)* |
| GET | `/api/telemetry` | `X-Ops-Key` | hidden ops endpoint (`404` on missing/bad key): Postgres counts, HikariCP stats, Redis PING/memory/ops, sockets, dropped frames, JVM heap, instance/env *(Final Pass)* |
| GET | `/actuator/health`, `/actuator/metrics` | public | Spring Boot Actuator observability endpoints *(7)* |
| GET | `/api/users/me` | Bearer | returns current user |
| GET | `/api/rooms/templates` | Bearer | returns `FloorTemplateResponse[]` (`BLANK`, `STARTUP_HUB`, `ARCADE_LOUNGE`, `FOCUS_STUDIO`) *(8A)* |
| POST | `/api/rooms` | Bearer | `{name,maxMembers?,template?,size?}` → `201` room (host auto-joined as `OWNER`; `size ∈ COZY (24×16, max 6) \| HALL (32×22, max 15)`, seeded from `FloorTemplate`) *(8A/9A)* |
| POST | `/api/rooms/{id}/recreate` | Bearer (member) | `{name,maxMembers?,size?}` → `201` cloned room with fresh 6-char code + `layoutJson`; validates tier bounds/capacity; `403` non-member/guest *(8A/9A)* |
| POST | `/api/rooms/join` | Bearer | `{code}` → `200` room; `409` dup/full; `404` bad/demo code; `403` for `GUEST` |
| GET | `/api/rooms/me` | Bearer | rooms the caller belongs to |
| GET | `/api/rooms/{id}` | Bearer | room details (members only) |
| PATCH | `/api/rooms/{id}/members/{userId}/role` | Bearer (OWNER) | `{role: MANAGER\|MEMBER}` → `200`; `400` if role=OWNER or target is owner; `403` if caller not owner. Broadcasts the updated member list to `/topic/room.{id}.members` *(6B)* |
| GET | `/api/rooms/{id}/members` | Bearer (member) | `[{userId,username,role}]`; `403` if not a member *(6B)* |
| PUT | `/api/rooms/{id}/layout` | Bearer (OWNER/MANAGER) | `{tiles:[{x,y,type,meta?}]}`, `type ∈ WALL\|DESK\|ARCADE\|FOCUS\|FURNITURE\|DECOR`; validates bounds/type, dedupes by `(x,y)`, saves `layoutJson`, refreshes block cache, broadcasts `.layout`; `400`/`403` *(6B/8B/Final Pass)* |
| PUT | `/api/rooms/{id}/tiles/personal` | Bearer (member) | `{tiles:[{x,y,type,meta?}]}`; `MEMBER`s place/erase `DECOR` within 1 tile of their `desk:<username>` tile (`403` otherwise) *(Final Pass)* |
| GET | `/api/friends` | Bearer | list accepted & pending friendships *(Final Pass)* |
| POST | `/api/friends/request` | Bearer | `{username}` → `201` friend request (auto-accepts reverse pending) *(Final Pass)* |
| POST | `/api/friends/{id}/accept` | Bearer | `200` accepts incoming friend request *(Final Pass)* |
| DELETE | `/api/friends/{id}` | Bearer | `204` declines/removes friendship *(Final Pass)* |
| GET | `/api/inventory` | Bearer | list gifted goodies in `user_inventory` *(Final Pass)* |
| POST | `/api/inventory/{id}/place` | Bearer | `{roomId,x,y}` places gifted `DECOR` item via personal-tile rules *(Final Pass)* |
| DELETE | `/api/rooms/{id}/members/me` | Bearer (non-host member) | `204`; `404` if not a member, `409` if OWNER/HOST. Deletes the member row + Redis presence, broadcasts `LEFT` *(6B addendum)* |
| DELETE | `/api/rooms/{id}` | Bearer (OWNER/HOST) | `204`; `404` if room missing, `403` if not owner. Broadcasts `CLOSED`, deletes members before room (FK), clears Redis keys + block cache *(6B addendum)* |

**STOMP (WebSocket) — `ws://localhost:8080/ws`**

| Frame | Destination | Auth | Notes |
|---|---|---|---|
| CONNECT | — | `Authorization: Bearer <jwt>` native header | authenticates, attaches `Principal(User)` |
| SUBSCRIBE | `/topic/room.{roomId}` | room member | receives `RoomEvent` snapshots; `CLOSED` when the host deletes the room *(6B addendum)* |
| SUBSCRIBE | `/topic/room.{roomId}.chat` | room member | receives `ChatEvent`; client shows it only within 5 tiles |
| SUBSCRIBE | `/user/queue/whispers` | authenticated | receives private `WhisperEvent`s |
| SUBSCRIBE | `/user/queue/friends` | authenticated | receives worldwide `FriendEvent`s (`CHAT`, `GIFT_RECEIVED`, `FRIEND_REQUEST`, `FRIEND_ACCEPTED`) *(Final Pass)* |
| SUBSCRIBE | `/topic/room.{roomId}.layout` | room member | receives `LayoutEvent` on every floor-plan save *(6B)* |
| SUBSCRIBE | `/topic/room.{roomId}.members` | room member | full member list after a role change (live unlock) *(6B)* |
| SUBSCRIBE | `/topic/room.{roomId}.arcade` | room member | top-10 `ArcadeEvent` leaderboard *(6B)* |
| SEND | `/app/room.{roomId}.join` | room member | spawns at `(2,2)`, writes Redis, broadcasts `JOINED` |
| SEND | `/app/room.{roomId}.move` | room member | `{x,y}` clamped to grid, **rejected if the destination is WALL/DESK** *(6B)* (in-memory cache), writes **Redis only**, broadcasts `MOVED` |
| SEND | `/app/room.{roomId}.chat` | room member | `{content}` (≤300) → broadcasts `ChatEvent` with **Redis** coords |
| SEND | `/app/room.{roomId}.whisper` | room member | `{targetUsername,content}` → target's queue + sender echo |
| SEND | `/app/room.{roomId}.arcade.score` | joined + present | `{gameId,score}` (`REFLEX` low wins ≥250ms; `SNAKE`/`TYPER` high wins ≥1) → Redis `room:{id}:arcade:{gameId}` *(6B/Final Pass)* |
| SEND | `/app/friends.chat` | authenticated | `{toUsername,content}` → routes to both accepted friends' `/user/queue/friends` across rooms *(Final Pass)* |
| SEND | `/app/friends.gift` | authenticated | `{toUsername,itemKey,message}` → persists `user_inventory` row + pushes `GIFT_RECEIVED` *(Final Pass)* |
| DISCONNECT | — | — | removes player from Redis, broadcasts `LEFT` |

`RoomEvent` = `{ type: "JOINED"|"MOVED"|"LEFT"|"CLOSED", actor: PlayerState|null, players: PlayerState[] }` ('CLOSED' has `actor: null` and no players, from room deletion — 6B addendum); `PlayerState` = `{ userId, username, x, y }`. `ChatEvent` = `{ senderId, senderUsername, content, x, y, timestamp }` (x/y are server-read from Redis); `WhisperEvent` = `{ fromUsername, toUsername, content, timestamp }`. `LayoutEvent` = `{ layoutJson, updatedBy }`; `ArcadeScoreEntry` = `{ username, bestTimeMs }`; `ArcadeEvent` = `{ leaderboard: ArcadeScoreEntry[] }`.

---

## 5. Data model (created by Hibernate `ddl-auto: update`)

**users**
- `id` PK identity
- `username` varchar, unique, not null
- `password_hash` varchar, not null (BCrypt, `$2a$...`)
- `role` varchar, not null, default `MEMBER`

**rooms**
- `id` PK identity
- `name` varchar(60) not null
- `code` varchar(8) unique not null (6-char invite code, alphabet `ABCDEFGHJKMNPQRSTUVWXYZ23456789`)
- `host_id` FK → users(id)
- `max_members` int not null (default 8)
- `created_at` timestamptz not null
- `grid_width` int not null (default 24)
- `grid_height` int not null (default 16)
- `layout_json` TEXT not null (default `'[]'`)

**room_members**
- `id` PK identity
- `room_id` FK → rooms(id)
- `user_id` FK → users(id)
- `role` enum-as-string: `OWNER` | `MANAGER` | `MEMBER` (CHECK constraint, see gotcha #7)
- `joined_at` timestamptz not null
- unique constraint `(room_id, user_id)`

**Redis (not Postgres) — live presence**
- `room:{roomId}:players` — hash keyed by `userId`, value = `PlayerState` JSON; deleted on disconnect
- `room:{roomId}:arcade` — hash keyed by username, value = best `timeMs` (integer); persistent per room *(6B)*

---

## 6. Checkpoints completed

### Checkpoint 1 — DB schema + validation + BCrypt — ✅ DONE
- `User` entity (`@Entity`, `@Table(name="users")`), Lombok getters/setters/no-args ctor
- `UserRepository` (`existsByUsername`, `findByUsername`)
- `RegisterRequest` (validated: username 3–20, password 8–72)
- `AuthService.register` → rejects duplicate username (`409`), BCrypt-encodes password
- `AuthController` `POST /api/auth/register` → `201`
- `HealthController` `GET /api/health` → `{"status":"UP","userCount":N}`
- Verified: register → `201` (no password exposed), health count increments, hash in DB.

### Checkpoint 2 — JWT login + per-request verification — ✅ DONE
- `LoginRequest`, `AuthResponse(token, UserResponse)`
- `JwtService`: `Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret))`; `generateToken` (subject=username, claim role, iat/exp, HMAC); `extractAllClaims` via `Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload()`
- `JwtAuthenticationFilter` (`OncePerRequestFilter`): missing header → continue; invalid/expired token → swallow, leave context empty; valid → load user, set `UsernamePasswordAuthenticationToken(user, null, ROLE_<role>)`
- `SecurityConfig`: filter added before `UsernamePasswordAuthenticationFilter`
- `AuthService.login` → same `401 "Invalid credentials"` for unknown username or wrong password
- `AuthController` `POST /api/auth/login` → `200`
- `UserController` `GET /api/users/me` via `@AuthenticationPrincipal User`
- Verified: no header → `403`; login → `200` + 3-part JWT; valid token → `200` profile; **tampered token → `403`**.

### Checkpoint 3 — Room & RoomMember + create/join — ✅ DONE (historical: roles were `HOST`/`MEMBER` here, renamed in Part A)
- Entities: `Room`, `RoomMember`, enum `RoomRole {HOST, MEMBER}`
- Repos: `RoomRepository` (`findByCode`, `existsByCode`), `RoomMemberRepository` (`existsByRoomAndUser`, `countByRoom`, `findByRoomAndUser`, `findByUserOrderByJoinedAtDesc`)
- DTOs: `CreateRoomRequest` (name 2–60, optional maxMembers 2–50), `JoinRoomRequest` (code), `RoomResponse`
- `RoomService`: unique code generation (retry loop), create auto-joins host as HOST, join validates code (case-insensitive) / duplicate / capacity
- `RoomController`: create, join, me, get-by-id
- Verified:
  - create → `201` (host auto-member, count 1)
  - join with lowercase code → `200` (count 2)
  - duplicate join → `409`
  - bad code → `404`
  - join full room (2/2, 3rd user) → `409`
  - no auth → `403`
  - DB rows + HOST/MEMBER roles + FKs correct

### Part A — Roles (OWNER/MANAGER), grid layout, CORS — ✅ DONE
- `RoomRole` extended to `OWNER`, `MANAGER`, `MEMBER`; create auto-assigns host as `OWNER`
- New endpoint `PATCH /api/rooms/{id}/members/{userId}/role` (owner-only):
  - only `OWNER` of the room may change roles (`403` otherwise / if not a member)
  - cannot assign `OWNER` (`400`), cannot change the owner's role (`400`), target must be in room (`404`)
  - `RoomMemberRepository.findByRoomIdAndUserId(...)` added for target lookup
- `Room` gained `gridWidth=24`, `gridHeight=16`, `layoutJson="[]"` (TEXT); `RoomResponse` now returns them
- `SecurityConfig`: added CORS for the Vite dev origin `http://localhost:5173` (`http.cors(withDefaults())`)
- DB migration applied (non-destructive) because old rows/constraints blocked the new code:
  - `ALTER TABLE rooms ADD COLUMN grid_width/grid_height/layout_json ... NOT NULL DEFAULT ...`
  - dropped legacy `room_members_role_check` (allowed HOST/MEMBER), `UPDATE room_members SET role='OWNER' WHERE role='HOST'`, re-added check for `OWNER/MANAGER/MEMBER`
- Verified after restart (no compile/DDL errors):
  - `GET /api/rooms/me` reads legacy rows (now OWNER) — no enum/serialization error → `200`
  - `POST /api/rooms` → `201`, grid `24×16`, `layoutJson "[]"`
  - owner sets member → `MANAGER` → `200`, persisted in DB
  - assign `OWNER` → `400`; non-owner role update → `403`

### Part B prep — Username-only accounts (email removed) — ✅ DONE
- Motivation: minimize stored PII. Accounts now require only `username` + `password`; no email is collected, validated, stored, or returned.
- Backend:
  - `User` entity: removed the `email` field; ctor is now `User(username, passwordHash)`.
  - `RegisterRequest` → `(username, password)` (username 3–20, password 8–72); `LoginRequest` → `(username, password)`.
  - `UserResponse` → `(id, username, role)` (no email in any response).
  - `UserRepository`: dropped `existsByEmail`/`findByEmail`; added `findByUsername`.
  - `JwtService`: JWT `subject` is now the **username** (was email).
  - `JwtAuthenticationFilter`: resolves the user via `findByUsername(subject)`.
  - `AuthService`: duplicate check on username only; register/login/me all username-based.
- Frontend: `types.UserResponse` no longer has `email`; `AuthView` posts `{username, password}` (email input removed).
- DB migration: `ALTER TABLE users DROP COLUMN email;` (preserves existing usernames/passwords/rooms).
- Verified: `login {username:"playerone",...}` → `200`; `/api/users/me` → `{"id":1,"username":"playerone","role":"MEMBER"}`; `register` new user → `201` with no email; duplicate register → `409`; new JWT `sub` = username. Backend `compile` + frontend `npm run build` both exit 0.
- **Impact:** JWTs issued before this change carried the email as `subject` and relied on `findByEmail`; they are now invalid. Users must log in again (clear the `localStorage` token if the UI appears stuck).

### Checkpoint 5 — STOMP WebSocket + Redisson live sync — ✅ DONE
- Deps: `spring-boot-starter-websocket` + core `org.redisson:redisson:3.45.1` (no Boot starter, to dodge Boot 4.2 auto-config mismatches).
- `RedisConfig` → `RedissonClient` (`redis://localhost:6379`) with `PlainJsonJacksonCodec` (see gotcha #9).
- `WebSocketConfig` → endpoint `/ws` (origin `http://localhost:5173`), simple broker `/topic`, app prefix `/app`, inbound `StompAuthChannelInterceptor`.
- `StompAuthChannelInterceptor`:
  - `CONNECT`: reads `Authorization: Bearer <jwt>`, validates with `JwtService`, loads user via **`findByUsername`** (gotcha #1), sets `UsernamePasswordAuthenticationToken(User, null, ROLE_*)` on the session.
  - `SUBSCRIBE` to `/topic/room.{id}`: parses room id and enforces `existsByRoomIdAndUserId`.
- `GameSocketController`:
  - `join`: membership check (once per entry), spawns at `(2,2)`, writes `PlayerState` to Redis `RMap room:{id}:players`, caches `userId`/`roomId`/grid bounds in session attributes, broadcasts `JOINED` snapshot.
  - `move`: validates the socket joined this room, clamps to grid, updates **only Redis** (gotcha #2 — the attached `User` is reused, no Postgres per tick), broadcasts `MOVED` snapshot.
- `WebSocketEventListener`: `SessionDisconnectEvent` → removes player from Redis, broadcasts `LEFT`.
- `RoomMemberRepository.existsByRoomIdAndUserId(...)` added.
- Frontend: `@stomp/stompjs` `Client` (`brokerURL ws://localhost:8080/ws`, CONNECT header `Authorization`), subscribes `/topic/room.{id}`, publishes `join`, publishes `move` (~11 Hz on change), renders every player (others green) + live online count; `App` passes `token` into `RoomCanvas`.
- Verified headlessly with Node + two real STOMP clients (no browser):
  - both received `JOINED` snapshots (1 then 2 players)
  - A moved to `(7,5)` → both received `MOVED`
  - B disconnected → A received `LEFT` (1 remaining)
  - `HGETALL room:1:players` mirrored each step and emptied after exit → `RESULT: PASS`
- **Gotcha found & fixed:** see #9 (`InvalidTypeIdException` from Redisson JSON typing on a final record; broadcasts silently failed until the codec was changed).

### Checkpoint 6A — Proximity chat + 1:1 whispers — ✅ DONE
- `User` now `implements java.security.Principal` (`getName()` → username) so `convertAndSendToUser(...)` resolves live sessions (gotcha #11).
- `WebSocketConfig`: simple broker `/topic` **and** `/queue`; `setUserDestinationPrefix("/user")`.
- `SocketDtos`: added `ChatRequest`, `ChatEvent`, `WhisperRequest`, `WhisperEvent`.
- `GameSocketController`:
  - `chat`: requires this socket to have joined; trims + caps content at 300; reads the sender's `(x,y)` from Redis (`players.get(userId)`, normalized) — **never** from the payload; broadcasts `/topic/room.{id}.chat`.
  - `whisper`: verifies both sender and target are current Redis occupants of the room (case-insensitive username); sends to the target's `/queue/whispers` and echoes to the sender (skips duplicate when self-targeting).
- Frontend `RoomCanvas`: subscribes to `.chat` + `/user/queue/whispers`; side chat panel; `/w <user> <msg>` parsing; speech bubbles (5 s TTL) and feed entries filtered to ≤5 tiles (Euclidean) with a faint proximity ring; movement keys ignored while an input is focused.
- Verified headlessly (2 real STOMP clients + REST setup): **9/9** — JOINED(2), nearby chat to both with Redis coords `(2,2)`, far chat still broadcast with Redis coords `(15,10)` (clients filter), whisper delivered to target + echoed to sender, whisper to an absent user dropped. Test users/rooms cleaned up and Redis empty afterward.
- **Bug fixed:** the SUBSCRIBE guard now parses the numeric room prefix (gotcha #10); previously subscribing to `/topic/room.{id}.chat` closed the socket.

### Checkpoint 6B — Floor Plan Editor + Arcade Mini-Game Zone — ✅ DONE
- **Floor layout REST:** `PUT /api/rooms/{id}/layout` (OWNER/MANAGER only, else `403`): validates each tile against `gridWidth/gridHeight` and `WALL|DESK|ARCADE` (else `400`), dedupes by `(x,y)` (last wins), serializes a sparse list to `layout_json`, refreshes the in-memory block cache, broadcasts `LayoutEvent(layoutJson, updatedBy)` on `/topic/room.{id}.layout`, returns the `RoomResponse`.
- **Collision (server):** `RoomService` keeps `ConcurrentHashMap<roomId, Set<"x:y">>` built lazily from `layout_json`; `move` calls `isBlocked(...)` after clamping and drops the tick if the destination is WALL/DESK (ARCADE/FLOOR walkable). Never queries Postgres per tick; refreshed on save.
- **Members:** `GET /api/rooms/{id}/members` (any member, else `403`) → `[{userId,username,role}]`. Role changes stay owner-only and now also broadcast the full member list to `/topic/room.{id}.members`, so a promoted user's **Edit Floor** unlocks without a refresh (deliberate extension beyond the spec).
- **Arcade:** stepping onto an ARCADE tile reveals a reaction mini-game; the client SENDs `/app/room.{id}.arcade.score {timeMs}`. Server requires the socket joined + present in Redis and `timeMs >= 250`, keeps the **best** per username in `room:{id}:arcade`, and broadcasts the sorted top-10 `ArcadeEvent` to `/topic/room.{id}.arcade`.
- **DTOs:** new `TileDto`, `UpdateLayoutRequest`, `RoomMemberResponse`; `RoomResponse` gained `callerRole` (populated on create/join/get/my-rooms/role-update/layout-update).
- **Frontend `RoomCanvas`:** renders WALL/DESK/ARCADE tiles, paints/erases tiles in edit mode (PUT per click), predicts collision locally, lists members with owner Promote/Demote buttons, shows the arcade leaderboard, and runs the reaction-game overlay.
- **Verified headlessly (2 real STOMP clients + REST): 25/25 PASS** — role gates (`403` outsider/member layout; `400` bounds/type), sparse persistence, layout broadcast `updatedBy`, WALL collision rejected while open/ARCADE tiles are walkable, promotion broadcast + manager edit unlock + `OWNER` assignment `400`, best-score keep (500 beats 900), sub-250 ms rejected, and `HGETALL room:8:arcade` = `{mem_ig9tnh: 500}`. Test rooms/users/users' Redis keys cleaned afterward.

#### Checkpoint 6B addendum — permanent leave/delete, lobby controls, whisper Tab cycling
- `callerRole` is confirmed on **every** `RoomResponse`, including `GET /api/rooms/me`, so the lobby can pick Delete vs Leave without an extra request.
- Two `204` endpoints in `RoomService`/`RoomController`:
  - `DELETE /api/rooms/{id}/members/me` — non-host only (`409` for OWNER/HOST, `404` if not a member); deletes the Postgres membership, removes the player from Redis `room:{id}:players` and broadcasts `LEFT` with the leaving player's actor. A left member can rejoin with the invite code.
  - `DELETE /api/rooms/{id}` — OWNER/HOST only (`403` otherwise, `404` if room missing); broadcasts `RoomEvent("CLOSED", null, [])`, deletes child `room_members` **first** (FK, gotcha #13), deletes the room, clears `room:{id}:players`, `room:{id}:arcade`, and evicts the blocked-tile cache.
- `RoomMemberRepository.deleteByRoom(Room)` added for the FK-safe delete; `RoomEvent.type` extended to include `CLOSED` with a nullable `actor`.
- Frontend `LobbyView`: each My Rooms row now shows **Delete** (OWNER/HOST) or **Leave** (MEMBER/MANAGER) with a confirm dialog, and filters the room out locally after success.
- Frontend `RoomCanvas`: in-room **Delete Room** / **Leave Room** (distinct from **Back to Lobby**, which only disconnects), automatic exit to the lobby on `CLOSED`, `/w` + **Tab** / **Shift+Tab** whisper autofill cycling through online players, 5-target arcade reflex run, and a "Save & Broadcast Layout" editor workflow. LAN-derived WS URL, `.members` live role subscription, and WS error banners were preserved from earlier fixes.
- **Verified headlessly (2 real STOMP clients + REST): 14/14 PASS** — `/rooms/me` callerRole, owner-leave `409`, non-member leave `404`, `LEFT` broadcast + membership removal, non-owner delete `403`, rejoin by code, owner delete `204`, `CLOSED` broadcast (`actor: null`, empty players), room `404`, and Redis `room:9:*` empty afterward.

### Checkpoint 7 — Guest Demo Pass, Pokémon Pacing & Drag-Painting, Rate Guards & Telemetry — ✅ DONE
- **Guest demo pass (zero `users`/`room_members` pollution):**
  - `POST /api/auth/guest` (`AuthService.loginAsGuest`) generates `"Guest_XXXX"` + negative `guestId` (`-ThreadLocalRandom.nextInt(10_000, 100_000)`), mints a 30-minute JWT (`role="GUEST"`, `guestId`), ensures designated public room `"Public Demo Office"` (internal lookup code `DEMO01`, `maxMembers=30`, starter desks/arcade/wall `layoutJson`) exists via `RoomService.getOrCreateDemoRoom()`, and returns `GuestAuthResponse(token, user, demoRoom)` with `demoRoom.code = null` so the internal code is never exposed to clients.
  - `JwtAuthenticationFilter` & `StompAuthChannelInterceptor` construct a transient in-memory `User` when `role == "GUEST"` without querying Postgres; `StompAuthChannelInterceptor` injects `RoomRepository` directly (avoiding circular bean dependency, gotcha #14) and restricts `GUEST` `SUBSCRIBE` frames to the demo room's ID.
  - `RoomService` blocks `GUEST` (`403`) from `createRoom`, `joinRoom`, `getRoom`, `listMembers`, `updateLayout`, `updateMemberRole`, `leaveRoom`, and `deleteRoom` (and returns `[]` for `getMyRooms`), preventing Hibernate `TransientObjectException` on transient principals; `joinRoom` also returns `404` if anyone submits the demo room's internal code, and `GameSocketController.join` enforces `room.getMaxMembers()` against Redis occupants.
- **Server hardening (`GameSocketController`):**
  - Move rate guard (`lastMoveMs`, 130 ms minimum interval): drops move packets arriving `< 130ms` apart before writing Redis or broadcasting.
  - Chat/whisper rate guard (`chatTimestamps`, max 5 messages per 10s window) + HTML escaping (`<` → `&lt;`, `>` → `&gt;`).
- **Telemetry channels:**
  - Added `spring-boot-starter-actuator` (`pom.xml` + `application.yaml` exposing `health,info,metrics`; `/actuator/**` permitted in `SecurityConfig`).
  - Added `TelemetryService` (`AtomicLong` counters for `activeSockets`, `totalMoveFrames`, `totalChatFrames` + Redis `room:*:players` total) wired into `WebSocketEventListener` & `GameSocketController`, exposed via authenticated `GET /api/telemetry` (`TelemetryController`).
- **Frontend (`types.ts`, `App.tsx`, `AuthView.tsx`, `RoomCanvas.tsx`):**
  - Added `GuestAuthResponse` and **"Try Live Demo as Guest"** 1-click entry straight into `RoomCanvas` (with **"Exit Demo"** logout and member-fetch/delete guards for guests).
  - Pokémon overworld pacing (`STEP_COOLDOWN_MS = 160`, ~6.25 tiles/sec) + smooth `visualPosRef` frame lerp (`0.28`).
  - Click-and-drag painting (`isPaintingRef` + `paintTileAtEvent` on mouse down/move/up/leave) and isolated `drawTile` / `drawAvatar` helpers.
- **Verified:** `npm run build` (`tsc -b && vite build`) + `.\mvnw.cmd compile` passed; restarted backend on `:8080` and ran 31 headless checks (Actuator, `/api/telemetry` auth/live/disconnect, guest JWT + zero `users` rows, negative/positive Redis coexistence, 403 guards, STOMP private-room subscribe block, `<130ms` move drop, `>=5/10s` chat drop + `<`/`>` escaping): **31/31 PASS**. Test user/room/Redis keys cleaned.

### Checkpoint 8 (8A + 8B) — Floor Templates, Room Cloning, Focus Pods & Living Demo `OfficeBot` — ✅ DONE
- **Templates & Room Cloning (8A):**
  - `TileDto` updated to `(int x, int y, String type, String meta)` with `@JsonInclude(NON_NULL)` and a 3-arg compatibility constructor so legacy payloads deserialize cleanly while future metadata is supported.
  - `FloorTemplate` enum (`BLANK`, `STARTUP_HUB`, `ARCADE_LOUNGE`, `FOCUS_STUDIO`) with `fromKey(...)` (`400 Bad Request` on unknown keys).
  - `GET /api/rooms/templates` (`FloorTemplateResponse`), `CreateRoomRequest.template`, and `POST /api/rooms/{id}/recreate` (`RecreateRoomRequest`, member-only, non-`GUEST`, clones `gridWidth`/`gridHeight`/`layoutJson` with a fresh 6-char code and primes `blockedTilesCache`).
- **Rate-Guard & Cleanup Polish:**
  - `GameSocketController.MIN_MOVE_INTERVAL_MS` tuned from `130ms` to `95ms` (jitter margin for `160ms` client steps); `WebSocketEventListener.handleDisconnect` calls `clearRateState(userId)` to prune `lastMoveMs` and `chatTimestamps`.
- **Deep Work `FOCUS` Pods & Living Demo `OfficeBot` (8B):**
  - `RoomService.updateLayout` accepts `"FOCUS"`, while `blockedFromTiles` blocks only `"WALL"` and `"DESK"` so `"FOCUS"` pods remain walkable.
  - `@EnableScheduling` on `GamesaasApplication` + `DemoBotService` (`@Scheduled(fixedDelay = 1500)`, `BOT_USER_ID = -1L`, `"OfficeBot"`): stays absent when 0 humans are in `Public Demo Office`, patrols walkable tiles (`!roomService.isBlocked`) and broadcasts `JOINED`/`MOVED` when humans are present, and sends rotating proximity chat tips to `/topic/room.{id}.chat` when a human is within 5 tiles (every 8-tick cooldown).
- **Frontend (`types.ts`, `FloorPreview.tsx`, `LobbyView.tsx`, `RoomCanvas.tsx`):**
  - `FloorPreview` + `LobbyView`: split left column (**Create Room** upper half + **Join Room** lower half) paired with a live `24×16` **Layout Preview** pane on the right (showing walls, desks, arcade, focus pods, and `(2, 2)` spawn), plus **Recreate** button on each My Rooms row.
  - `RoomCanvas`: `POD` (`FOCUS`) tile rendering, `FOCUS` brush + preset selector in floor editor, **Focus Shield** toggle + translucent shield aura + **Focus Inbox** buffer for muted proximity messages (whispers still deliver immediately), and amber `OfficeBot` avatar (excluded from `/w` Tab whisper candidates).
- **Verified:** `npm run build` (`tsc -b && vite build`) + backend compile/restart passed; ran 15 headless checks (`GET /api/rooms/templates`, template create/`400` invalid, `recreate` + `403`/`404` guards, `TileDto.meta` + `NON_NULL`, walkable `FOCUS` pod, `110ms` accepted / `20ms` dropped / `WALL` blocked, `OfficeBot` zero-idle, active patrol, proximity tip, and disconnect cleanup): **15/15 PASS**. Test users/rooms/Redis player keys cleaned.

### Checkpoint 9A — Space-Tied Room Tiers (`COZY` & `HALL`) — ✅ DONE
- `model/RoomSize.java`: added `COZY(24, 16, 6, "Cozy Room (24×16, up to 6)")` and `HALL(32, 22, 15, "Team Hall (32×22, up to 15)")` with `fromKey(String)` (defaults null/blank to `COZY`, throws `400 Bad Request` on unknown values).
- `CreateRoomRequest` & `RecreateRoomRequest` gained optional `String size`.
- `RoomService.createRoom` & `RoomService.recreateRoom` resolve `RoomSize` (inferring from `source` dimensions on `recreateRoom` when `size` is omitted), apply `gridWidth`/`gridHeight`, default `maxMembers` to `tier.defaultMaxMembers()`, reject `maxMembers` outside `2..tier.maxMembers()` with `400`, and validate template/source tiles against the chosen `gridWidth × gridHeight`.
- **Verified:** restarted backend on `:8080` and ran 11 headless checks (`MEGA` → `400`, default `COZY` `24×16`/`6`, `COZY` `maxMembers=7` → `400` / `4` → `201`, `HALL` `32×22`/`15`, `HALL` `16` → `400`, tile at `(30,20)` in `HALL`, `recreate` preserving `HALL`, downsizing out-of-bounds layout → `400`, upsizing `COZY` → `HALL` `201`, `recreate` over-cap → `400`): **11/11 PASS**. Test user/rooms cleaned.

### Checkpoint 9B — Spatial Neumorphic UI, `COZY`/`HALL` Selector, `TelemetryHud` & `driver.js` Tour — ✅ DONE *(sprite assets deferred)*
- **Spatial Neumorphic Theme (`index.css`):** dark ambient gradients, blurred translucent glass/neumorphic `.card` surfaces, tactile recessed inputs/selects, `.tier-toggle` / `.tier-btn`, `.hud-panel` stats grid, wider `1180px` container for `32×22` halls, and custom `.gamesaas-tour` dark `driver.js` popover styles.
- **`COZY` / `HALL` Tier Selector (`LobbyView.tsx`, `FloorPreview.tsx`):** added **Cozy Room** (`24×16 • Up to 6`) vs **Team Hall** (`32×22 • Up to 15`) toggle in **Create Room** (`POST /api/rooms` sends `size`); `FloorPreview` dynamically adapts grid dimensions and tile scale (`15px` vs `12px`) to preview `24×16` vs `32×22` live.
- **Live Server `TelemetryHud` (`TelemetryHud.tsx`, `types.ts`):** collapsible HUD panel polling `GET /api/telemetry` every `3s` while open (`Active Sockets`, `Redis Players`, `Move Frames`, `Chat / Whisper Frames`).
- **Guided Onboarding (`RoomCanvas.tsx`, `driver.js`):** 5-step tour (`Walk & Explore`, `Deep Work Focus Shield`, `Proximity Chat & /w Whispers`, `Floor Editor & Arcade`, `Live Server Telemetry`) auto-running once per browser (`gamesaas_tour_seen`) with a **? Tour** replay button in the room header.
- **Deferred (per user):** `public/sprites/*.png` pixel-art sprites skipped until reference images are added; `RoomCanvas` continues using isolated `drawTile`/`drawAvatar` vector fallbacks with zero `404` asset requests.
- **Verified:** `npm run build` (`tsc -b && vite build`, 43 modules) and `npm run lint` (`0` errors) both passed; backend `:8080` (`UP`) and Vite `:5173` running.

### Final Build Pass — Hardware Aesthetic, Hidden `/ops`, Personal Desks, Worldwide Friends & Multi-Game Arcade — ✅ DONE
- **Hidden `/ops` Telemetry (`TelemetryController`, `TelemetryService`, `OpsView.tsx`):**
  - `GET /api/telemetry` is permitted in `SecurityConfig` and gated in `TelemetryController` by `X-Ops-Key` (`${APP_OPS_KEY:dev-ops-key}`), returning `404 Not Found` on missing/invalid keys.
  - Snapshot reports `instanceId`, `environment`, `activeSockets`, `activePlayers`, `activeRooms`, `totalMoveFrames`, `totalChatFrames`, `droppedMoveFrames`, `droppedChatFrames`, Postgres row counts, HikariCP pool stats, Redis `PING` latency / memory / ops, and JVM heap.
  - Moved telemetry out of `RoomCanvas.tsx` and the `driver.js` tour (now 4 steps) into the standalone `/ops` route (`App.tsx` + `OpsView.tsx` with `sessionStorage` key prompt).
- **Room/Bedroom Customization & Personal Desk Ownership (`RoomService`, `RoomCanvas.tsx`):**
  - Expanded `ALLOWED_TILE_TYPES` with `FURNITURE` (solid, blocks movement) and `DECOR` (walkable), supporting bedroom/studio `meta` item keys and `desk:<username>` desk assignment.
  - Added `PUT /api/rooms/{id}/tiles/personal` so `MEMBER`s can place/erase `DECOR` items within a 1-tile radius of their assigned desk without overwriting structural tiles.
- **Worldwide Friends & Goodie Gifting (`Friendship`, `UserInventory`, `FriendService`, `FriendController`, `FriendSocketController`, `FriendsDrawer.tsx`):**
  - Added `friendships` and `user_inventory` tables, REST endpoints (`/api/friends/**`, `/api/inventory/**`), and STOMP `/app/friends.chat` + `/app/friends.gift` (`matcha_latte`, `bonsai_pot`, `pixel_trophy`, `retro_handheld`, `desk_lamp`) routing across rooms via `/user/queue/friends`.
- **Multi-Game Arcade (`SocketDtos`, `GameSocketController`, `ArcadeModal.tsx`):**
  - Namespaced Redis leaderboards as `room:{id}:arcade:{gameId}` supporting `REFLEX` (lowest ms wins), `SNAKE` (`16×16` canvas Snake, highest score wins), and `TYPER` (15s terminal speed-typing sprint, highest WPM wins).
- **Hardware Aesthetic Overhaul (`index.html`, `index.css`, `FloorPreview.tsx`, `AuthView.tsx`, `RoomCanvas.tsx`):**
  - Replaced purple/indigo glows with deep charcoal `#0c0e11` + `24px` dot-grid, `#13161b` translucent panels (`1px` hairline borders), warm amber `#d97706`/`#ea580c` accent, `#10b981` live presence dot, `JetBrains Mono` tabular numbers, and sharp `6px` `driver.js` popovers.
- **Verified:** `npm run build` (`45` modules), `npm run lint` (`0` errors), backend compile/restart on `:8080`, and **17/17 headless checks PASS** (`404`/`200` `/ops` gate, Hikari/Redis/JVM/dropped-frame telemetry, `FURNITURE`/`DECOR`/personal-desk `403`/`200`, `SNAKE`/`TYPER` leaderboards, cross-room friend chat, goodie gifting + `user_inventory` placement). Test data cleaned.

---

## 7. File inventory (`gamesaas/src/main/java/com/example/gamesaas/`)

```
GamesaasApplication.java
config/SecurityConfig.java
config/RedisConfig.java
config/PlainJsonJacksonCodec.java
config/WebSocketConfig.java
controller/AuthController.java
controller/FriendController.java
controller/FriendSocketController.java
controller/HealthController.java
controller/UserController.java
controller/RoomController.java
controller/TelemetryController.java
controller/GameSocketController.java
dto/RegisterRequest.java
dto/LoginRequest.java
dto/AuthResponse.java
dto/FriendDtos.java
dto/GuestAuthResponse.java
dto/UserResponse.java
dto/CreateRoomRequest.java
dto/FloorTemplateResponse.java
dto/JoinRoomRequest.java
dto/RecreateRoomRequest.java
dto/RoomResponse.java
dto/RoomMemberResponse.java
dto/TileDto.java
dto/UpdateLayoutRequest.java
dto/UpdateMemberRoleRequest.java
dto/SocketDtos.java
listener/WebSocketEventListener.java
model/FloorTemplate.java
model/Friendship.java
model/FriendshipStatus.java
model/User.java
model/UserInventory.java
model/Room.java
model/RoomMember.java
model/RoomRole.java
model/RoomSize.java
repository/FriendshipRepository.java
repository/UserRepository.java
repository/UserInventoryRepository.java
repository/RoomRepository.java
repository/RoomMemberRepository.java
security/JwtService.java
security/JwtAuthenticationFilter.java
security/StompAuthChannelInterceptor.java
service/AuthService.java
service/DemoBotService.java
service/FriendService.java
service/RoomService.java
service/TelemetryService.java
```

**Frontend (`frontend/src/`):**
```
api.ts
types.ts
App.tsx
index.css
main.tsx
components/ArcadeModal.tsx
components/AuthView.tsx
components/FloorPreview.tsx
components/FriendsDrawer.tsx
components/LobbyView.tsx
components/OpsView.tsx
components/RoomCanvas.tsx
```

---

## 8. How to run

1. Start **Docker Desktop** and wait until `docker info` succeeds.
2. From repo root: `docker compose up -d`  (Postgres on 5433, Redis on 6379).
3. From `gamesaas\`: `.\mvnw.cmd spring-boot:run` (or run `GamesaasApplication`).
4. Smoke test: `GET http://localhost:8080/api/health` → `{"status":"UP","userCount":N}`.
5. Frontend: from `frontend\`: `npm run dev` → http://localhost:5173.

Quick API smoke (PowerShell):
```powershell
$login = Invoke-RestMethod -Method POST -Uri http://localhost:8080/api/auth/login `
  -ContentType application/json -Body '{"username":"playerone","password":"secretpassword123"}'
Invoke-RestMethod -Uri http://localhost:8080/api/users/me -Headers @{ Authorization = "Bearer $($login.token)" }
```

Live-sync check:
- Open two browser windows (normal + incognito) at `http://localhost:5173`, log in as two different users, enter the same room, move with WASD.
- Inspect Redis: `docker exec gamesaas-redis redis-cli HGETALL room:1:players`.

---

## 9. Current DB state (dev)

- users: `playerone` (1), `playertwo` (2), `playerthree` (3), `0x-NaN` (4), `throwaway321` (7)
- users has **no `email` column** (dropped during the username-only refactor)
- rooms:
  - `Speedrun Arena` / `BHP2MA` (max 4, grid 24×16)
  - `Duo Room` / `6XSYU4` (max 2, grid 24×16)
  - `Part A Room` / `3KHT6C` (max 6, grid 24×16)
  - `firelink?` / `456JYE` (max 8, grid 24×16)
  - `Public Demo Office` / `DEMO01` (id 11, max 30, grid 24×16, starter desks/arcade/wall)
- room_members:
  - room 1: playerone `OWNER`, playertwo `MEMBER`
  - room 2: playerone `OWNER`, playertwo `MEMBER`
  - room 3: playerone `OWNER`, playertwo `MANAGER`
  - room 4: 0x-NaN `OWNER`, throwaway321 `MEMBER`
- Redis: `room:{id}:players` hashes are ephemeral (present only while players are connected); `room:{id}:arcade` persists best reaction times per room

---

## 10. Progress log (append new entries below)

- **2026-12-10** — Checkpoints 1–3 implemented and verified end-to-end. Fixed two config bugs along the way: YAML `app.jwt.*` nesting and `/error` `permitAll` (was masking 404/409 as 403). Port remapped to 5433 to avoid native Postgres 17.
- **2026-12-11** — Part A landed: roles renamed/extended to `OWNER/MANAGER/MEMBER`, owner-only role-management endpoint, room grid dimensions + `layoutJson`, and CORS for Vite (`localhost:5173`). Required a manual DB migration (legacy `HOST` rows + `role` CHECK constraint + new NOT-NULL room columns). Restart verified clean: no compile/DDL errors, health `UP` (3 users), role update → `MANAGER` persisted, guards (`400`/`403`) correct. Backend running on `8080`, ready for Part B (Vite frontend).
- **2026-12-11** — Part B prep — Removed email from the account model end-to-end (username-only): entity/DTOs/repo/JWT subject/filter/AuthService + frontend `AuthView`/`types`, and `ALTER TABLE users DROP COLUMN email;`. Verified login/me/register/duplicate-409 by username; JWT `sub` is now the username. Existing email-subject JWTs are invalid → users must re-login. Deferred the guest demo pass until after Checkpoint 5 (needs Redis presence + DB-less auth path). Backend `compile` + frontend `npm run build` both pass.
- **2026-12-11** — Checkpoint 5 landed: STOMP over native WebSocket at `/ws` (JWT on CONNECT via `findByUsername`, membership-checked SUBSCRIBE), Redisson-backed presence/positions (`room:{id}:players`), join/move/left broadcasts, and a `@stomp/stompjs` client that renders all players live. Move ticks touch Redis only, never Postgres. Found and fixed a Redisson `JsonJacksonCodec` type-info bug (final records → `@class` mismatch) with `PlainJsonJacksonCodec`. Verified with two real STOMP clients: JOINED→MOVED→LEFT all delivered; `HGETALL` mirrored state and emptied on exit. Backend + frontend builds pass.
- **2026-12-11** — Checkpoint 5 hardening — Hardened dev frontend/WS wiring for non-localhost access: CORS + `/ws` allowed-origin patterns now accept `localhost`, `127.0.0.1` and `http://*:5173` (LAN/Tailscale), and the frontend derives the API/WS host from `window.location.hostname` instead of hardcoding `localhost` (`src/api.ts`, `RoomCanvas.tsx`). Added visible `onStompError`/`onWebSocketError`/close banners in `RoomCanvas` so a failed socket isn't silent. Raw WS handshakes: localhost/127.0.0.1/LAN → `101`, wrong port → `403`. **User confirmed two-tab live sync works after a hard refresh.**
- **2026-12-11** — Checkpoint 6A landed: proximity chat (`/app/room.{id}.chat` → `/topic/room.{id}.chat`, coords read from Redis, client filters ≤5 tiles) and 1:1 whispers (`/user/queue/whispers`, target + sender echo, Redis-occupant check). `User` now implements `Principal`; broker enables `/queue` + `/user` prefix. Frontend adds a chat/whisper panel and speech bubbles. Fixed a SUBSCRIBE guard bug where `.chat` destinations failed numeric parsing and closed the socket. Headless 2-client test: 9/9 PASS; test data cleaned.
- **2026-12-11** — Checkpoint 6B landed: role-gated floor-plan editor (`PUT /api/rooms/{id}/layout` persists a sparse `layout_json`, refreshes an in-memory block cache, and broadcasts `LayoutEvent`), server-side WALL/DESK collision in `move` (Redis-only ticks), `GET /api/rooms/{id}/members`, live member-list broadcast after role changes (`callerRole` added to `RoomResponse`), and a Redis-best-score arcade leaderboard (`room:{id}:arcade`, top-10 broadcast). Frontend got a tile painter/eraser, local collision prediction, member Promote/Demote controls, and a reaction mini-game overlay. Headless 2-client test: 25/25 PASS; `HGETALL room:8:arcade` confirmed; test data cleaned.
- **2026-12-11** — Checkpoint 6B addendum landed: `callerRole` confirmed on `GET /rooms/me`; two `204` DELETE endpoints (non-host `leaveRoom` with Redis presence removal + `LEFT` broadcast, owner-only `deleteRoom` with FK-safe child-first deletion, `CLOSED` broadcast, Redis key/cache cleanup). `LobbyView` gained Delete/Leave buttons; `RoomCanvas` gained in-room Delete/Leave, auto-exit on `CLOSED`, `/w` + Tab whisper cycling, and a 5-target arcade run, while keeping the LAN WS URL, live `.members` sync and error banners. Headless 2-client test: 14/14 PASS; test users/room/Redis keys cleaned.
- **2026-12-11** — Checkpoint 7 landed: 1-click Guest Demo Pass (`POST /api/auth/guest`, synthetic in-memory `GUEST` principal with negative `guestId`, designated `DEMO01` public demo room, HTTP + STOMP room/role guards), server movement (`<130ms`) & chat (`5/10s` + `<`/`>` escaping) guards, Actuator + `TelemetryService` / `GET /api/telemetry`, and frontend guest flow + Pokémon pacing (`160ms` + lerp) + click-and-drag painting + isolated `drawTile`/`drawAvatar` helpers. Fixed a circular Spring dependency between `StompAuthChannelInterceptor` and `RoomService` and transient-principal guards in `RoomService`. Backend compile, Vite build, and 31/31 headless checks all PASS; test data cleaned.
- **2026-12-11** — Checkpoint 7 addendum (anti-flooding demo room hardening): masked `RoomResponse.code` as `null` for `Public Demo Office` (internal `DEMO_CODE`), blocked `GUEST` (`403`) and demo-code joins (`404`) on `POST /api/rooms/join`, enforced `room.getMaxMembers()` in Redis on STOMP `join`, and updated `types.ts` / `RoomCanvas.tsx` / `LobbyView.tsx` to omit `Code:` when `null`. Rebuilt frontend, restarted backend, and re-verified 31/31 PASS.
- **2026-12-11** — Checkpoint 8 (8A + 8B) landed: floor layout templates (`FloorTemplate`, `GET /api/rooms/templates`, `CreateRoomRequest.template`), room cloning (`POST /api/rooms/{id}/recreate`), future-proof `TileDto` (`meta`, `@JsonInclude(NON_NULL)`), `95ms` move jitter guard + disconnect rate-map cleanup, walkable `FOCUS` pods + client **Focus Shield** / **Focus Inbox**, and `@Scheduled` `DemoBotService` (`OfficeBot`, `userId = -1L`, zero idle traffic, walkable patrol + proximity tips). Frontend build, backend compile/restart, and 15/15 headless checks all PASS; test data cleaned.
- **2026-12-11** — Checkpoint 8 addendum (Lobby layout preview): added `FloorPreview.tsx` (live `24×16` canvas preview with Wall/Desk/Arcade/Focus Pod/Spawn legend) in the right-hand pane of `LobbyView.tsx`, and stacked **Create Room** (upper half) and **Join Room** (lower half) into a split left-hand column. `npm run build` (`tsc -b && vite build`) exited `0` (40 modules).
- **2026-12-11** — Checkpoint 9A landed: added `RoomSize` enum (`COZY` `24×16` max `6`, `HALL` `32×22` max `15`), optional `size` on `CreateRoomRequest`/`RecreateRoomRequest`, and `RoomService` tier validation (`400` on unknown size, out-of-range `maxMembers`, or out-of-bounds tiles). Restarted backend on `:8080` and verified 11/11 headless checks PASS; test data cleaned.
- **2026-12-11** — Checkpoint 9B (UI & tour pass; sprite assets deferred) landed: installed `driver.js`, applied dark translucent spatial neumorphic CSS (`index.css`), added `COZY`/`HALL` tier selector + live `24×16`/`32×22` `FloorPreview` resizing (`LobbyView.tsx`, `FloorPreview.tsx`), collapsible `TelemetryHud.tsx` (`GET /api/telemetry`), and 5-step `driver.js` onboarding + `? Tour` replay button (`RoomCanvas.tsx`). `npm run build` (43 modules) and `npm run lint` (`0` errors) passed.
- **2026-12-11** — Final Build Pass landed: stripped purple/indigo gradients for charcoal `#0c0e11` + `24px` dot-grid + warm amber `#d97706` + `JetBrains Mono` (`index.css`, `index.html`, sharp `6px` `driver.js` tour); moved telemetry to hidden `/ops` route (`OpsView.tsx`, `X-Ops-Key` `404` gate, Hikari/Redis/JVM/dropped-frame metrics); added `FURNITURE`/`DECOR` tiles + `PUT /api/rooms/{id}/tiles/personal` desk zones; added `friendships` + `user_inventory` worldwide friend chat/gifting (`FriendService`, `FriendsDrawer.tsx`); added multi-game `REFLEX`/`SNAKE`/`TYPER` arcade cabinets (`ArcadeModal.tsx`). `npm run build` (45 modules), `npm run lint` (`0` errors), and 17/17 headless checks PASS; test data cleaned.
- **2026-12-11** — Final Build Pass addendum — Arcade movement lock: opening an arcade game pauses room-avatar movement and movement broadcasts while the game receives keyboard input. Closing the arcade restores walking on a fresh keypress, so held keys do not move the avatar on exit. Frontend build and lint passed (lint reported warnings); browser playtest pending.
- **2026-12-11** — Final Build Pass follow-up — Local backend recovery: Vite was serving on `:5173`, but Spring Boot was not listening on `:8080`, causing the browser's fetch error. Started Spring Boot and verified `/api/health` reports `UP` and `POST /api/auth/guest` returns `200` with a guest session, the public demo room, and the expected CORS header for the Vite origin.
- **2026-12-11** — Final Build Pass follow-up — Public Demo Office upgrade and production configuration: seeded FOCUS pods, FURNITURE/DECOR and REFLEX/SNAKE/TYPER cabinets from `demo-layout.json`. Updated only `DEMO01` (id 11) in local Postgres and restarted to refresh the collision cache. Externalized Vite and backend settings, added a `prod` profile with schema validation and SQL logging off, removed bundled JWT/ops defaults, and shared an exact-origin allowlist between HTTP and WebSocket. Restricted STOMP broker destinations and made the 95 ms move guard atomic. Local verification: guest demo returns all 13 tiles, unlisted HTTP/WS origins return `403`, ops request without a key returns `404`, unauthenticated Actuator metrics return `403`, and two guests verified move throttling plus the shared five-message chat/whisper window and escaped text. Reviewed `FriendsDrawer` text rendering and friend-message escaping. Backend compile and frontend build passed; lint reported warnings only. Hosted secrets, Redis TLS, and deployed HTTPS/WSS remain to be verified in production. See `DEPLOYMENT.md`.
- **2026-12-11** — Final Build Pass follow-up — React lint cleanup and two-tab browser playtest: fixed all eight warnings in `LobbyView`, `FriendsDrawer`, `RoomCanvas`, and `ArcadeModal`. Derived tile state directly, stabilized arcade score submission, and kept Typer input from restarting its countdown. `npm run lint` passed with no warnings and `npm run build` passed. Two isolated Edge tabs verified guest entry and presence in DEMO01, proximity chat and Focus buffering, Tab-completed whispers, synchronized movement, Snake's avatar movement lock and fresh-keypress recovery, and presence cleanup on exit. No uncaught browser errors.
- **2026-12-12** — Final Build Pass follow-up — Re-verified `npm run lint` (0 warnings) and `npm run build` (45 modules, 0 errors). Docker Desktop had stopped, causing backend startup to fail with `localhost:5433` connection refused and Hibernate dialect detection failure; restarted Docker Desktop, brought `gamesaas-postgres` and `gamesaas-redis` back up, restarted Spring Boot, and confirmed `/api/health` `UP`, `POST /api/auth/guest` `200` with 13 demo tiles (`REFLEX`, `SNAKE`, `TYPER`), and Vite `200`. A fresh two-tab Edge/playwright-core checklist passed 6/6: guest presence exchange, proximity chat + Focus Shield buffering, `/w` Tab autocomplete and whisper delivery, WASD movement sync, Snake movement lock with fresh-keypress recovery, and guest exit presence cleanup with no uncaught browser errors.
- **2026-12-12** — Final Build Pass follow-up — Local Texture Room: unpacked six asset packs and cataloged 293 images with native dimensions. The Vite preview at `/texture-preview/` can filter by pack/category, swap floor, wall, desk, chair and prop sprites, and preview sit/stand and desk-use interactions. `python assets/prepare_sprites.py` regenerates the catalog. Edge browser smoke passed asset loading, filtering, sprite substitution, reset, mouse and keyboard furniture controls, and mobile-width layout. Frontend build and lint passed.
- **2026-12-12** — Final Build Pass follow-up — Texture scaling and character creation: generated ASCII-named lossless WebP previews at up to 128 px, cropped transparent margins from props, and sized display props to one 32 px floor tile. Combined preview image size dropped from 356,674 to 84,896 bytes. Added first-sign-in character creation for accounts without a saved avatar, with five outfit colors and three accessory options. PostgreSQL stores the selected style and room snapshots carry it to the canvas renderer. Edge verified all 293 previews decode, registration opens the creator, the choice survives reload, and the live room draws the saved sprite. Backend compile, frontend build and lint passed; temporary accounts and rooms were removed. Production schema instructions are in `DEPLOYMENT.md`.
- **2026-12-12** — Final Build Pass follow-up — Texture Room tabletop customization: enlarged the desk and chair previews while keeping freestanding props at 32 px. Added three separately swappable and removable 16 px tabletop slots, reused the existing player sprites with outfit and accessory controls, and added a candle flicker that respects reduced-motion preferences. Edge verified placement/removal, candle motion, outfit swaps, sit/work interactions, reset, and mobile width; frontend lint and build passed. Speaker/TV audio is pending the user's royalty-free tracks. Include credits for all six texture packs, with creator links and applicable attribution, when writing the README.
- **2026-12-12** — Final Build Pass follow-up — Texture Room avatar scale: increased the preview player sprite from 32 px to 48 px, anchored at the feet to preserve its standing, sitting, and working positions relative to the furniture.
- **2026-12-12** — Final Build Pass follow-up — Desk customization close-up: added a desk-centered camera zoom and modal editor in live rooms for members with an assigned desk. Mouse, WASD, and arrow keys select cubicle tiles; Enter places decor, and movement pauses while the editor is open. The Texture Room also gained a zoomed tabletop editor for its three prop slots. Both respect reduced-motion preferences. Edge verified selection, placement/removal, Escape, and live persistence; frontend lint and build passed.
- **2026-12-12** — Final Build Pass follow-up — Global room lighting: every live room uses its owner's browser time zone after sync (UTC until then). Daylight runs from 06:00 to 19:00; a shared switch illuminates dark rooms until dawn. State persists in Postgres and changes broadcast via STOMP. Two Edge tabs in different time zones verified owner-only clock changes, a shared night phase, live switching, persisted state after reload, and the 06:00 cutoff. Backend compilation, frontend lint and build passed. Production schema update documented in `DEPLOYMENT.md`.
- **2026-12-12** — Final Build Pass follow-up — Live room textures: integrated selected pixel-art floor, wall, desk, furniture, and decor textures into the shared room renderer. The Public Demo Office uses the same renderer, with existing shapes as fallbacks for unmapped items. Edge verified guest entry, sprite rendering, and movement in the live demo. Frontend lint and build passed.
- **2026-12-12** — Final Build Pass follow-up — Demo furnishing, walking pace, and room jukebox: doubled movement interval from 160 to 320 ms, updated `DEMO01` to 28 tiles with grouped seating, lamps, day/night windows and animated speaker notes, and labeled the room clock with its time zone. Added a walk-up jukebox that shares supported YouTube/Spotify selections via Redis and STOMP, with opt-in listening per browser. Backend compile, frontend lint/build, and two-tab Edge smoke passed for movement, proximity UI, track sharing, and embed URLs (provider media playback was stubbed). Removed the temporary demo music selection.
- **2026-12-12** — Final Build Pass follow-up — Live seating, collision and prop animation: added synchronized sit/stand at office chairs (click or E from an adjacent tile); normal walking also stands you up. The server now validates single cardinal steps from the last accepted position, with matching collision rules for walls, furniture, plants, candles and other solid props. Exported plant-sway and candle-flicker WebP sprite sheets with static reduced-motion fallbacks, detailed the taller jukebox, and moved demo windows to the top border. Updated local `DEMO01` to 45 tiles. Backend compile, frontend build/lint, and live Edge checks passed for seat controls, chair and plant collision, border windows and animated frames.
- **2026-12-12** — Final Build Pass follow-up — Furniture proportions and audio-only jukebox: added the live prop-size table in `frontend/src/room-prop-sizes.ts` for larger desks/couches and smaller chairs/lamps, placed lamps on two demo desks, and updated `DEMO01` to 43 tiles. Replaced video embeds with a Redis-backed room queue for direct HTTPS audio files, opt-in listening, track title, elapsed/remaining time, and automatic advance. Backend compile, frontend lint/build, and a two-guest Edge test using WAV fixtures passed for shared enqueue, actual audio element playback, moving progress, and next-track sync.
- **2026-12-12** — Final Build Pass follow-up — Jukebox link removal and mute control: removed the direct audio-link form, Redis URL queue, `/api/rooms/{id}/music` controller, and STOMP `.music` topic. The jukebox panel now exposes a persisted per-browser room-audio mute toggle. Frontend lint and build passed (56 modules), backend clean compile and restart passed, the removed endpoint returned `404`, and an Edge guest smoke confirmed the mute state persists in `localStorage`.
- _(next entry…)_
- **2026-12-12** — Final Build Pass follow-up — Hub-table dolly zoom, tabletop items, and sofa seating: tables marked with `table` / `table:*` now trigger a proximity camera dolly, a lamp on/off control, and add/remove actions for candles, matcha, and bonsai. Added `PUT /api/rooms/{id}/tables/{x}/{y}`; it validates the player's Redis position (must stand adjacent), accepts demo guests and room members, canonicalizes table metadata, persists the layout, refreshes collision cache, and broadcasts the update. Expanded frontend and backend seat detection from office chairs to `sofa_2seat`, including click/E sit and stand. Frontend lint and build passed (57 modules), backend clean compile and restart passed, and an Edge guest smoke reached the demo table, confirmed the `scale(1.65)` dolly, toggled the light, added/removed a candle, and sat/stood on the couch with no page errors. Demo table state restored to lamp-only.
- **2026-12-12** — Final Build Pass follow-up — Contextual action popups: moved the table and seat controls off the small header hint and into right-side action popups. Near a hub table, a `Q Edit table` popup opens the table panel; `Q` closes it and movement pauses while editing. Near a chair or couch, an `E Sit` popup appears, changing to `E Stand` while seated. Removed the old inline seated/sit text. Frontend lint and build passed (57 modules); Edge smoke confirmed closed-by-default table UI, Q open/close, movement lock, seat/stand prompts, removed top hints, and no page errors.
- **2026-12-12** — Final Build Pass follow-up — Q-gated table camera and lamp glow: proximity no longer zooms the room; the dolly only runs while the hub-table editor is open via `Q`. Added a soft white radial light gradient on tables whose `desk_lamp` item is present. Frontend lint and build passed (57 modules); Edge smoke confirmed the normal room view stays unzoomed, `Q` opens the zoomed editor, the lamp glow renders on canvas, and no page errors occurred.
- **2026-12-12** — Final Build Pass follow-up — Weather/time windows and light-effect removal: removed the table lamp glow, the shared day/night room tint, the lamp on/off controls, and the lighting WebSocket/UI from the live room. Desk lamps, candles, and other lamp sprites remain as normal tabletop/decor sprites. Added `frontend/src/room-weather.ts`: Open-Meteo current `weather_code`/`is_day` via browser geolocation, refreshed every 10 minutes, with room-time-zone/browser-time fallback when geolocation is unavailable. Windows now render clear, cloudy, rain, snow, fog, and storm palettes with day/night variants; rain and snow animate and honor reduced motion. Frontend lint and build passed (57 modules), backend clean compile passed, and Edge smoke verified clear day, clear night, rain night, snow day, geolocation-denied fallback, removal of lighting UI/overlay, and a lamp sprite without a light-effect control; no page errors. Demo table remains unmodified.
- **2026-12-12** — Final Build Pass follow-up — Browser-local daylight windows: superseded the Open-Meteo/geolocation window-weather pass. Removed all location prompts, Open-Meteo requests, weather-code mapping, and weather-specific window art. `frontend/src/room-daylight.ts` now derives daylight from the browser local clock only (`06:00–19:00`), refreshed every minute; windows render a simple sun/day or moon/night appearance. Lighting effects, lamp toggles, and the shared lighting overlay remain removed, and desk lamps stay as regular tabletop sprites. Frontend lint and build passed (57 modules); Edge smoke with a fixed browser clock verified local noon and 23:00 day/night windows, no external weather/geolocation requests, no lighting UI, and no page errors.
- **2026-12-12** — Final Build Pass follow-up — Local jukebox assets prepared: installed `yt-dlp` 2026.12.06 and FFmpeg 9.1; rewrote `mp3/mp3_script.py` with the seven requested tracks and `frontend/public/audio` as the output directory. Downloaded and converted all tracks to 128 kbps MP3, trimmed the 70-minute Takata mix into `takata_bossa_flair.mp3` (1:56) and `takata_waves_of_rhythm.mp3` (3:49), and deleted the full mix. Final audio folder contains eight tracks (`twice_heart_shaker_lofi`, `twice_what_is_love_lofi`, `newjeans_supernatural_lofi`, `skz_chk_chk_boom_lofi`, `nujabes_luvsic_pt1_inst`, `nujabes_atmosphere_supreme`, `takata_bossa_flair`, `takata_waves_of_rhythm`). Durations verified with `ffprobe`; the script now also runs both trims and removes the full mix on rerun. This music scope was later removed for the first edition.
- **2026-12-12** — Final Build Pass follow-up — First-edition music scope removed: deleted the seeded playlist manifest, room jukebox UI, marquee, mute/autoplay wiring, jukebox/speaker rendering, app speaker textures, and the downloaded MP3 assets. Removed jukebox/speaker tiles and editor options, updated `demo-layout.json`, and removed the three audio tiles from local `DEMO01` (now 40 tiles). Frontend lint/build passed (56 modules) and backend compile passed; no music, jukebox, or speaker code/assets remain in the deployed app.
- **2026-12-12** — Local multiplayer stress and security verification: ran 20 concurrent STOMP sessions (12 registered accounts in a 32×22 HALL plus 8 guest sessions). Collected 770 move samples at avg 21.8 ms, p95 31.7 ms, max 36.5 ms; peak telemetry showed 20 active sockets, +10 dropped moves, and +5 dropped chats. Verified multi-tile teleport rejection, move/chat flood guards (3/8 chat messages allowed), HTML escaping of `<script>`, and owner room deletion (`204` plus `CLOSED` broadcast). Deleted the temporary stress script, removed all `stress_%` users, cleared stale Redis player maps, and reran frontend lint/build successfully (56 modules).
- **2026-12-12 — Final local test results (recorded)**: Docker `gamesaas-postgres` and `gamesaas-redis` were Up and `/api/health` returned UP. Music cleanup was verified with `mp3/` and `frontend/public/audio/` absent. Stress run: 20 concurrent STOMP sockets (12 registered in HALL `#34`, 8 guest sessions), HALL presence 12/12, 770 latency samples with avg 21.8 ms, p95 31.7 ms, max 36.5 ms. Security/guard checks: multi-tile teleport rejected, chat rate guard allowed 3/8, `<script>` escaped. Peak telemetry: `activeSockets=20`, `activePlayers=24`, `droppedMoveFrames=+10`, `droppedChatFrames=+5`; owner delete returned `204` with `CLOSED` broadcast. Post-cleanup: 12 `stress_%` users deleted (0 remain), Redis `room:*:players` empty, `activeSockets=0`, `totalUsers=5`; temporary `frontend/stress-test.mjs` deleted. Frontend lint/build passed (56 modules). Workspace is not a Git repository, so no commit or push was possible.
- **2026-12-13** - Repository documentation prep: added the root `README.md` for PixSpot with architecture diagram, stack, local setup, feature inventory, security notes, API/STOMP surface, production summary, and texture-pack credits for all six archives (Cozy Interior full/demo, Imersa, Rubber Studio, SOMETHING, antarcticbees). Added a root `.gitignore` covering `node_modules`, Vite `dist`, Maven `target`, `.env`/local secrets, logs, temp files, and editor/OS metadata. Verified local Postgres credentials are dev-only defaults and no production secrets or private keys were added. Git initialization and push remain pending.
- **2026-12-13** - Git publication: initialized `main`, staged 778 files (1.51 MB), verified ignored `node_modules`, `target`, `dist`, and `.env` paths, and created initial commit `ca0718b` (`Initial commit: PixSpot multiplayer virtual office`). The first push was rejected by GitHub email privacy protection; amended the commit author/committer to `221253314+0x-NaN@users.noreply.github.com` and pushed successfully. `origin` is `https://github.com/0x-NaN/PixSpot.git`; `main` tracks `origin/main`.
- **2026-12-13** - Deployment doc clarification: updated `DEPLOYMENT.md` to note that `rooms.lighting_zone` and `rooms.lights_on_until` remain required by the current `Room` entity/schema validation even though the V1 UI no longer exposes shared room lighting. The lighting API is retained for schema/API compatibility.
- **2026-12-13** - Deployment artifacts prepared for Netlify + Render + Neon + Upstash: added `gamesaas/Dockerfile` (Maven/Temurin 21 multi-stage build), `gamesaas/.dockerignore`, root `render.yaml` (Docker web service, free plan, `/api/health`), root `netlify.toml` (frontend base, `npm run build`, `dist`, SPA fallback, Node 22), and `db/schema.sql` generated from the local PostgreSQL schema. Verified `docker build -t pixspot-api:test gamesaas` succeeds and applied `db/schema.sql` to a temporary database with `ON_ERROR_STOP=1`; all five tables and constraints created, then dropped the scratch database. Updated `DEPLOYMENT.md` and the README production summary for the selected stack.

- **2026-12-13** - Live room sprite and desk customization pass: centralized furniture/decor keys in `frontend/src/room-items.ts`, added procedural pixel-art fallbacks for every missing texture (`wardrobe`, `mini_fridge`, `guitar_stand`, `standing_desk`, `coffee_machine`, `server_rack`, `persian_rug`, `floor_lamp`, `beanbag`, `vinyl_turntable`, `cat_bed`, `string_lights`, `server_mat`, `pixel_trophy`, `retro_handheld`), and removed the 5-letter text fallbacks from `RoomCanvas`. Added live sprite thumbnails in the editor and table picker, made `beanbag` a seat in both frontend/backend with seat-specific avatar offsets, and replaced the old 3x3 desk-decor modal with an assigned-desk `Customize desk` prompt/click flow, accessory toggles, live desk preview, and themed nameplates persisted through `PUT /api/rooms/{id}/desks/{x}/{y}` while preserving `desk:<username>` metadata. `retro_handheld` was added as a tabletop item. Verified `npm run lint`, `npm run build`, `mvn test`, a 26-item sprite audit with 0 missing assets/sizes, and an API smoke that persisted `desk:<user>|table:desk_lamp,retro_handheld|plate:violet`.
- **2026-12-13** - Desk customization browser smoke: launched the local backend and Vite, created a temporary owner with an assigned desk and adjacent beanbag, and drove the app in headless Edge via `playwright-core`. Verified the room connection, `E Sit` -> `E Stand` -> `E Sit` beanbag toggle, the nearby `Customize desk` prompt, five accessory thumbnails, a non-blank 80x80 live desk preview (1,323 opaque pixels), saving `retro_handheld` with a `violet` nameplate, and API persistence of `desk:<user>|table:retro_handheld|plate:violet` with no page or console errors. Screenshots captured for the modal and live room; temporary room and five smoke-test users were removed.
