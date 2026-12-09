export function isSupportedTimeZone(timeZone: string | null | undefined): timeZone is string {
  if (!timeZone || /^[+-]/.test(timeZone)) return false;
  try {
    new Intl.DateTimeFormat("en", { timeZone });
    return true;
  } catch {
    return false;
  }
}

export function businessScheduleTimeZone(
  storedZone: unknown, preserveLegacyUtc: boolean, workspaceZone: string | null,
): string | null {
  const configured = typeof storedZone === "string" ? storedZone.trim() : "";
  return configured || (preserveLegacyUtc ? "UTC" : workspaceZone);
}

const DATE_ONLY = /^\d{4}-\d{2}-\d{2}$/;
const DEFAULT_TIMESTAMP_FORMAT: Intl.DateTimeFormatOptions = {
  year: "numeric", month: "numeric", day: "numeric",
  hour: "numeric", minute: "2-digit", second: "2-digit",
};

function parseTimestamp(value: string | Date): Date {
  if (value instanceof Date) return value;
  // Legacy API timestamps with no explicit offset represent UTC.
  const iso = value.trim().replace(/^(\d{4}-\d{2}-\d{2}) /, "$1T");
  return new Date(/T/i.test(iso) && !/(?:Z|[+-]\d{2}:?\d{2})$/i.test(iso) ? iso + "Z" : iso);
}

export function formatWorkspaceTimestamp(
  value: string | Date | null | undefined,
  timeZone: string,
  locale = "en-US",
  options: Intl.DateTimeFormatOptions = DEFAULT_TIMESTAMP_FORMAT,
): string {
  if (!value) return "—";
  const date = parseTimestamp(value);
  if (Number.isNaN(date.getTime())) return "—";
  // A calendar date carries no time or timezone. Keep its original day.
  if (typeof value === "string" && DATE_ONLY.test(value.trim())) {
    const calendarOptions: Intl.DateTimeFormatOptions = options.dateStyle
      ? { dateStyle: options.dateStyle }
      : { year: options.year ?? "numeric", month: options.month ?? "numeric", day: options.day ?? "numeric" };
    return new Intl.DateTimeFormat(locale, { ...calendarOptions, timeZone: "UTC" }).format(date);
  }
  return new Intl.DateTimeFormat(locale, { ...options, timeZone }).format(date);
}

export function workspaceDayKey(value: string | undefined, timeZone: string): string | null {
  if (!value) return null;
  const date = parseTimestamp(value);
  if (Number.isNaN(date.getTime())) return null;
  if (DATE_ONLY.test(value.trim())) return value.trim();
  const parts = new Intl.DateTimeFormat("en", {
    timeZone, year: "numeric", month: "2-digit", day: "2-digit",
  }).formatToParts(date);
  const part = (type: string) => parts.find((item) => item.type === type)?.value ?? "";
  return `${part("year")}-${part("month")}-${part("day")}`;
}

const WALL_TIME = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2})?$/;
const HOUR_MS = 60 * 60 * 1000;

function wallTimeFormatter(timeZone: string) {
  return new Intl.DateTimeFormat("en-GB", {
    timeZone, calendar: "gregory", numberingSystem: "latn",
    year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23",
  });
}

function wallTimeParts(formatter: Intl.DateTimeFormat, date: Date): string {
  const parts = formatter.formatToParts(date);
  const part = (type: string) => parts.find((item) => item.type === type)?.value ?? "";
  return `${part("year").padStart(4, "0")}-${part("month")}-${part("day")}T${part("hour")}:${part("minute")}:${part("second")}`;
}

export function toWorkspaceWallTime(instant: string | Date, timeZone: string): string | null {
  const date = parseTimestamp(instant);
  return Number.isNaN(date.getTime()) ? null : wallTimeParts(wallTimeFormatter(timeZone), date);
}

export type WorkspaceScheduleResolution =
  | { kind: "invalid" | "gap" }
  | { kind: "exact"; instant: string }
  | { kind: "ambiguous"; instants: string[] };

export function resolveWorkspaceWallTime(wall: string, timeZone: string): WorkspaceScheduleResolution {
  if (!WALL_TIME.test(wall) || !isSupportedTimeZone(timeZone)) return { kind: "invalid" };
  const normalized = wall.length === 16 ? `${wall}:00` : wall;
  const naive = new Date(`${normalized}Z`);
  if (Number.isNaN(naive.getTime()) || naive.toISOString().slice(0, 19) !== normalized) {
    return { kind: "invalid" };
  }

  const formatter = wallTimeFormatter(timeZone);
  const origin = naive.getTime();
  const candidates = new Set<number>();
  // Look on both sides of an offset transition, then require an exact round trip.
  // This also handles regions that shift by 30 minutes or skip a calendar day.
  for (let hours = -48; hours <= 48; hours += 6) {
    const sample = origin + hours * HOUR_MS;
    const sampledWall = wallTimeParts(formatter, new Date(sample));
    const offset = Date.parse(`${sampledWall}Z`) - sample;
    const candidate = origin - offset;
    if (wallTimeParts(formatter, new Date(candidate)) === normalized) candidates.add(candidate);
  }
  const instants = [...candidates].sort((a, b) => a - b).map((candidate) => new Date(candidate).toISOString());
  if (!instants.length) return { kind: "gap" };
  return instants.length === 1 ? { kind: "exact", instant: instants[0] } : { kind: "ambiguous", instants };
}

export function formatInboxTimestamp(value: string | undefined, timeZone: string): string {
  if (!value) return "";
  const date = parseTimestamp(value);
  if (Number.isNaN(date.getTime())) return value;

  const parts = new Intl.DateTimeFormat("vi-VN", {
    timeZone,
    hour: "2-digit",
    minute: "2-digit",
    day: "2-digit",
    month: "2-digit",
    hourCycle: "h23",
  }).formatToParts(date);
  const part = (type: string) => parts.find((item) => item.type === type)?.value ?? "";
  return `${part("hour")}:${part("minute")} (${part("day")}/${part("month")})`;
}
