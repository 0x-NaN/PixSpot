import { useEffect, useId, useRef, useState } from "react";
import type { TileItem } from "../types";
import { DESK_ACCESSORY_ITEMS, NAMEPLATE_THEMES, itemLabel } from "../room-items";
import { composeDeskMeta, nameplateTheme, tableItems } from "../room-tables";
import { drawDeskNameplate, drawRoomTexture } from "../room-textures";
import { SpritePreview } from "./SpritePreview";
import "./desk-customizer.css";

function DeskPreview({ desk, items, theme }: { desk: TileItem; items: string[]; theme: string }) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const tileSize = 32;
  const pixelSize = 80;

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;
    const start = performance.now();
    let frame = 0;

    const render = (now: number) => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      const tile: TileItem = {
        x: 1,
        y: 1,
        type: "DESK",
        meta: composeDeskMeta(desk.meta, items, theme),
      };
      drawRoomTexture(ctx, tile, tileSize, now - start);
      drawDeskNameplate(ctx, tile, tileSize);
      frame = requestAnimationFrame(render);
    };

    frame = requestAnimationFrame(render);
    return () => cancelAnimationFrame(frame);
  }, [desk.meta, items, theme]);

  return <canvas ref={canvasRef} width={pixelSize} height={pixelSize} className="desk-preview-canvas" />;
}

export function DeskCustomizer({ desk, onApply, onClose }: {
  desk: TileItem;
  onApply: (items: string[], theme: string) => Promise<void>;
  onClose: () => void;
}) {
  const title = useId();
  const themeId = useId();
  const dialogRef = useRef<HTMLDialogElement>(null);
  const [items, setItems] = useState<string[]>(() => tableItems(desk));
  const [theme, setTheme] = useState<string>(() => nameplateTheme(desk.meta));
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  function toggle(item: string) {
    setItems(current => current.includes(item)
      ? current.filter(entry => entry !== item)
      : [...current, item]);
  }

  async function save() {
    if (saving) return;
    setSaving(true);
    setMessage("");
    setError("");
    try {
      await onApply(items, theme);
      setMessage("Desk updated for everyone in the room.");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Could not update your desk.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <dialog ref={dialogRef} className="desk-customizer" aria-labelledby={title}
      onCancel={event => { event.preventDefault(); if (!saving) onClose(); }}>
      <header className="row desk-customizer-header">
        <div>
          <h2 id={title}>Customize desk</h2>
          <p className="muted">Pick accessories and a nameplate. Changes broadcast instantly.</p>
        </div>
        <button type="button" className="secondary" disabled={saving} onClick={onClose}>Close</button>
      </header>

      <div className="desk-preview">
        <DeskPreview desk={desk} items={items} theme={theme} />
      </div>

      <div className="desk-accessory-grid" role="group" aria-label="Desk accessories">
        {DESK_ACCESSORY_ITEMS.map(item => (
          <button
            key={item}
            type="button"
            className="desk-accessory"
            aria-pressed={items.includes(item)}
            disabled={saving}
            onClick={() => toggle(item)}
          >
            <SpritePreview item={item} size={34} />
            <span>{itemLabel(item)}</span>
          </button>
        ))}
      </div>

      <div className="row desk-nameplate-row">
        <label htmlFor={themeId}>Nameplate</label>
        <select id={themeId} value={theme} disabled={saving} onChange={event => setTheme(event.target.value)}>
          {NAMEPLATE_THEMES.map(entry => (
            <option key={entry} value={entry}>{entry === "none" ? "No nameplate" : itemLabel(entry)}</option>
          ))}
        </select>
      </div>

      <div className="row desk-customizer-actions">
        <button type="button" disabled={saving} onClick={() => void save()}>
          {saving ? "Saving..." : "Save & Broadcast"}
        </button>
        {message && <span role="status">{message}</span>}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
    </dialog>
  );
}
