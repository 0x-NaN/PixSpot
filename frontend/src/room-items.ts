export const FURNITURE_ITEMS = [
  "single_bed",
  "bookshelf",
  "wardrobe",
  "gaming_desk",
  "sofa_2seat",
  "mini_fridge",
  "guitar_stand",
  "standing_desk",
  "whiteboard",
  "coffee_machine",
  "server_rack",
  "office_chair",
] as const;

export const DECOR_ITEMS = [
  "persian_rug",
  "floor_lamp",
  "monstera_plant",
  "beanbag",
  "vinyl_turntable",
  "cat_bed",
  "string_lights",
  "server_mat",
  "matcha_latte",
  "bonsai_pot",
  "pixel_trophy",
  "retro_handheld",
  "desk_lamp",
  "candle",
] as const;

export const DESK_ACCESSORY_ITEMS = [
  "desk_lamp",
  "matcha_latte",
  "bonsai_pot",
  "retro_handheld",
  "candle",
] as const;

export const NAMEPLATE_THEMES = ["none", "amber", "mint", "violet", "rose"] as const;

export type FurnitureItem = typeof FURNITURE_ITEMS[number];
export type DecorItem = typeof DECOR_ITEMS[number];
export type DeskAccessoryItem = typeof DESK_ACCESSORY_ITEMS[number];
export type NameplateTheme = typeof NAMEPLATE_THEMES[number];

export function itemLabel(value: string) {
  return value.replaceAll("_", " ");
}
