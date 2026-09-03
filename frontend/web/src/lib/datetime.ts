import dayjs, { type Dayjs } from "dayjs";
import utc from "dayjs/plugin/utc";
import relativeTime from "dayjs/plugin/relativeTime";

dayjs.extend(utc);
dayjs.extend(relativeTime);

export function serverTime(value: string | null | undefined): Dayjs | null {
  if (!value) return null;
  return dayjs.utc(value).local();
}

export function formatServerTime(value: string | null | undefined, template = "YYYY-MM-DD HH:mm"): string {
  const parsed = serverTime(value);
  return parsed ? parsed.format(template) : "—";
}

export function fromNowServer(value: string | null | undefined): string | null {
  const parsed = serverTime(value);
  return parsed ? parsed.fromNow() : null;
}
