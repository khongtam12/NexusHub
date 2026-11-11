/**
 * Đổi qua lại giữa số phút (lưu ở backend) và cặp giá trị + đơn vị (nhập trên giao diện).
 * Không import gì để kiểm tra độc lập được.
 */

export type DurationUnit = "minutes" | "hours" | "days";

export const UNIT_MINUTES: Record<DurationUnit, number> = {
  minutes: 1,
  hours: 60,
  days: 24 * 60,
};

/** Khớp với SlaPolicyService (conversation-service): 1 phút tới 365 ngày. */
export const MIN_TARGET_MINUTES = 1;
export const MAX_TARGET_MINUTES = 365 * 24 * 60;

export interface DurationInput {
  value: number;
  unit: DurationUnit;
}

/** Chọn đơn vị lớn nhất chia hết, để 120 phút hiện là "2 giờ", 90 phút vẫn là "90 phút". */
export function minutesToInput(minutes: number): DurationInput {
  if (minutes > 0 && minutes % UNIT_MINUTES.days === 0) return { value: minutes / UNIT_MINUTES.days, unit: "days" };
  if (minutes > 0 && minutes % UNIT_MINUTES.hours === 0) return { value: minutes / UNIT_MINUTES.hours, unit: "hours" };
  return { value: minutes, unit: "minutes" };
}

/** Trả null nếu giá trị không hợp lệ (không phải số nguyên dương, hoặc vượt giới hạn). */
export function inputToMinutes(input: DurationInput): number | null {
  const { value, unit } = input;
  if (!Number.isFinite(value) || value <= 0 || !Number.isInteger(value)) return null;
  const minutes = value * UNIT_MINUTES[unit];
  if (minutes < MIN_TARGET_MINUTES || minutes > MAX_TARGET_MINUTES) return null;
  return minutes;
}

/** Hiển thị gọn, ví dụ 90 -> "1 giờ 30 phút", 1500 -> "1 ngày 1 giờ". */
export function formatMinutes(minutes: number): string {
  if (minutes <= 0) return "0 phút";
  const days = Math.floor(minutes / UNIT_MINUTES.days);
  const hours = Math.floor((minutes % UNIT_MINUTES.days) / UNIT_MINUTES.hours);
  const mins = minutes % UNIT_MINUTES.hours;
  const parts: string[] = [];
  if (days) parts.push(`${days} ngày`);
  if (hours) parts.push(`${hours} giờ`);
  if (mins) parts.push(`${mins} phút`);
  return parts.join(" ");
}
