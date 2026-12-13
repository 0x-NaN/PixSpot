import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../api";
import { FloorPreview } from "./FloorPreview";
import type { FloorTemplateResponse, RoomResponse, UserResponse } from "../types";

interface Props {
  token: string;
  user: UserResponse;
  onEnterRoom: (room: RoomResponse) => void;
  onLogout: () => void;
}

export function LobbyView({ token, user, onEnterRoom, onLogout }: Props) {
  const [rooms, setRooms] = useState<RoomResponse[]>([]);
  const [templates, setTemplates] = useState<FloorTemplateResponse[]>([]);
  const [selectedTemplate, setSelectedTemplate] = useState("STARTUP_HUB");
  const [selectedSize, setSelectedSize] = useState<"COZY" | "HALL">("COZY");
  const [roomName, setRoomName] = useState("");
  const [inviteCode, setInviteCode] = useState("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([
      apiRequest<RoomResponse[]>("/rooms/me", { token }),
      apiRequest<FloorTemplateResponse[]>("/rooms/templates", { token }),
    ]).then(([roomList, templateList]) => {
      if (!active) return;
      setRooms(roomList);
      setTemplates(templateList);
      setSelectedTemplate((selection) => templateList.some((t) => t.id === selection)
        ? selection : templateList[0]?.id ?? selection);
    }).catch((err) => {
      if (active) setError(err instanceof Error ? err.message : "Failed to load lobby data");
    });
    return () => { active = false; };
  }, [token]);

  async function handleCreate(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      const created = await apiRequest<RoomResponse>("/rooms", {
        method: "POST",
        body: { name: roomName, template: selectedTemplate, size: selectedSize },
        token,
      });
      setRoomName("");
      onEnterRoom(created);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not create room");
    }
  }

  async function handleJoin(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      const joined = await apiRequest<RoomResponse>("/rooms/join", {
        method: "POST",
        body: { code: inviteCode },
        token,
      });
      setInviteCode("");
      onEnterRoom(joined);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not join room");
    }
  }

  async function handleRecreate(source: RoomResponse) {
    const nextName = window.prompt(
      `Name for your recreated copy of "${source.name}":`,
      `${source.name} (Copy)`
    );
    if (!nextName || !nextName.trim()) return;

    setError(null);
    try {
      const cloned = await apiRequest<RoomResponse>(`/rooms/${source.id}/recreate`, {
        method: "POST",
        body: { name: nextName.trim() },
        token,
      });
      onEnterRoom(cloned);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not recreate room");
    }
  }

  async function handleRemoveOrLeave(room: RoomResponse) {
    const isHost = room.callerRole === "OWNER" || room.callerRole === "HOST";
    const confirmed = window.confirm(
      isHost
        ? `Permanently delete "${room.name}" for all members?`
        : `Leave "${room.name}" permanently? You will need the invite code to rejoin.`
    );
    if (!confirmed) return;

    setError(null);
    try {
      await apiRequest<void>(
        isHost ? `/rooms/${room.id}` : `/rooms/${room.id}/members/me`,
        { method: "DELETE", token }
      );
      setRooms((prev) => prev.filter((r) => r.id !== room.id));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Action failed");
    }
  }

  const activeTemplate = templates.find((t) => t.id === selectedTemplate);

  return (
    <>
      <div className="card">
        <div className="row" style={{ justifyContent: "space-between" }}>
          <div>
            <h2>Lobby</h2>
            <p className="muted">
              Logged in as <strong>{user.username}</strong> ({user.role})
            </p>
          </div>
          <button className="secondary" onClick={onLogout}>
            Logout
          </button>
        </div>
        {error && <p className="error">{error}</p>}
      </div>

      <div className="row" style={{ alignItems: "stretch", gap: "1rem" }}>
        <div
          style={{
            flex: 1,
            minWidth: "260px",
            display: "flex",
            flexDirection: "column",
            gap: "0.75rem",
          }}
        >
          <form className="card" style={{ flex: 1, justifyContent: "space-between" }} onSubmit={handleCreate}>
            <h3>Create Room</h3>
            <input
              placeholder="Room name"
              value={roomName}
              onChange={(e) => setRoomName(e.target.value)}
              style={{ flex: "none" }}
              required
            />
            <div className="tier-toggle">
              <button
                type="button"
                className={`tier-btn ${selectedSize === "COZY" ? "active" : ""}`}
                onClick={() => setSelectedSize("COZY")}
              >
                <strong style={{ fontSize: "0.82rem" }}>Cozy Room</strong>
                <span className="muted" style={{ fontSize: "0.72rem" }}>
                  24×16 • Up to 6
                </span>
              </button>
              <button
                type="button"
                className={`tier-btn ${selectedSize === "HALL" ? "active" : ""}`}
                onClick={() => setSelectedSize("HALL")}
              >
                <strong style={{ fontSize: "0.82rem" }}>Team Hall</strong>
                <span className="muted" style={{ fontSize: "0.72rem" }}>
                  32×22 • Up to 15
                </span>
              </button>
            </div>
            <select
              value={selectedTemplate}
              onChange={(e) => setSelectedTemplate(e.target.value)}
            >
              {templates.length === 0 ? (
                <option value="BLANK">Layout: Blank Floor</option>
              ) : (
                templates.map((t) => (
                  <option key={t.id} value={t.id}>
                    Layout: {t.label}
                  </option>
                ))
              )}
            </select>
            <button type="submit">Create</button>
          </form>

          <form className="card" style={{ flex: 1, justifyContent: "space-between" }} onSubmit={handleJoin}>
            <h3>Join Room</h3>
            <input
              placeholder="6-char invite code"
              value={inviteCode}
              onChange={(e) => setInviteCode(e.target.value)}
              style={{ flex: "none" }}
              required
            />
            <button type="submit">Join</button>
          </form>
        </div>

        <div className="card" style={{ flex: 1.15, minWidth: "280px", justifyContent: "space-between" }}>
          <FloorPreview
            tiles={activeTemplate?.tiles ?? []}
            gridWidth={selectedSize === "HALL" ? 32 : 24}
            gridHeight={selectedSize === "HALL" ? 22 : 16}
            label={activeTemplate?.label ?? "Blank Floor"}
            description={activeTemplate?.description}
          />
        </div>
      </div>

      <div className="card">
        <h3>My Rooms ({rooms.length})</h3>
        {rooms.length === 0 && (
          <p className="muted">No rooms yet. Create or join one above.</p>
        )}
        {rooms.map((room) => {
          const isHost = room.callerRole === "OWNER" || room.callerRole === "HOST";
          return (
            <div
              key={room.id}
              className="row"
              style={{
                justifyContent: "space-between",
                padding: "0.5rem 0",
                borderTop: "1px solid #2a2f3d",
              }}
            >
              <div>
                <strong>{room.name}</strong>{" "}
                <span className="muted">
                  {room.code ? `• Code: ${room.code} ` : ""}• {room.memberCount}/
                  {room.maxMembers} • {room.gridWidth}x{room.gridHeight}
                  {room.callerRole ? ` • ${room.callerRole}` : ""}
                </span>
              </div>
              <div className="row">
                <button onClick={() => onEnterRoom(room)}>Enter</button>
                <button
                  type="button"
                  className="secondary"
                  onClick={() => handleRecreate(room)}
                >
                  Recreate
                </button>
                <button
                  type="button"
                  className="secondary"
                  style={{ color: "#f87171" }}
                  onClick={() => handleRemoveOrLeave(room)}
                >
                  {isHost ? "Delete" : "Leave"}
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </>
  );
}
