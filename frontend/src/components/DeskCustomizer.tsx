import { useEffect, useId, useRef, useState, type KeyboardEvent } from "react";
import type { TileItem } from "../types";
import "./desk-customizer.css";

const directions: Record<string, [number, number]> = {
  w: [0, -1], arrowup: [0, -1], s: [0, 1], arrowdown: [0, 1],
  a: [-1, 0], arrowleft: [-1, 0], d: [1, 0], arrowright: [1, 0],
};

function label(value: string) {
  return value.replaceAll("_", " ");
}

export function DeskCustomizer({ desk, tiles, width, height, items, onApply, onClose }: {
  desk: TileItem;
  tiles: TileItem[];
  width: number;
  height: number;
  items: string[];
  onApply: (tile: Omit<TileItem, "type"> & { type: "DECOR" | "ERASE" }) => Promise<void>;
  onClose: () => void;
}) {
  const title = useId();
  const dialogRef = useRef<HTMLDialogElement>(null);
  const cells = Array.from({ length: 9 }, (_, i) => {
    const x = desk.x + i % 3 - 1;
    const y = desk.y + Math.floor(i / 3) - 1;
    const tile = tiles.find(t => t.x === x && t.y === y);
    const available = x >= 0 && y >= 0 && x < width && y < height && (!tile || tile.type === "DECOR");
    return { x, y, tile, available };
  });
  const [cursor, setCursor] = useState(() => [7, 3, 5, 1, 6, 8, 0, 2].find(i => cells[i].available) ?? 4);
  const [item, setItem] = useState(items[0]);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const cell = cells[cursor];

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    dialog?.querySelector<HTMLButtonElement>('[data-cell][tabindex="0"]')?.focus();
    return () => dialog?.close();
  }, []);

  function move(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key === "Enter") {
      event.preventDefault();
      if (!event.repeat) void apply();
      return;
    }
    const direction = directions[event.key.toLowerCase()];
    if (!direction || event.altKey || event.ctrlKey || event.metaKey) return;
    event.preventDefault();
    const x = cursor % 3 + direction[0];
    const y = Math.floor(cursor / 3) + direction[1];
    if (!saving && x >= 0 && x < 3 && y >= 0 && y < 3) {
      const index = y * 3 + x;
      setCursor(index);
      event.currentTarget.querySelector<HTMLButtonElement>(`[data-cell="${index}"]`)?.focus();
    }
  }

  async function apply(erase = false) {
    if (saving || !cell.available) return;
    setSaving(true);
    setError("");
    setMessage("");
    try {
      await onApply({ x: cell.x, y: cell.y, type: erase ? "ERASE" : "DECOR", ...(erase ? {} : { meta: item }) });
      setMessage(erase ? "Tile cleared." : `Placed ${label(item)}.`);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Could not update this tile.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <dialog ref={dialogRef} className="desk-customizer" aria-labelledby={title}
      onCancel={event => { event.preventDefault(); if (!saving) onClose(); }}>
      <header className="row desk-customizer-header">
        <h2 id={title}>Your cubicle</h2>
        <button type="button" className="secondary" disabled={saving} onClick={onClose}>Done</button>
      </header>
      <p className="muted">Click a tile or use WASD or the arrow keys. Press Enter on the tile to place your selected item.</p>
      <div className="desk-closeup" role="group" aria-label="Tiles around your desk" onKeyDown={move}>
        {cells.map(({ x, y, tile, available }, i) => {
          const text = i === 4 ? "Your desk" : tile ? label(tile.meta ?? tile.type.toLowerCase()) : available ? "Empty" : "Outside room";
          return <button type="button" key={`${x}:${y}`} data-cell={i} tabIndex={i === cursor ? 0 : -1}
            className={i === 4 ? "desk-center-cell" : "secondary"}
            aria-pressed={i === cursor} aria-label={`${text}, tile ${x}, ${y}${available ? "" : ", cannot decorate"}`}
            onClick={() => setCursor(i)}>{text}</button>;
        })}
      </div>
      <div className="row">
        <label htmlFor={`${title}-item`}>Decor</label>
        <select id={`${title}-item`} value={item} disabled={saving} onChange={event => setItem(event.target.value)}>
          {items.map(key => <option key={key} value={key}>{label(key)}</option>)}
        </select>
        <button type="button" disabled={saving || !cell.available} onClick={() => void apply()}>{saving ? "Saving…" : "Place item"}</button>
        <button type="button" className="secondary" disabled={saving || !cell.available || !cell.tile} onClick={() => void apply(true)}>Remove</button>
      </div>
      {message && <p role="status">{message}</p>}
      {error && <p className="error" role="alert">{error}</p>}
    </dialog>
  );
}
