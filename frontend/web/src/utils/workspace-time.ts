export function isSupportedTimeZone(timeZone: string | null | undefined): timeZone is string {
  if (!timeZone || /^[+-]/.test(timeZone)) return false;
  try {
    new Intl.DateTimeFormat("en", { timeZone });
    return true;
  } catch {
    return false;
  }
}

export function formatInboxTimestamp(value: string | undefined, timeZone: string): string {
  if (!value) return "";
  // Legacy API timestamps without an offset represent UTC.
  const iso = /T/i.test(value) && !/(?:Z|[+-]\d{2}:?\d{2})$/i.test(value) ? value + "Z" : value;
  const date = new Date(iso);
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
