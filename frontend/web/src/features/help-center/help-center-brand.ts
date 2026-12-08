/** Same default as the knowledge service (`HelpCenterSettingsService.DEFAULT_PRIMARY_COLOR`). */
export const DEFAULT_HELP_CENTER_COLOR = "#0f172a";

export const HELP_CENTER_COLOR_PRESETS = [
  "#0f172a",
  "#1e3a8a",
  "#2563eb",
  "#0f766e",
  "#15803d",
  "#7c3aed",
  "#be185d",
  "#dc2626",
  "#ea580c",
  "#ca8a04",
];

const HEX_COLOR = /^#[0-9a-f]{6}$/i;

/** The stored color, or the default when it is missing or malformed. */
export function brandColor(color?: string | null): string {
  return color && HEX_COLOR.test(color) ? color : DEFAULT_HELP_CENTER_COLOR;
}

/** Black on light colors, white on dark ones (WCAG relative luminance). */
export function isLightColor(hex: string): boolean {
  const channel = (offset: number) => {
    const value = parseInt(hex.slice(offset, offset + 2), 16) / 255;
    return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  };
  const luminance = 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5);
  // Above this, black text has more contrast than white text.
  return luminance > 0.179;
}
