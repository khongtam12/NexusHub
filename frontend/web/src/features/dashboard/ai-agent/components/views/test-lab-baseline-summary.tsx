"use client";

import { useEffect, useState } from "react";
import { Avatar } from "@/components/ui/avatar";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { membershipService, type Teammate } from "@/services/membership.service";
import type { GoldenSuiteBaseline } from "@/services/fin-ai-test-lab.service";

function shortId(value?: string | null) {
  return value ? value.slice(0, 8) : "Unknown";
}

export function ApprovedBaselineSummary({ baseline }: { baseline: GoldenSuiteBaseline }) {
  const tenantId = useActiveWorkspace();
  const [approver, setApprover] = useState<Teammate | null>(null);

  useEffect(() => {
    let cancelled = false;

    async function resolveApprover() {
      if (!tenantId || !baseline.approvedBy) {
        setApprover(null);
        return;
      }
      try {
        const teammates = await membershipService.resolveTeammates(tenantId, [baseline.approvedBy]);
        if (!cancelled) setApprover(teammates[0] ?? null);
      } catch {
        if (!cancelled) setApprover(null);
      }
    }

    void resolveApprover();
    return () => { cancelled = true; };
  }, [baseline.approvedBy, tenantId]);

  const approverName = approver?.name || `Member ${shortId(baseline.approvedBy)}`;

  return (
    <div className="mt-2 flex items-center gap-2" title={`Approver ID: ${baseline.approvedBy}`}>
      <Avatar
        src={approver?.avatarUrl}
        name={approverName}
        seed={approver?.agentId || approver?.userId || baseline.approvedBy}
        size={26}
        className="shrink-0 border border-[#343D4C]"
      />
      <div className="min-w-0 text-[10px] leading-4">
        <p className="truncate text-[#D6DAE1]">
          Approved by <span className="font-semibold text-[#F5F6F8]">{approverName}</span>
        </p>
        <p className="truncate text-[#8B93A1]">
          {new Date(baseline.approvedAt).toLocaleString("vi-VN")}
          <span className="px-1">·</span>
          Maximum metric drop: {Math.round(baseline.tolerance.recall_at_k * 100)}%
        </p>
      </div>
    </div>
  );
}
