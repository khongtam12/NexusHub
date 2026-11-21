"use client";

import { useState } from "react";
import Link from "next/link";
import { Drawer } from "antd";
import { ArrowUpRight, Check, Copy } from "lucide-react";
import { toast } from "@/components/ui/toast";
import type {
  AdminAuditAction,
  AdminAuditLogResponse,
  AdminAuditOutcome,
} from "@/services/admin.service";

const OUTCOME_META: Record<AdminAuditOutcome, { label: string; dot: string; badge: string }> = {
  SUCCESS: {
    label: "Thành công",
    dot: "bg-emerald-400",
    badge: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
  },
  DENIED: {
    label: "Bị từ chối",
    dot: "bg-amber-400",
    badge: "border-amber-500/30 bg-amber-500/10 text-amber-200",
  },
  FAILED: {
    label: "Thất bại",
    dot: "bg-rose-400",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
};

const TARGET_TYPE_LABEL: Record<string, string> = {
  USER: "Người dùng",
  TENANT: "Workspace",
  PLAN: "Gói dịch vụ",
  ANNOUNCEMENT: "Thông báo hệ thống",
  ENDPOINT: "Endpoint",
};

function getTargetHref(targetType: string | null, targetId: string | null): string | null {
  if (!targetType) return null;
  const upper = targetType.toUpperCase();
  if (upper === "USER" && targetId) return `/admin/users/${targetId}`;
  if (upper === "TENANT" && targetId) return `/admin/tenants/${targetId}`;
  if (upper === "PLAN") return "/admin/plans";
  if (upper === "ANNOUNCEMENT") return "/admin/announcements";
  return null;
}

/**
 * Formats compact key=value audit snapshots (semicolon or comma separated) onto
 * readable lines while preserving bracketed sections like prices=[...].
 */
function formatSnapshot(raw: string | null): string {
  if (!raw || !raw.trim()) return "—";
  const trimmed = raw.trim();
  if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
    try {
      return JSON.stringify(JSON.parse(trimmed), null, 2);
    } catch {
      return trimmed;
    }
  }
  const lines: string[] = [];
  let current = "";
  let depth = 0;
  for (let i = 0; i < trimmed.length; i += 1) {
    const ch = trimmed[i];
    if (ch === "[" || ch === "{" || ch === "(") depth += 1;
    if (ch === "]" || ch === "}" || ch === ")") depth = Math.max(0, depth - 1);
    if ((ch === ";" || ch === ",") && depth === 0) {
      if (current.trim()) lines.push(current.trim());
      current = "";
    } else {
      current += ch;
    }
  }
  if (current.trim()) lines.push(current.trim());
  return lines.join("\n");
}

interface AuditLogDetailDrawerProps {
  log: AdminAuditLogResponse | null;
  actionLabels: Record<AdminAuditAction, string>;
  formatDate: (value: string) => string;
  onClose: () => void;
}

export function AuditLogDetailDrawer({
  log,
  actionLabels,
  formatDate,
  onClose,
}: AuditLogDetailDrawerProps) {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const handleCopy = (key: string, value: string, label: string) => {
    void navigator.clipboard.writeText(value);
    setCopiedKey(key);
    toast.success(`Đã sao chép ${label}`);
    window.setTimeout(() => {
      setCopiedKey((prev) => (prev === key ? null : prev));
    }, 1500);
  };

  const outcomeMeta = log ? OUTCOME_META[log.outcome] : null;
  const targetHref = log ? getTargetHref(log.targetType, log.targetId) : null;

  return (
    <Drawer
      title={<span className="text-sm font-semibold text-[#F5F6F8]">Chi tiết nhật ký quản trị</span>}
      placement="right"
      size="large"
      open={Boolean(log)}
      onClose={onClose}
    >
      {log && outcomeMeta && (
        <div className="flex flex-col gap-5">
          {/* Top summary */}
          <div className="rounded-xl border border-white/[0.08] bg-[#141720] p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-sm font-semibold text-[#F5F6F8]">
                {actionLabels[log.action] ?? log.action}
              </span>
              <span
                className={`inline-flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-xs font-medium ${outcomeMeta.badge}`}
              >
                <span className={`h-1.5 w-1.5 rounded-full ${outcomeMeta.dot}`} />
                {outcomeMeta.label}
              </span>
            </div>
            <div className="mt-1.5 text-xs tabular-nums text-[#9BA3B2]">
              {formatDate(log.createdAt)}
            </div>
            {log.reason && (
              <div className="mt-3 rounded-lg border border-amber-500/20 bg-amber-500/[0.06] px-3 py-2 text-xs text-amber-200">
                <span className="font-medium text-amber-100">Lý do: </span>
                {log.reason}
              </div>
            )}
          </div>

          {/* Metadata rows */}
          <div className="divide-y divide-white/[0.06] rounded-xl border border-white/[0.08] bg-[#111318] px-4 text-xs">
            <div className="flex items-center justify-between gap-3 py-3">
              <span className="text-[#6B7280]">Người thực hiện</span>
              <div className="flex items-center gap-2">
                {log.actorUserId ? (
                  <Link
                    href={`/admin/users/${log.actorUserId}`}
                    onClick={onClose}
                    className="inline-flex items-center gap-1 font-medium text-[#F5F6F8] hover:underline"
                  >
                    {log.actorEmail || log.actorUserId}
                    <ArrowUpRight className="h-3.5 w-3.5 text-[#9BA3B2]" />
                  </Link>
                ) : (
                  <span className="text-[#9BA3B2]">{log.actorEmail || "Ẩn danh / Hệ thống"}</span>
                )}
                {log.actorRole && (
                  <span className="rounded border border-white/[0.1] bg-white/[0.04] px-1.5 py-0.5 text-[10px] text-[#9BA3B2]">
                    {log.actorRole}
                  </span>
                )}
              </div>
            </div>

            <div className="flex items-center justify-between gap-3 py-3">
              <span className="text-[#6B7280]">Đối tượng</span>
              <div className="flex min-w-0 items-center gap-2">
                <span className="text-[#D1D7E0]">
                  {log.targetType ? TARGET_TYPE_LABEL[log.targetType] ?? log.targetType : "—"}
                </span>
                {targetHref && (
                  <Link
                    href={targetHref}
                    onClick={onClose}
                    className="inline-flex items-center gap-1 rounded border border-white/[0.1] bg-white/[0.04] px-2 py-0.5 text-[11px] font-medium text-[#F5F6F8] transition hover:bg-white/[0.08]"
                  >
                    Mở trang
                    <ArrowUpRight className="h-3 w-3" />
                  </Link>
                )}
              </div>
            </div>

            {log.targetId && (
              <div className="flex items-center justify-between gap-3 py-3">
                <span className="text-[#6B7280]">Mã đối tượng</span>
                <button
                  type="button"
                  onClick={() => handleCopy("targetId", log.targetId!, "Mã đối tượng")}
                  className="inline-flex max-w-[320px] items-center gap-1.5 font-mono text-[#D1D7E0] transition hover:text-white"
                >
                  <span className="truncate">{log.targetId}</span>
                  {copiedKey === "targetId" ? (
                    <Check className="h-3 w-3 shrink-0 text-emerald-400" />
                  ) : (
                    <Copy className="h-3 w-3 shrink-0 text-[#6B7280]" />
                  )}
                </button>
              </div>
            )}

            <div className="flex items-center justify-between gap-3 py-3">
              <span className="text-[#6B7280]">Địa chỉ IP</span>
              <span className="font-mono text-[#D1D7E0]">{log.ipAddress || "—"}</span>
            </div>

            <div className="flex flex-col gap-1 py-3">
              <span className="text-[#6B7280]">Trình duyệt (User Agent)</span>
              <span className="break-all font-mono text-[11px] text-[#9BA3B2]">
                {log.userAgent || "—"}
              </span>
            </div>
          </div>

          {/* Value Before & After */}
          {(log.valueBefore || log.valueAfter) && (
            <div className="flex flex-col gap-3">
              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="mb-2 text-[11px] font-semibold uppercase tracking-wider text-[#9BA3B2]">
                  Dữ liệu trước thay đổi
                </div>
                <pre className="max-h-52 overflow-auto rounded-lg border border-white/[0.06] bg-[#0B0D12] p-3 font-mono text-[11px] leading-relaxed text-rose-300">
                  {formatSnapshot(log.valueBefore)}
                </pre>
              </div>

              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="mb-2 text-[11px] font-semibold uppercase tracking-wider text-[#9BA3B2]">
                  Dữ liệu sau thay đổi
                </div>
                <pre className="max-h-52 overflow-auto rounded-lg border border-white/[0.06] bg-[#0B0D12] p-3 font-mono text-[11px] leading-relaxed text-emerald-300">
                  {formatSnapshot(log.valueAfter)}
                </pre>
              </div>
            </div>
          )}
        </div>
      )}
    </Drawer>
  );
}
