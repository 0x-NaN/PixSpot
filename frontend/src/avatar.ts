export const avatarColors = ["blue", "mint", "rose", "amber", "violet"] as const;
export const avatarAccessories = ["none", "glasses", "headphones"] as const;
const defaultStyle = "blue-none";

export function avatarUrl(style?: string | null) {
  const key = /^(blue|mint|rose|amber|violet)-(none|glasses|headphones)$/.test(style ?? "")
    ? style : defaultStyle;
  return `${import.meta.env.BASE_URL}avatars/${key}.webp`;
}
