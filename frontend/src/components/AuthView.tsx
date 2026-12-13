import { useState, type FormEvent } from "react";
import { apiRequest } from "../api";
import type {
  AuthResponse,
  GuestAuthResponse,
  RoomResponse,
  UserResponse,
} from "../types";

interface Props {
  onAuthenticated: (
    token: string,
    user: UserResponse,
    initialRoom?: RoomResponse
  ) => void;
}

export function AuthView({ onAuthenticated }: Props) {
  const [isRegister, setIsRegister] = useState(false);
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [loadingGuest, setLoadingGuest] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      if (isRegister) {
        await apiRequest<UserResponse>("/auth/register", {
          method: "POST",
          body: { username, password },
        });
      }
      const auth = await apiRequest<AuthResponse>("/auth/login", {
        method: "POST",
        body: { username, password },
      });
      onAuthenticated(auth.token, auth.user);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Authentication failed");
    }
  }

  async function handleGuestDemo() {
    setError(null);
    setLoadingGuest(true);
    try {
      const guest = await apiRequest<GuestAuthResponse>("/auth/guest", {
        method: "POST",
      });
      onAuthenticated(guest.token, guest.user, guest.demoRoom);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Guest demo unavailable");
    } finally {
      setLoadingGuest(false);
    }
  }

  return (
    <form className="card" onSubmit={handleSubmit}>
      <h2>{isRegister ? "Create Account" : "Sign In"}</h2>
      <input
        placeholder="Username (3-20 chars)"
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        required
      />
      <input
        type="password"
        placeholder="Password (min 8 chars)"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        required
      />
      {error && <p className="error">{error}</p>}
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div className="row">
          <button type="submit">{isRegister ? "Register & Enter" : "Login"}</button>
          <button
            type="button"
            className="secondary"
            onClick={() => setIsRegister(!isRegister)}
          >
            {isRegister ? "Have an account? Login" : "Need an account? Register"}
          </button>
        </div>
        <button
          type="button"
          className="live-btn"
          disabled={loadingGuest}
          onClick={handleGuestDemo}
        >
          {loadingGuest ? "Entering..." : "Try Live Demo as Guest"}
        </button>
      </div>
    </form>
  );
}
