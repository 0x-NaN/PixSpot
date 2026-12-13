import { useEffect, useState, type FormEvent } from "react";
import { apiRequest } from "../api";
import type {
  FriendEvent,
  FriendResponse,
  InventoryItemResponse,
} from "../types";

interface Props {
  token: string;
  currentRoomId?: number;
  currentCoords?: { x: number; y: number };
  events: FriendEvent[];
  onSendFriendChat: (toUsername: string, content: string) => void;
  onSendGift: (toUsername: string, itemKey: string, message: string) => void;
  onPlacedItem?: () => void;
}

const GOODIES = [
  { key: "matcha_latte", label: "Matcha Latte" },
  { key: "bonsai_pot", label: "Bonsai Pot" },
  { key: "pixel_trophy", label: "Pixel Trophy" },
  { key: "retro_handheld", label: "Retro Handheld" },
  { key: "desk_lamp", label: "Desk Lamp" },
];

function fetchDrawerData(token: string) {
  return Promise.all([
    apiRequest<FriendResponse[]>("/friends", { token }),
    apiRequest<InventoryItemResponse[]>("/inventory", { token }),
  ]);
}

export function FriendsDrawer({
  token,
  currentRoomId,
  currentCoords,
  events,
  onSendFriendChat,
  onSendGift,
  onPlacedItem,
}: Props) {
  const [friends, setFriends] = useState<FriendResponse[]>([]);
  const [inventory, setInventory] = useState<InventoryItemResponse[]>([]);
  const [addUsername, setAddUsername] = useState("");
  const [selectedFriend, setSelectedFriend] = useState<string>("");
  const [chatDraft, setChatDraft] = useState("");
  const [giftKey, setGiftKey] = useState(GOODIES[0].key);
  const [error, setError] = useState<string | null>(null);

  async function refresh() {
    try {
      const [fList, invList] = await fetchDrawerData(token);
      setFriends(fList);
      setInventory(invList);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load friends");
    }
  }

  useEffect(() => {
    let active = true;
    fetchDrawerData(token).then(([fList, invList]) => {
      if (!active) return;
      setFriends(fList);
      setInventory(invList);
    }).catch((err) => {
      if (active) setError(err instanceof Error ? err.message : "Failed to load friends");
    });
    return () => { active = false; };
  }, [token, events]);

  async function handleAddFriend(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await apiRequest("/friends/request", {
        method: "POST",
        body: { username: addUsername },
        token,
      });
      setAddUsername("");
      refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not send request");
    }
  }

  async function handleAccept(id: number) {
    setError(null);
    try {
      await apiRequest(`/friends/${id}/accept`, { method: "POST", token });
      refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not accept");
    }
  }

  async function handleRemove(id: number) {
    setError(null);
    try {
      await apiRequest(`/friends/${id}`, { method: "DELETE", token });
      refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not remove");
    }
  }

  async function handlePlace(itemId: number) {
    if (!currentRoomId || !currentCoords) return;
    setError(null);
    try {
      await apiRequest(`/inventory/${itemId}/place`, {
        method: "POST",
        body: { roomId: currentRoomId, x: currentCoords.x, y: currentCoords.y },
        token,
      });
      refresh();
      onPlacedItem?.();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not place item here");
    }
  }

  const accepted = friends.filter((f) => f.status === "ACCEPTED");
  const pending = friends.filter((f) => f.status === "PENDING");

  return (
    <div className="card" style={{ gap: "0.65rem" }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <strong>Friends & Goodies</strong>
        <span className="muted mono" style={{ fontSize: "0.75rem" }}>
          {accepted.length} friend(s) • {inventory.length} goodie(s)
        </span>
      </div>

      {error && <p className="error">{error}</p>}

      <form className="row" onSubmit={handleAddFriend}>
        <input
          placeholder="Add friend by username..."
          value={addUsername}
          onChange={(e) => setAddUsername(e.target.value)}
          required
        />
        <button type="submit">Add</button>
      </form>

      {pending.length > 0 && (
        <div style={{ fontSize: "0.8rem", display: "flex", flexDirection: "column", gap: "0.3rem" }}>
          <span className="muted">Pending Requests:</span>
          {pending.map((p) => (
            <div key={p.friendshipId} className="row" style={{ justifyContent: "space-between" }}>
              <span>
                {p.username} {p.incoming ? "(incoming)" : "(sent)"}
              </span>
              <div className="row">
                {p.incoming && (
                  <button
                    type="button"
                    style={{ padding: "0.2rem 0.5rem", fontSize: "0.75rem" }}
                    onClick={() => handleAccept(p.friendshipId)}
                  >
                    Accept
                  </button>
                )}
                <button
                  type="button"
                  className="secondary"
                  style={{ padding: "0.2rem 0.5rem", fontSize: "0.75rem" }}
                  onClick={() => handleRemove(p.friendshipId)}
                >
                  {p.incoming ? "Decline" : "Cancel"}
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {accepted.length > 0 && (
        <div style={{ display: "flex", flexDirection: "column", gap: "0.45rem" }}>
          <div className="row">
            {accepted.map((f) => (
              <button
                key={f.friendshipId}
                type="button"
                className={selectedFriend === f.username ? "" : "secondary"}
                style={{ padding: "0.25rem 0.55rem", fontSize: "0.76rem" }}
                onClick={() => setSelectedFriend(f.username)}
              >
                {f.username}
              </button>
            ))}
          </div>

          {selectedFriend && (
            <>
              <form
                className="row"
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!chatDraft.trim()) return;
                  onSendFriendChat(selectedFriend, chatDraft.trim());
                  setChatDraft("");
                }}
              >
                <input
                  placeholder={`Message ${selectedFriend} across rooms...`}
                  value={chatDraft}
                  onChange={(e) => setChatDraft(e.target.value)}
                />
                <button type="submit">Send</button>
              </form>

              <div className="row">
                <select value={giftKey} onChange={(e) => setGiftKey(e.target.value)}>
                  {GOODIES.map((g) => (
                    <option key={g.key} value={g.key}>
                      {g.label}
                    </option>
                  ))}
                </select>
                <button
                  type="button"
                  className="secondary"
                  onClick={() => onSendGift(selectedFriend, giftKey, "Enjoy!")}
                >
                  Send Gift
                </button>
              </div>
            </>
          )}
        </div>
      )}

      {events.length > 0 && (
        <div
          style={{
            maxHeight: 90,
            overflowY: "auto",
            background: "#090b0e",
            border: "1px solid rgba(255,255,255,0.08)",
            borderRadius: 6,
            padding: "0.45rem 0.6rem",
            fontSize: "0.78rem",
            display: "flex",
            flexDirection: "column",
            gap: "0.25rem",
          }}
        >
          {events.slice(-8).map((ev, idx) => (
            <div key={`${ev.timestamp}-${idx}`}>
              {ev.type === "GIFT_RECEIVED" ? (
                <span style={{ color: "#f59e0b" }}>
                  <strong>[Gift]</strong> {ev.fromUsername} → {ev.toUsername}:{" "}
                  <code>{ev.itemKey}</code>
                </span>
              ) : (
                <span>
                  <strong>
                    [{ev.fromUsername} → {ev.toUsername}]:
                  </strong>{" "}
                  {ev.content}
                </span>
              )}
            </div>
          ))}
        </div>
      )}

      {inventory.length > 0 && (
        <div style={{ fontSize: "0.78rem", display: "flex", flexDirection: "column", gap: "0.3rem" }}>
          <span className="muted">My Goodies:</span>
          {inventory.map((item) => (
            <div key={item.id} className="row" style={{ justifyContent: "space-between" }}>
              <span>
                <code>{item.itemKey}</code>{" "}
                <span className="muted">from {item.giftedByUsername}</span>
              </span>
              {currentRoomId && currentCoords && (
                <button
                  type="button"
                  className="secondary"
                  style={{ padding: "0.18rem 0.45rem", fontSize: "0.72rem" }}
                  onClick={() => handlePlace(item.id)}
                >
                  Place at ({currentCoords.x},{currentCoords.y})
                </button>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
