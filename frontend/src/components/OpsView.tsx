import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../api";
import type { TelemetrySnapshot } from "../types";

const OPS_STORAGE_KEY = "gamesaas_ops_key";

export function OpsView() {
  const [opsKey, setOpsKey] = useState<string>(() =>
    sessionStorage.getItem(OPS_STORAGE_KEY) || ""
  );
  const [draftKey, setDraftKey] = useState("");
  const [stats, setStats] = useState<TelemetrySnapshot | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<string | null>(null);

  useEffect(() => {
    if (!opsKey) return;
    let active = true;

    const load = () => {
      apiRequest<TelemetrySnapshot>("/telemetry", {
        headers: { "X-Ops-Key": opsKey },
      })
        .then((data) => {
          if (!active) return;
          setStats(data);
          setError(null);
          setLastUpdated(new Date().toLocaleTimeString());
        })
        .catch((err) => {
          if (!active) return;
          setStats(null);
          setError(err instanceof Error ? err.message : "Telemetry unavailable");
        });
    };

    load();
    const timer = window.setInterval(load, 3000);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [opsKey]);

  function handleUnlock(e: FormEvent) {
    e.preventDefault();
    const clean = draftKey.trim();
    if (!clean) return;
    sessionStorage.setItem(OPS_STORAGE_KEY, clean);
    setOpsKey(clean);
    setDraftKey("");
  }

  function handleLock() {
    sessionStorage.removeItem(OPS_STORAGE_KEY);
    setOpsKey("");
    setStats(null);
    setError(null);
  }

  if (!opsKey) {
    return (
      <form className="card" style={{ maxWidth: 440, margin: "4rem auto" }} onSubmit={handleUnlock}>
        <div className="row" style={{ justifyContent: "space-between" }}>
          <h2>Ops Telemetry</h2>
          <span className="muted mono">/ops</span>
        </div>
        <p className="muted">Enter the deployment operator key (`APP_OPS_KEY`).</p>
        <input
          type="password"
          placeholder="X-Ops-Key"
          value={draftKey}
          onChange={(e) => setDraftKey(e.target.value)}
          required
        />
        <div className="row" style={{ justifyContent: "space-between" }}>
          <button type="submit">Unlock</button>
          <a href="/" className="muted" style={{ fontSize: "0.82rem" }}>
            Back to App
          </a>
        </div>
      </form>
    );
  }

  return (
    <>
      <div className="card">
        <div className="row" style={{ justifyContent: "space-between" }}>
          <div>
            <h2>Operator Telemetry</h2>
            <p className="muted mono" style={{ fontSize: "0.78rem" }}>
              {stats ? `${stats.environment} • ${stats.instanceId}` : "Connecting..."}
              {lastUpdated ? ` • polled ${lastUpdated}` : ""}
            </p>
          </div>
          <div className="row">
            <a href="/" style={{ color: "#e4e4e7", fontSize: "0.85rem", textDecoration: "none" }}>
              App
            </a>
            <button type="button" className="secondary" onClick={handleLock}>
              Lock
            </button>
          </div>
        </div>
        {error && <p className="error">{error}</p>}
      </div>

      {stats && (
        <>
          <div className="card">
            <h3>Socket & Rate-Limiter Pressure</h3>
            <div className="hud-panel">
              <div className="hud-stat">
                <span className="hud-stat-label">Active Sockets</span>
                <span className="hud-stat-value">{stats.activeSockets}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Redis Players</span>
                <span className="hud-stat-value">{stats.activePlayers}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Active Rooms</span>
                <span className="hud-stat-value">{stats.activeRooms}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Move Frames</span>
                <span className="hud-stat-value">{stats.totalMoveFrames}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Dropped Moves</span>
                <span className="hud-stat-value">{stats.droppedMoveFrames}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Chat Frames</span>
                <span className="hud-stat-value">{stats.totalChatFrames}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Dropped Chats</span>
                <span className="hud-stat-value">{stats.droppedChatFrames}</span>
              </div>
            </div>
          </div>

          <div className="card">
            <h3>Postgres & HikariCP</h3>
            <div className="hud-panel">
              <div className="hud-stat">
                <span className="hud-stat-label">Users</span>
                <span className="hud-stat-value">{stats.totalUsers}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Rooms</span>
                <span className="hud-stat-value">{stats.totalRooms}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Memberships</span>
                <span className="hud-stat-value">{stats.totalMemberships}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Hikari Active</span>
                <span className="hud-stat-value">{stats.hikariActive}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Hikari Idle</span>
                <span className="hud-stat-value">{stats.hikariIdle}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Threads Awaiting</span>
                <span className="hud-stat-value">{stats.hikariAwaiting}</span>
              </div>
            </div>
          </div>

          <div className="card">
            <h3>Redis & JVM Heap</h3>
            <div className="hud-panel">
              <div className="hud-stat">
                <span className="hud-stat-label">Redis Ping</span>
                <span className="hud-stat-value">{stats.redisPingMs} ms</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Redis Memory</span>
                <span className="hud-stat-value">{stats.redisUsedMemory}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">Redis Ops/sec</span>
                <span className="hud-stat-value">{stats.redisOpsPerSec}</span>
              </div>
              <div className="hud-stat">
                <span className="hud-stat-label">JVM Heap</span>
                <span className="hud-stat-value">
                  {stats.heapUsedMb} / {stats.heapMaxMb} MB
                </span>
              </div>
            </div>
          </div>
        </>
      )}
    </>
  );
}
