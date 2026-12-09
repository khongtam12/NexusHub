"use client";

import { useEffect, useState } from "react";
import { Popconfirm } from "antd";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { usePermissions } from "@/hooks/use-permissions";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatInboxTimestamp } from "@/utils/workspace-time";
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

function TargetRow({ target, now, timezone }: { target: ConversationSlaTarget; now: number; timezone: string }) {
  const formatTime = (iso: string) => formatInboxTimestamp(iso, timezone);
  const open = isOpenTarget(target);
  const tone = open ? slaTone(target, now) : null;
  const remaining = Date.parse(target.dueAt) - now;

  let pill: { text: string; className: string };
  let detail: string;
  if (open && tone === "breached") {
    pill = { text: "Breached", className: "bg-rose-500/15 text-rose-200 border-rose-500/30" };
    detail = `Overdue by ${formatCompactDuration(remaining)} · due ${formatTime(target.dueAt)}`;
  } else if (open && tone === "warning") {
    pill = { text: "At risk", className: "bg-amber-500/15 text-amber-200 border-amber-500/30" };
    detail = `Due in ${formatCompactDuration(remaining)} · ${formatTime(target.dueAt)}`;
  } else if (open) {
    pill = { text: "Active", className: "bg-white/5 text-slate-300 border-white/10" };
    detail = `Due in ${formatCompactDuration(remaining)} · ${formatTime(target.dueAt)}`;
  } else if (target.status === "MET") {
    pill = { text: "Met", className: "bg-emerald-500/15 text-emerald-200 border-emerald-500/30" };
    detail = target.completedAt ? `Completed ${formatTime(target.completedAt)}` : "";
  } else if (target.status === "BREACHED") {
    pill = { text: "Breached", className: "bg-rose-500/10 text-rose-300 border-rose-500/20" };
    detail = target.completedAt
      ? `Completed ${formatTime(target.completedAt)}, overdue by ${formatCompactDuration(Date.parse(target.completedAt) - Date.parse(target.dueAt))}`
      : "";
  } else {
    pill = { text: "Canceled", className: "bg-white/5 text-slate-500 border-white/10" };
    detail = "No longer applicable";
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
  const timezone = useWorkspaceTimezone();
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
      toast.success("SLA removed from conversation");
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to remove SLA");
      }
    } finally {
      setRemoving(false);
    }
  };

  if (loading) return <div className="text-[11px] text-slate-500">Loading SLA...</div>;
  if (!sla) return <div className="text-[11px] text-slate-500">No active SLA</div>;

  const targets = [...(Array.isArray(sla.targets) ? sla.targets : [])]
    .sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt));
  const hasOpen = targets.some(isOpenTarget);

  if (targets.length === 0) {
    return (
      <div className="flex items-center justify-between gap-2 text-[11px] text-slate-500">
        <span className="truncate" title={sla.policyName ?? undefined}>
          {sla.policyName ? `${sla.policyName} · No targets` : "No active SLA"}
        </span>
        {sla.removed && <span className="shrink-0 text-[10px]">Removed</span>}
      </div>
    );
  }

  return (
    <div className="space-y-2 text-[11px]">
      <div className="flex items-center justify-between gap-2">
        <span className="truncate text-slate-400" title={sla.policyName ?? undefined}>
          Policy: <span className="text-slate-200">{sla.policyName || "—"}</span>
        </span>
        {sla.removed && <span className="shrink-0 text-[10px] text-slate-500">Removed</span>}
      </div>
      {targets.map((target) => (
        <TargetRow key={target.id} target={target} now={now} timezone={timezone} />
      ))}
      {canRemove && !sla.removed && hasOpen && (
        <div className="shrink-0">
          <CrmAntdProvider>
            <Popconfirm
              title="Remove SLA from this conversation?"
              description="Active targets will be canceled and no new targets will be created."
              okText="Remove"
              cancelText="Cancel"
              okButtonProps={{ danger: true, loading: removing }}
              onConfirm={handleRemove}
            >
              <button type="button" className="text-[11px] text-rose-300 hover:text-rose-200 transition cursor-pointer">
                Remove SLA
              </button>
            </Popconfirm>
          </CrmAntdProvider>
        </div>
      )}
    </div>
  );
}
