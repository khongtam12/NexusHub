export function isSupportedTimeZone(timeZone: string | null | undefined): timeZone is string {
  if (!timeZone || /^[+-]/.test(timeZone)) return false;
  try {
    new Intl.DateTimeFormat("en", { timeZone });
    return true;
  } catch {
    return false;
  }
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
