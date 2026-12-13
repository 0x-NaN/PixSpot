import type { TileItem } from "./types";

const solidDecor = new Set(["bonsai_pot", "monstera_plant", "candle", "desk_lamp", "floor_lamp"]);
const seatProps = new Set(["office_chair", "sofa_2seat", "beanbag"]);
const seatFrames: Record<string, { y: number; height: number }> = {
  office_chair: { y: 5, height: 27 },
  sofa_2seat: { y: 5, height: 27 },
  beanbag: { y: 9, height: 23 },
};
const propKey = (tile: TileItem) => tile.meta?.trim().toLowerCase() ?? "";
export const isSeat = (tile: TileItem) => tile.type === "FURNITURE" && seatProps.has(propKey(tile));
export const isSolidTile = (tile: TileItem) => tile.type === "WALL" || tile.type === "DESK" || tile.type === "FURNITURE" ||
  (tile.type === "DECOR" && solidDecor.has(propKey(tile)));

export function seatAvatarFrame(tile: TileItem, tileSize: number) {
  const frame = seatFrames[propKey(tile)] ?? { y: 5, height: 27 };
  const scale = tileSize / 32;
  return {
    y: Math.round(frame.y * scale),
    height: Math.round(frame.height * scale),
  };
}

export function drawSpecialProp(
  ctx: CanvasRenderingContext2D,
  tile: TileItem,
  size: number,
  daylight: boolean,
) {
  const x = tile.x * size, y = tile.y * size;
  if (tile.type === "WALL" && tile.meta === "window") {
    ctx.fillStyle = "#564438";
    ctx.fillRect(x, y, size, size);
    ctx.fillStyle = daylight ? "#87cdef" : "#243b72";
    ctx.fillRect(x + 3, y + 3, size - 6, size - 6);
    ctx.fillStyle = daylight ? "#ffdc78" : "#fff4c4";
    ctx.fillRect(x + 19, y + 6, 6, 6);
    if (!daylight) {
      ctx.fillRect(x + 7, y + 8, 2, 2);
      ctx.fillRect(x + 11, y + 15, 2, 2);
    }
    ctx.fillStyle = daylight ? "#59ac7e" : "#394f62";
    ctx.fillRect(x + 3, y + size - 10, size - 6, 7);
    ctx.fillStyle = "#725b47";
    ctx.fillRect(x + size / 2 - 1, y + 3, 2, size - 6);
    ctx.fillRect(x + 3, y + size / 2, size - 6, 2);
    return true;
  }
  return false;
}
