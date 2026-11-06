/**
 * Trạng thái hiển thị của SLA (badge, sidebar). Không import gì để kiểm tra độc lập được.
 * Quy tắc chọn mục tiêu gấp nhất phải khớp với SlaSummaryService (conversation-service).
 */

export type SlaMetricKey = "FIRST_RESPONSE" | "NEXT_RESPONSE" | "RESOLUTION";
export type SlaTargetStatusKey = "ACTIVE" | "MET" | "BREACHED" | "CANCELLED";

export interface SlaTargetLike {
  metric: SlaMetricKey;
  status: SlaTargetStatusKey;
  startedAt: string;
  warnAt: string;
  dueAt: string;
  completedAt?: string | null;
}

export type SlaTone = "ok" | "warning" | "breached";

export const METRIC_SHORT: Record<SlaMetricKey, string> = {
  FIRST_RESPONSE: "FRT",
  NEXT_RESPONSE: "NRT",
  RESOLUTION: "TTR",
};

export const METRIC_LABEL: Record<SlaMetricKey, string> = {
  FIRST_RESPONSE: "Phản hồi lần đầu",
  NEXT_RESPONSE: "Phản hồi tiếp theo",
  RESOLUTION: "Thời gian xử lý",
};

/** Mục tiêu chưa kết thúc: đang chạy, hoặc đã trễ nhưng chưa hoàn thành. */
export function isOpenTarget(target: SlaTargetLike): boolean {
  return !target.completedAt && (target.status === "ACTIVE" || target.status === "BREACHED");
}

/** Mục tiêu gấp nhất đang mở: đã trễ trước, rồi hạn sớm nhất. */
export function pickUrgentTarget<T extends SlaTargetLike>(targets: T[]): T | null {
  const open = targets.filter(isOpenTarget);
  if (open.length === 0) return null;
  return open.reduce((best, t) => {
    const bestBreached = best.status === "BREACHED" ? 0 : 1;
    const tBreached = t.status === "BREACHED" ? 0 : 1;
    if (tBreached !== bestBreached) return tBreached < bestBreached ? t : best;
    return Date.parse(t.dueAt) < Date.parse(best.dueAt) ? t : best;
  });
}

/**
 * Tông màu theo thời điểm hiện tại: đã quá hạn (kể cả khi job chưa kịp đánh dấu) là trễ,
 * đã qua warnAt là sắp trễ.
 */
export function slaTone(target: Pick<SlaTargetLike, "status" | "warnAt" | "dueAt">, nowMs: number): SlaTone {
  if (target.status === "BREACHED" || nowMs >= Date.parse(target.dueAt)) return "breached";
  if (nowMs >= Date.parse(target.warnAt)) return "warning";
  return "ok";
}

/** Thời lượng gọn cho badge: "45s" không dùng; "12m", "1h 20m", "2d 3h". Làm tròn lên tới phút. */
export function formatCompactDuration(ms: number): string {
  const totalMinutes = Math.max(1, Math.ceil(Math.abs(ms) / 60_000));
  const days = Math.floor(totalMinutes / 1440);
  const hours = Math.floor((totalMinutes % 1440) / 60);
  const minutes = totalMinutes % 60;
  if (days > 0) return hours > 0 ? `${days}d ${hours}h` : `${days}d`;
  if (hours > 0) return minutes > 0 ? `${hours}h ${minutes}m` : `${hours}h`;
  return `${minutes}m`;
}

/** Nhãn badge: "FRT 12m" khi còn hạn, "FRT trễ 5m" khi đã trễ. */
export function slaBadgeText(target: Pick<SlaTargetLike, "metric" | "status" | "warnAt" | "dueAt">, nowMs: number): string {
  const remaining = Date.parse(target.dueAt) - nowMs;
  const short = METRIC_SHORT[target.metric];
  return slaTone(target, nowMs) === "breached"
    ? `${short} trễ ${formatCompactDuration(remaining)}`
    : `${short} ${formatCompactDuration(remaining)}`;
}
