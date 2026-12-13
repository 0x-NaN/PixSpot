import type { TileItem } from "./types";
import { NAMEPLATE_THEMES, type NameplateTheme } from "./room-items";

export const TABLE_ITEMS = ["desk_lamp", "candle", "matcha_latte", "bonsai_pot", "retro_handheld"] as const;
export type TableItemKey = typeof TABLE_ITEMS[number];

const tableItemSet = new Set<string>(TABLE_ITEMS);
const tableItemOrder = new Map<string, number>(TABLE_ITEMS.map((item, index) => [item, index]));
const nameplateSet = new Set<string>(NAMEPLATE_THEMES);

function metaSegments(meta?: string | null) {
  return (meta ?? "").split("|").map(segment => segment.trim()).filter(Boolean);
}

function tableSegment(meta?: string | null) {
  return metaSegments(meta).find(segment => /^table(?::|$)/i.test(segment)) ?? null;
}

export function assignedDeskUser(meta?: string | null) {
  for (const segment of metaSegments(meta)) {
    const match = /^desk:(.+)$/i.exec(segment);
    if (match) return match[1].trim();
  }
  return null;
}

export function nameplateTheme(meta?: string | null): NameplateTheme {
  for (const segment of metaSegments(meta)) {
    const match = /^plate:(.+)$/i.exec(segment);
    const theme = match?.[1]?.trim().toLowerCase();
    if (theme && nameplateSet.has(theme)) return theme as NameplateTheme;
  }
  return "none";
}

export function isTable(tile: TileItem) {
  return tile.type === "DESK" && tableSegment(tile.meta) !== null;
}

export function tableItems(tile: TileItem): TableItemKey[] {
  const segment = tableSegment(tile.meta);
  if (!segment) return [];
  const raw = segment.startsWith("table:") ? segment.slice(6) : "";
  const items = raw.split(",")
    .map(item => item.trim().toLowerCase())
    .filter((item): item is TableItemKey => tableItemSet.has(item));
  return [...new Set(items)].sort((a, b) => (tableItemOrder.get(a) ?? 0) - (tableItemOrder.get(b) ?? 0));
}

export function cleanTableItems(items: readonly string[]) {
  return [...new Set(items.map(item => item.trim().toLowerCase()))]
    .filter((item): item is TableItemKey => tableItemSet.has(item))
    .sort((a, b) => (tableItemOrder.get(a) ?? 0) - (tableItemOrder.get(b) ?? 0));
}

export function tableMeta(items: readonly string[]) {
  const clean = cleanTableItems(items);
  return clean.length > 0 ? `table:${clean.join(",")}` : "table";
}

export function composeDeskMeta(meta: string | null | undefined, items: readonly string[], theme: string) {
  const assigned = assignedDeskUser(meta);
  const parts: string[] = [];
  if (assigned) parts.push(`desk:${assigned}`);
  const clean = cleanTableItems(items);
  if (clean.length > 0) parts.push(`table:${clean.join(",")}`);
  const normalizedTheme = theme.trim().toLowerCase();
  if (normalizedTheme !== "none" && nameplateSet.has(normalizedTheme)) parts.push(`plate:${normalizedTheme}`);
  return parts.join("|");
}
