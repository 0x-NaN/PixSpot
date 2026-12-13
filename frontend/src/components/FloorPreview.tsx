import { useEffect, useRef } from "react";
import type { TileItem } from "../types";

interface Props {
  tiles: TileItem[];
  gridWidth?: number;
  gridHeight?: number;
  label?: string;
  description?: string;
}

const SPAWN_X = 2;
const SPAWN_Y = 2;

export function FloorPreview({
  tiles,
  gridWidth = 24,
  gridHeight = 16,
  label = "Blank Floor",
  description,
}: Props) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const tilePx = gridWidth >= 32 ? 12 : 15;

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;

    ctx.clearRect(0, 0, canvas.width, canvas.height);

    // Subtle floor grid
    ctx.strokeStyle = "#1e2433";
    ctx.lineWidth = 1;
    for (let gx = 0; gx <= gridWidth; gx++) {
      ctx.beginPath();
      ctx.moveTo(gx * tilePx, 0);
      ctx.lineTo(gx * tilePx, canvas.height);
      ctx.stroke();
    }
    for (let gy = 0; gy <= gridHeight; gy++) {
      ctx.beginPath();
      ctx.moveTo(0, gy * tilePx);
      ctx.lineTo(canvas.width, gy * tilePx);
      ctx.stroke();
    }

    for (const tile of tiles) {
      const tx = tile.x * tilePx + 1.5;
      const ty = tile.y * tilePx + 1.5;
      const size = tilePx - 3;

      if (tile.type === "WALL") {
        ctx.fillStyle = "#52525b";
        ctx.fillRect(tx, ty, size, size);
      } else if (tile.type === "DESK" || tile.type === "FURNITURE") {
        ctx.fillStyle = "#92400e";
        ctx.fillRect(tx, ty + 2, size, size - 4);
      } else if (tile.type === "ARCADE") {
        ctx.fillStyle = "#d97706";
        ctx.fillRect(tx, ty, size, size);
      } else if (tile.type === "FOCUS") {
        ctx.fillStyle = "#182230";
        ctx.strokeStyle = "#38bdf8";
        ctx.lineWidth = 1;
        ctx.fillRect(tx, ty, size, size);
        ctx.strokeRect(tx, ty, size, size);
      } else if (tile.type === "DECOR") {
        ctx.strokeStyle = "#10b981";
        ctx.lineWidth = 1;
        ctx.strokeRect(tx + 2, ty + 2, size - 4, size - 4);
      }
    }

    // Spawn marker (2, 2)
    const sx = SPAWN_X * tilePx + tilePx / 2;
    const sy = SPAWN_Y * tilePx + tilePx / 2;
    ctx.fillStyle = "#38bdf8";
    ctx.beginPath();
    ctx.arc(sx, sy, tilePx * 0.28, 0, Math.PI * 2);
    ctx.fill();
  }, [tiles, gridWidth, gridHeight, tilePx]);

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: "0.5rem" }}>
      <div className="row" style={{ justifyContent: "space-between" }}>
        <h3>Layout Preview</h3>
        <span className="muted" style={{ fontSize: "0.78rem" }}>
          {label} • {gridWidth}×{gridHeight} ({tiles.length} tiles)
        </span>
      </div>

      <canvas
        ref={canvasRef}
        width={gridWidth * tilePx}
        height={gridHeight * tilePx}
        style={{ width: "100%", height: "auto" }}
      />

      {description && (
        <p className="muted" style={{ fontSize: "0.78rem" }}>
          {description}
        </p>
      )}

      <div
        className="row"
        style={{ fontSize: "0.72rem", color: "#94a3b8", gap: "0.65rem" }}
      >
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 9, height: 9, background: "#52525b", display: "inline-block", borderRadius: 2 }} />
          Wall
        </span>
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 9, height: 9, background: "#92400e", display: "inline-block", borderRadius: 2 }} />
          Desk / Furniture
        </span>
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 9, height: 9, background: "#d97706", display: "inline-block", borderRadius: 2 }} />
          Arcade
        </span>
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 9, height: 9, background: "#182230", border: "1px solid #38bdf8", display: "inline-block", borderRadius: 2 }} />
          Focus Pod
        </span>
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 9, height: 9, border: "1px solid #10b981", display: "inline-block", borderRadius: 2 }} />
          Decor
        </span>
        <span className="row" style={{ gap: "0.25rem" }}>
          <span style={{ width: 8, height: 8, background: "#38bdf8", display: "inline-block", borderRadius: "50%" }} />
          Spawn
        </span>
      </div>
    </div>
  );
}
