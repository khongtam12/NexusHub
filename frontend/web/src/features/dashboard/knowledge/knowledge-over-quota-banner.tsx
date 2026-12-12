"use client";

import { useEffect } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { AlertTriangle, RefreshCw } from "lucide-react";
import { useKnowledgeQuotaStatus } from "@/hooks/use-knowledge-quota-status";

const BYTES_PER_MB = 1024 * 1024;

function formatMb(bytes: number): string {
  const mb = bytes / BYTES_PER_MB;
  if (mb >= 100) return Math.ceil(mb).toString();
  return (Math.ceil(mb * 10) / 10).toFixed(1).replace(/\.0$/, "");
}

export function KnowledgeOverQuotaBanner() {
  const pathname = usePathname();
  const { status, isOverQuota, refreshing, refresh } =
    useKnowledgeQuotaStatus();

  useEffect(() => {
    void refresh();
  }, [refresh, pathname]);

  if (!isOverQuota || !status || status.limitBytes == null) {
    return null;
  }

  const excessBytes = Math.max(0, status.usedBytes - status.limitBytes);
  const usedLabel = formatMb(status.usedBytes);
  const limitLabel = formatMb(status.limitBytes);
  const excessLabel = formatMb(excessBytes);

  return (
    <div
      role="alert"
      className="shrink-0 rounded-2xl border border-amber-500/35 bg-amber-500/12 px-4 py-3 text-xs text-amber-100 shadow-lg shadow-amber-950/20"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex items-start gap-3">
          <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg border border-amber-500/30 bg-amber-500/15 text-amber-300">
            <AlertTriangle className="h-4 w-4" />
          </div>
          <div className="space-y-1">
            <p className="font-semibold text-amber-200">
              Knowledge storage is over your plan limit ({usedLabel} MB /{" "}
              {limitLabel} MB — exceeded by {excessLabel} MB)
            </p>
            <p className="text-[11px] leading-4 text-amber-100/85">
              <strong className="text-white">Why it is restricted:</strong> Your
              stored files exceed your active plan&apos;s storage limit. New
              uploads, source imports/re-syncs, and Fin AI / Copilot knowledge
              retrieval are temporarily paused. None of your files have been
              deleted.
            </p>
            <p className="text-[11px] leading-4 text-amber-100/85">
              <strong className="text-white">How to fix:</strong> Delete unused
              sources or files to free at least{" "}
              <strong className="text-white">{excessLabel} MB</strong>. Uploads
              and AI retrieval will resume automatically once usage is back
              within the limit.
            </p>
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-2">
          <button
            type="button"
            onClick={() => void refresh()}
            disabled={refreshing}
            className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-amber-400/30 bg-amber-500/10 px-2.5 text-[11px] font-medium text-amber-100 transition hover:bg-amber-500/20 disabled:opacity-60 cursor-pointer"
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${refreshing ? "animate-spin" : ""}`}
            />
            Recheck
          </button>
          <Link
            href="/dashboard/knowledge/sources"
            className="inline-flex h-8 items-center rounded-lg bg-amber-500/25 border border-amber-400/40 px-3 text-[11px] font-semibold text-amber-100 transition hover:bg-amber-500/35"
          >
            Manage sources
          </Link>
        </div>
      </div>
    </div>
  );
}

