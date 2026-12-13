import { useEffect, useState } from "react";
import { apiRequest } from "./api";
import { AuthView } from "./components/AuthView";
import { CharacterCreator } from "./components/CharacterCreator";
import { LobbyView } from "./components/LobbyView";
import { OpsView } from "./components/OpsView";
import { RoomCanvas } from "./components/RoomCanvas";
import type { RoomResponse, UserResponse } from "./types";

export default function App() {
  const isOpsRoute = window.location.pathname === "/ops";
  const [token, setToken] = useState<string | null>(() =>
    localStorage.getItem("jwt")
  );
  const [user, setUser] = useState<UserResponse | null>(null);
  const [activeRoom, setActiveRoom] = useState<RoomResponse | null>(null);

  useEffect(() => {
    if (isOpsRoute || !token || user) return;
    apiRequest<UserResponse>("/users/me", { token })
      .then(setUser)
      .catch(() => handleLogout());
  }, [isOpsRoute, token, user]);

  function handleAuthenticated(
    newToken: string,
    authedUser: UserResponse,
    initialRoom?: RoomResponse
  ) {
    localStorage.setItem("jwt", newToken);
    setToken(newToken);
    setUser(authedUser);
    if (initialRoom) {
      setActiveRoom(initialRoom);
    }
  }

  function handleLogout() {
    localStorage.removeItem("jwt");
    setToken(null);
    setUser(null);
    setActiveRoom(null);
  }

  if (isOpsRoute) {
    return (
      <div className="container">
        <OpsView />
      </div>
    );
  }

  return (
    <div className="container">
      {!token || !user ? (
        <AuthView onAuthenticated={handleAuthenticated} />
      ) : user.role !== "GUEST" && !user.avatarStyle ? (
        <CharacterCreator key={user.id} username={user.username} token={token} onSave={setUser} onLogout={handleLogout} />
      ) : activeRoom ? (
        <RoomCanvas
          token={token}
          room={activeRoom}
          user={user}
          onLeave={() => {
            if (user.role === "GUEST") {
              handleLogout();
            } else {
              setActiveRoom(null);
            }
          }}
        />
      ) : (
        <LobbyView
          token={token}
          user={user}
          onEnterRoom={setActiveRoom}
          onLogout={handleLogout}
        />
      )}
    </div>
  );
}
