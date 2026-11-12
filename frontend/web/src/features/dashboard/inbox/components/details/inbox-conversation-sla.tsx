"use client";

import { useEffect, useState } from "react";
import { Popconfirm } from "antd";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import {
  normalizeConversationSla,
  slaService,
  type ConversationSla,
  type ConversationSlaTarget,
} from "@/services/sla.service";
import { useNow } from "@/features/dashboard/slas/hooks/use-now";
import { SLA_UPDATED_EVENT, type SlaUpdatedDetail } from "@/features/dashboard/slas/events";
import { formatCompactDuration, isOpenTarget, METRIC_LABEL, slaTone } from "@/features/dashboard/slas/utils/sla-state";

const formatTime = (iso: string) =>
  new Date(iso).toLocaleString("vi-VN", { hour: "2-digit", minute: "2-digit", day: "2-digit", month: "2-digit" });

function TargetRow({ target, now }: { target: ConversationSlaTarget; now: number }) {
  const open = isOpenTarget(target);
  const tone = open ? slaTone(target, now) : null;
  const remaining = Date.parse(target.dueAt) - now;

  let pill: { text: string; className: string };
  let detail: string;
  if (open && tone === "breached") {
    pill = { text: "Đã trễ", className: "bg-rose-500/15 text-rose-200 border-rose-500/30" };
    detail = `Trễ ${formatCompactDuration(remaining)} · hạn ${formatTime(target.dueAt)}`;
  } else if (open && tone === "warning") {
    pill = { text: "Sắp trễ", className: "bg-amber-500/15 text-amber-200 border-amber-500/30" };
    detail = `Còn ${formatCompactDuration(remaining)} · hạn ${formatTime(target.dueAt)}`;
  } else if (open) {
    pill = { text: "Đang chạy", className: "bg-white/5 text-slate-300 border-white/10" };
    detail = `Còn ${formatCompactDuration(remaining)} · hạn ${formatTime(target.dueAt)}`;
  } else if (target.status === "MET") {
    pill = { text: "Đạt", className: "bg-emerald-500/15 text-emerald-200 border-emerald-500/30" };
    detail = target.completedAt ? `Hoàn thành ${formatTime(target.completedAt)}` : "";
  } else if (target.status === "BREACHED") {
    pill = { text: "Trễ", className: "bg-rose-500/10 text-rose-300 border-rose-500/20" };
    detail = target.completedAt
      ? `Hoàn thành ${formatTime(target.completedAt)}, trễ ${formatCompactDuration(Date.parse(target.completedAt) - Date.parse(target.dueAt))}`
      : "";
  } else {
    pill = { text: "Huỷ", className: "bg-white/5 text-slate-500 border-white/10" };
    detail = "Không còn áp dụng";
  }

  return (
    <div className="flex items-start justify-between gap-2">
      <div className="min-w-0">
        <div className="text-slate-300">{METRIC_LABEL[target.metric]}</div>
        <div className="truncate text-[10px] text-slate-500">{detail}</div>
      </div>
      <span className={`shrink-0 rounded border px-1.5 py-px text-[10px] font-semibold ${pill.className}`}>{pill.text}</span>
    </div>
  );
}

/** Mục SLA trong sidebar chi tiết hội thoại: các mục tiêu và nút gỡ SLA (nếu có quyền). */
export function InboxConversationSla({ conversationId }: { conversationId: string }) {
  const { can } = usePermissions();
  const canRemove = can(PERMISSIONS.inbox.removeSla);
  const now = useNow();
  const [sla, setSla] = useState<ConversationSla | null>(null);
  const [loading, setLoading] = useState(true);
  const [removing, setRemoving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    slaService
      .getConversationSla(conversationId)
      .then((result) => {
        if (!cancelled) setSla(result);
      })
      .catch((err) => console.error("Failed to load conversation SLA", err))
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    const handler = (event: Event) => {
      const detail = (event as CustomEvent<SlaUpdatedDetail>).detail;
      if (detail?.conversationId === conversationId) {
        setSla(normalizeConversationSla(detail.sla));
      }
    };
    window.addEventListener(SLA_UPDATED_EVENT, handler);
    return () => {
      cancelled = true;
      window.removeEventListener(SLA_UPDATED_EVENT, handler);
    };
  }, [conversationId]);

  const handleRemove = async () => {
    try {
      setRemoving(true);
      setSla(await slaService.removeConversationSla(conversationId));
      toast.success("Đã gỡ SLA khỏi hội thoại");
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không gỡ được SLA");
      }
    } finally {
      setRemoving(false);
    }
  };

  if (loading) return <div className="text-[11px] text-slate-500">Đang tải SLA...</div>;
  if (!sla) return <div className="text-[11px] text-slate-500">Hội thoại không có SLA.</div>;

  const targets = [...(Array.isArray(sla.targets) ? sla.targets : [])]
    .sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt));
  const hasOpen = targets.some(isOpenTarget);

  return (
    <div className="space-y-2.5 text-[11px]">
      <div className="flex items-center justify-between gap-2">
        <span className="truncate text-slate-400" title={sla.policyName ?? undefined}>
          Policy: <span className="text-slate-200">{sla.policyName || "—"}</span>
        </span>
        {sla.removed && <span className="shrink-0 text-[10px] text-slate-500">Đã gỡ</span>}
      </div>
      {targets.length === 0 ? (
        <div className="text-slate-500">Chưa có mục tiêu.</div>
      ) : (
        targets.map((target) => <TargetRow key={target.id} target={target} now={now} />)
      )}
      {canRemove && !sla.removed && hasOpen && (
        <CrmAntdProvider>
          <Popconfirm
            title="Gỡ SLA khỏi hội thoại này?"
            description="Các mục tiêu đang chạy sẽ bị huỷ và không tạo mục tiêu mới."
            okText="Gỡ"
            cancelText="Huỷ"
            okButtonProps={{ danger: true, loading: removing }}
            onConfirm={handleRemove}
          >
            <button type="button" className="text-[11px] text-rose-300 hover:text-rose-200 transition">
              Gỡ SLA
            </button>
          </Popconfirm>
        </CrmAntdProvider>
      )}
    </div>
  );
}
