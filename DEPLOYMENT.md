# Production deployment

Recommended stack for PixSpot V1:

- **Neon** PostgreSQL
- **Upstash** Redis (TLS)
- **Render** Spring Boot API (Docker)
- **Netlify** Vite frontend

The backend runs with `SPRING_PROFILES_ACTIVE=prod`. The production profile validates the existing PostgreSQL schema and disables SQL logging. Apply the schema before starting it; Hibernate will not create or update production tables.

## 1. PostgreSQL on Neon

1. Create a Neon project and database.
2. Copy the pooled connection string.
3. Convert it to a JDBC URL for Spring:

```text
jdbc:postgresql://<host>/<database>?sslmode=require
```

4. Apply the full schema from `db/schema.sql`:

```bash
psql "$DATABASE_URL" -f db/schema.sql
```

You can also paste the contents of `db/schema.sql` into the Neon SQL editor. For an existing production database, apply only the additive changes:

```sql
ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_style varchar(24);
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS lighting_zone varchar(80);
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS lights_on_until timestamptz;
```

The current `Room` entity still maps the lighting columns, so a validating production schema needs them even though the V1 UI renders day/night windows from the browser clock. The lighting API remains for schema/API compatibility; the first-edition UI does not expose a shared light switch.

## 2. Redis on Upstash

1. Create an Upstash Redis database in the same region as the API.
2. Enable TLS.
3. Copy the `rediss://` connection string.

```text
rediss://default:<password>@<host>:<port>
```

URL-encode special characters in the password. The backend uses this value for Redisson presence and room state.

## 3. Backend on Render

The repo includes `render.yaml` and `gamesaas/Dockerfile`.

1. In Render, create a new **Blueprint** from the `0x-NaN/PixSpot` repository.
2. Render creates `pixspot-api` from the Dockerfile at `gamesaas/Dockerfile`.
3. Set the secret environment variables when prompted:

| Variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | Neon JDBC URL, including `sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | Neon role |
| `SPRING_DATASOURCE_PASSWORD` | Neon password |
| `APP_REDIS_URI` | Upstash `rediss://` URL |
| `APP_JWT_SECRET` | Independent Base64 key, at least 32 decoded bytes |
| `APP_OPS_KEY` | Independent random key, at least 32 bytes |
| `APP_ALLOWED_ORIGINS` | Netlify origin, for example `https://pixspot.netlify.app` |

Generate each secret independently in PowerShell:

```powershell
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)
```

Run that command once for `APP_JWT_SECRET` and again for `APP_OPS_KEY`; do not reuse the same value.

Render deploys on port `PORT`; `application.yaml` already maps `PORT` with an `8080` fallback. The health check is `GET /api/health`. Free services sleep after inactivity, so the first request after a quiet period may take longer.

If you create the service manually instead of using the Blueprint, choose **Docker**, set the Dockerfile path to `gamesaas/Dockerfile`, the build context to `gamesaas`, and add the same environment variables.

After Netlify assigns the final frontend URL, update `APP_ALLOWED_ORIGINS` to that exact origin and redeploy the backend. No wildcards or paths.

## 4. Frontend on Netlify

The repo includes `netlify.toml` with the `frontend` base directory, `npm run build`, `dist` publish directory, and an SPA fallback.

1. Import `0x-NaN/PixSpot` into Netlify.
2. Set these environment variables before the first build:

```text
VITE_API_URL=https://pixspot-api.onrender.com
VITE_WS_URL=wss://pixspot-api.onrender.com/ws
```

`/api` is appended to `VITE_API_URL` automatically when it is absent. Netlify builds the static site, so changing these values requires a redeploy.

3. Add the final Netlify origin to Render's `APP_ALLOWED_ORIGINS`.
4. Redeploy the backend so CORS and WebSocket origin checks use the new origin.

## 5. Post-deploy smoke test

Verify, in order:

1. `GET https://pixspot-api.onrender.com/api/health` returns `UP`.
2. The Netlify site loads and `Try Live Demo as Guest` enters the demo room.
3. Two browser tabs see each other move and can exchange proximity chat.
4. `/w <name>` whisper delivery works after re-login.
5. Browser console has no CORS or WebSocket errors.
6. `GET /api/telemetry` without `X-Ops-Key` returns `404`.
7. A room create/delete cycle returns `201`/`204` and broadcasts `CLOSED`.

For an existing demo room, replace only `rooms.layout_json` for `code = 'DEMO01'` with `gamesaas/src/main/resources/demo-layout.json`, preserving the room ID. Restart the backend to clear its in-memory collision cache. Fresh demo rooms use this file automatically.
