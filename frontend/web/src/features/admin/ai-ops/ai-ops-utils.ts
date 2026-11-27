export interface TraceSpanItem {
  id: string;
  span_type: string;
  provider_used?: string | null;
  model_used?: string | null;
  latency_ms?: number | null;
  input_tokens?: number | null;
  output_tokens?: number | null;
  started_at?: string | null;
  input_summary?: unknown;
  output_summary?: unknown;
}

export type SearchMode = "conversation" | "message" | "trace";

export const MODE_LABELS: Record<string, string> = {
  RAG_MODE: "RAG AI",
  WEBHOOK_MODE: "Webhook",
};

export const SPAN_TYPE_LABELS: Record<string, string> = {
  GUARDRAIL_PRE: "Kiểm tra đầu vào",
  ROUTER: "Phân loại ý định",
  RETRIEVE: "Truy xuất tri thức",
  RETRIEVAL: "Truy xuất tri thức",
  TOOL_CALL: "Gọi công cụ",
  READ_TASK: "Tra cứu nghiệp vụ",
  GENERATE: "Tạo câu trả lời",
  GUARDRAIL_POST: "Kiểm tra đầu ra",
  JUDGE: "Đánh giá chất lượng",
  HANDOFF: "Chuyển nhân viên",
};

export const TURN_STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  DONE: { label: "Hoàn tất", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  COMPLETED: { label: "Hoàn tất", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  HANDOFF_PENDING: { label: "Chuyển nhân viên", dot: "bg-amber-400", text: "text-amber-200" },
  HANDED_OFF: { label: "Đã chuyển nhân viên", dot: "bg-amber-400", text: "text-amber-200" },
  FAILED: { label: "Thất bại", dot: "bg-rose-400", text: "text-rose-300" },
  RUNNING: { label: "Đang xử lý", dot: "bg-sky-400", text: "text-sky-300" },
  PENDING: { label: "Đang chờ", dot: "bg-sky-400", text: "text-sky-300" },
};

export function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

export function formatTimeOnly(value?: string | null): string {
  if (!value) return "—";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleTimeString("vi-VN");
}

export function formatDuration(ms?: number | null): string {
  if (ms == null) return "—";
  if (ms >= 1000) return `${(ms / 1000).toFixed(2)}s`;
  return `${ms} ms`;
}

/**
 * Redacts common PII patterns (email, phone numbers) in serialized debug payloads
 * before rendering to SuperAdmin in diagnostic mode.
 */
export function redactPiiInJson(value: unknown): string {
  const raw = JSON.stringify(value ?? null, null, 2);
  return raw
    .replace(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g, "[email-đã-ẩn]")
    .replace(/(?:\+84|0)(?:\d[\s.-]?){8,10}\d/g, "[sđt-đã-ẩn]");
}

