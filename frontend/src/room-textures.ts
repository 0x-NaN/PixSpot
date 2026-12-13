import type { TileItem } from "./types";
import { ROOM_PROP_SIZES } from "./room-prop-sizes";
import { isTable, tableItems } from "./room-tables";

const textures = new Map<string, HTMLImageElement>();
const floors = new WeakMap<CanvasRenderingContext2D, { pattern: CanvasPattern; size: number }>();
const animatedProps = new Set(["bonsai_pot", "monstera_plant", "candle"]);
const available = new Set([
  "floor", "wall", "desk", "gaming_desk", "office_chair", "bookshelf", "sofa_2seat",
  "whiteboard", "bonsai_pot", "monstera_plant", "matcha_latte", "single_bed",
  "candle", "desk_lamp", ...[...animatedProps].map(key => `${key}-animated`),
]);

function texture(key: string) {
  if (!available.has(key)) return;
  let image = textures.get(key);
  if (!image) {
    image = new Image();
    image.src = `${import.meta.env.BASE_URL}room-textures/${key}.webp`;
    textures.set(key, image);
  }
  if (image.complete && image.naturalWidth > 0) return image;
}

const tableItemLayout: Record<string, { x: number; y: number; scale: number }> = {
  desk_lamp: { x: .67, y: .73, scale: 1 },
  candle: { x: .27, y: .62, scale: .9 },
  matcha_latte: { x: .52, y: .68, scale: .9 },
  bonsai_pot: { x: .38, y: .58, scale: .68 },
};

function drawTableItem(ctx: CanvasRenderingContext2D, tile: TileItem, key: string, tileSize: number,
  tableHeight: number, time: number) {
  const placement = tableItemLayout[key];
  if (!placement) return;
  const animated = time > 0 && animatedProps.has(key) ? texture(`${key}-animated`) : undefined;
  const image = animated ?? texture(key);
  if (!image) return;
  const frameWidth = image.naturalWidth / (animated ? 4 : 1);
  const bounds = ROOM_PROP_SIZES[key] ?? [frameWidth, image.naturalHeight];
  const ratio = Math.min(bounds[0] / (animated ? frameWidth - 2 : frameWidth), bounds[1] / image.naturalHeight) *
    tileSize / 32 * placement.scale;
  const width = Math.max(1, Math.round(frameWidth * ratio));
  const height = Math.max(1, Math.round(image.naturalHeight * ratio));
  const frame = animated ? Math.floor((time + tile.x * 83 + tile.y * 31) / (key === "candle" ? 190 : 360)) % 4 : 0;
  ctx.drawImage(image, frame * frameWidth, 0, frameWidth, image.naturalHeight,
    tile.x * tileSize + Math.round(tileSize * placement.x) - width / 2,
    (tile.y + 1) * tileSize - Math.round(tableHeight * placement.y) - height,
    width, height);
}

export function drawRoomFloor(ctx: CanvasRenderingContext2D, tileSize: number) {
  const floor = texture("floor");
  if (!floor) return false;
  let cached = floors.get(ctx);
  if (cached?.size !== tileSize) {
    const pattern = ctx.createPattern(floor, "repeat");
    if (!pattern) return false;
    pattern.setTransform(new DOMMatrix().scale(tileSize / floor.naturalWidth, tileSize / floor.naturalHeight));
    cached = { pattern, size: tileSize };
    floors.set(ctx, cached);
  }
  ctx.imageSmoothingEnabled = false;
  ctx.fillStyle = cached.pattern;
  ctx.fillRect(0, 0, ctx.canvas.width, ctx.canvas.height);
  return true;
}

export function drawRoomTexture(ctx: CanvasRenderingContext2D, tile: TileItem, tileSize: number, time = 0) {
  const table = isTable(tile);
  const key = tile.type === "WALL" ? "wall" : tile.type === "DESK" ? "desk" : tile.meta?.trim().toLowerCase();
  if (!key) return false;
  const animated = time > 0 && animatedProps.has(key) ? texture(`${key}-animated`) : undefined;
  const image = animated ?? texture(key);
  if (!image) return false;
  const size = tile.type === "WALL" ? tileSize : tile.type === "DECOR" ? tileSize * .75 : tileSize - 2;
  const frameWidth = image.naturalWidth / (animated ? 4 : 1);
  const bounds = ROOM_PROP_SIZES[key]?.map(value => value * tileSize / 32) ?? [size, size];
  const scale = Math.min(bounds[0] / (animated ? frameWidth - 2 : frameWidth), bounds[1] / image.naturalHeight);
  const width = Math.max(1, Math.round(frameWidth * scale));
  const height = Math.max(1, Math.round(image.naturalHeight * scale));
  ctx.imageSmoothingEnabled = false;
  const frame = animated ? Math.floor((time + tile.x * 83 + tile.y * 31) / (key === "candle" ? 190 : 360)) % 4 : 0;
  ctx.drawImage(image, frame * frameWidth, 0, frameWidth, image.naturalHeight,
    tile.x * tileSize + Math.round((tileSize - width) / 2),
    (tile.y + 1) * tileSize - height - (tile.type === "WALL" ? 0 : 1), width, height);
  if (table) {
    const items = tableItems(tile);
    for (const item of items) drawTableItem(ctx, tile, item, tileSize, height, time);
  }
  return true;
}
