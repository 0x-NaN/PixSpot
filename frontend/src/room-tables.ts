import type { TileItem } from "./types";

export const TABLE_ITEMS = ["desk_lamp", "candle", "matcha_latte", "bonsai_pot"] as const;
export type TableItemKey = typeof TABLE_ITEMS[number];

const tableItemSet = new Set<string>(TABLE_ITEMS);
const tableItemOrder = new Map<string, number>(TABLE_ITEMS.map((item, index) => [item, index]));

function propKey(tile: TileItem) {
  return tile.meta?.trim().toLowerCase() ?? "";
}

export function isTable(tile: TileItem) {
  const key = propKey(tile);
  return tile.type === "DESK" && (key === "table" || key.startsWith("table:"));
}

export function tableItems(tile: TileItem): TableItemKey[] {
  if (!isTable(tile)) return [];
  const raw = propKey(tile).startsWith("table:") ? propKey(tile).slice(6) : "";
  const items = raw.split(",")
    .map(item => item.trim())
    .filter((item): item is TableItemKey => tableItemSet.has(item));
  return [...new Set(items)].sort((a, b) => (tableItemOrder.get(a) ?? 0) - (tableItemOrder.get(b) ?? 0));
}

export function tableMeta(items: readonly string[]) {
  const clean = [...new Set(items)]
    .filter(item => tableItemSet.has(item))
    .sort((a, b) => (tableItemOrder.get(a) ?? 0) - (tableItemOrder.get(b) ?? 0));
  return clean.length > 0 ? `table:${clean.join(",")}` : "table";
}
