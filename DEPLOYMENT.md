# Production configuration

Set `SPRING_PROFILES_ACTIVE=prod` on the backend. The production profile validates the existing PostgreSQL schema and disables SQL logging. Apply schema migrations before starting it; Hibernate will not create or update production tables.

For the character creator, run `ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_style varchar(24);` on an existing production schema before rollout.

The current `Room` entity still maps the room-lighting columns, so a validating production schema needs them even though the V1 UI renders day/night windows from the browser clock. Run:

```sql
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS lighting_zone varchar(80);
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS lights_on_until timestamptz;
```

The lighting API remains for schema/API compatibility; the first-edition UI does not expose a shared light switch.

| Backend variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC URL; use your provider's TLS settings |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Database credentials |
| `APP_REDIS_URI` | `rediss://username:password@host:port` for managed TLS Redis (URL-encode credentials) |
| `APP_JWT_SECRET` | Base64-encoded cryptographically random key, at least 32 decoded bytes |
| `APP_OPS_KEY` | Separate cryptographically random key, at least 32 bytes |
| `APP_ALLOWED_ORIGINS` | Comma-separated exact frontend origins, e.g. `https://office.example.com`; no paths or wildcards |
| `PORT` | Optional backend HTTP listener port (default `8080`) |

Generate each secret independently, for example with `openssl rand -base64 32`. Store secrets in the host's secret manager. Rotate any previously deployed JWT secret from source control; rotation invalidates existing sessions. Without `APP_JWT_SECRET` locally, the server generates a fresh key on startup. Without `APP_OPS_KEY` locally, `/api/telemetry` returns `404`.

Set `VITE_API_URL=https://api.example.com` and `VITE_WS_URL=wss://api.example.com/ws` **before** building the frontend. `/api` is appended to the API URL if needed. The local defaults are `http://localhost:8080/api` and `ws://localhost:8080/ws`. To test from another device, explicitly configure both frontend URLs and add that frontend origin to `APP_ALLOWED_ORIGINS`.

For an existing demo room, replace only `rooms.layout_json` for `code = 'DEMO01'` with `gamesaas/src/main/resources/demo-layout.json`, preserving the room ID. Restart the backend to clear its in-memory collision cache. Fresh demo rooms use this file automatically.
