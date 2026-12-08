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
  GUARDRAIL_PRE: "Input check",
  ROUTER: "Intent routing",
  RETRIEVE: "Knowledge retrieval",
  RETRIEVAL: "Knowledge retrieval",
  TOOL_CALL: "Tool call",
  READ_TASK: "Business lookup",
  GENERATE: "Answer generation",
  GUARDRAIL_POST: "Output check",
  JUDGE: "Quality evaluation",
  HANDOFF: "Handoff to agent",
};

export const TURN_STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  DONE: { label: "Completed", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  COMPLETED: { label: "Completed", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  HANDOFF_PENDING: { label: "Handoff to agent", dot: "bg-amber-400", text: "text-amber-200" },
  HANDED_OFF: { label: "Handed off to agent", dot: "bg-amber-400", text: "text-amber-200" },
  FAILED: { label: "Failed", dot: "bg-rose-400", text: "text-rose-300" },
  RUNNING: { label: "Processing", dot: "bg-sky-400", text: "text-sky-300" },
  PENDING: { label: "Pending", dot: "bg-sky-400", text: "text-sky-300" },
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
    .replace(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/g, "[email-hidden]")
    .replace(/(?:\+84|0)(?:\d[\s.-]?){8,10}\d/g, "[phone-hidden]");
}

