import { useState, type FormEvent } from "react";
import { apiRequest } from "../api";
import { avatarAccessories, avatarColors, avatarUrl } from "../avatar";
import type { UserResponse } from "../types";
import "./character-creator.css";

export function CharacterCreator({ token, username, onSave, onLogout }: {
  token: string;
  username: string;
  onSave: (user: UserResponse) => void;
  onLogout: () => void;
}) {
  const [color, setColor] = useState<(typeof avatarColors)[number]>("blue");
  const [accessory, setAccessory] = useState<(typeof avatarAccessories)[number]>("none");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const style = `${color}-${accessory}`;

  async function save(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError("");
    try {
      onSave(await apiRequest<UserResponse>("/users/me/avatar", { method: "PUT", token, body: { style } }));
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Could not save your character.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="card character-creator" onSubmit={save}>
      <header><h1>Create your character</h1><p className="muted">Welcome, {username}. Pick an outfit color and an accessory for your room avatar.</p></header>
      <div className="character-editor">
        <figure className="character-preview">
          <img src={avatarUrl(style)} width="128" height="128" alt={`Character with a ${color} outfit${accessory === "none" ? "" : ` and ${accessory}`}`} />
          <figcaption>{username}</figcaption>
        </figure>
        <div className="character-options">
          <fieldset disabled={saving}><legend>Outfit color</legend><div className="row">
            {avatarColors.map(value => <label className="character-choice" key={value}>
              <input type="radio" name="outfit" value={value} checked={color === value} onChange={() => setColor(value)} />{value}
            </label>)}
          </div></fieldset>
          <fieldset disabled={saving}><legend>Accessory</legend><div className="row">
            {avatarAccessories.map(value => <label className="character-choice" key={value}>
              <input type="radio" name="accessory" value={value} checked={accessory === value} onChange={() => setAccessory(value)} />{value}
            </label>)}
          </div></fieldset>
        </div>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="row"><button type="submit" disabled={saving}>{saving ? "Saving…" : "Save and enter lobby"}</button>
        <button type="button" className="secondary" disabled={saving} onClick={onLogout}>Sign out</button></div>
      <small className="muted">Office Pixel Art by <a href="https://imersastudios.itch.io/office-pixel-art">Imersa Studios</a></small>
    </form>
  );
}
