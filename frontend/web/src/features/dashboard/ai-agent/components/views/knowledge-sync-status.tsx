import { AlertTriangle, CheckCircle2, Loader2, RefreshCw } from "lucide-react";
import Link from "next/link";

import type { KnowledgeSyncStatus } from "@/services/fin-ai-knowledge-generation.service";

interface KnowledgeSyncStatusPanelProps {
  status: KnowledgeSyncStatus | null;
  loading: boolean;
  syncing: boolean;
  canSync?: boolean;
  onSync: () => void;
}

function issueCount(status: KnowledgeSyncStatus): number {
  return (
    status.missingSourceIds.length
    + status.staleSourceIds.length
    + status.metadataBackfillSourceIds.length
    + status.unexpectedDocumentIds.length
    + status.duplicateSourceGroups.reduce((total, group) => total + group.length, 0)
  );
}

export function KnowledgeSyncStatusPanel({
  status,
  loading,
  syncing,
  canSync = true,
  onSync,
}: KnowledgeSyncStatusPanelProps) {
  if (loading) {
    return (
      <div className="flex items-center gap-2 border-b border-white/[0.06] px-5 py-3 text-xs text-[#8B93A1]">
        <Loader2 className="h-3.5 w-3.5 animate-spin" /> Checking the help sources Fin is using…
      </div>
    );
  }

  if (!status) return null;

  if (status.freshnessVerified) {
    return (
      <div className="flex flex-col gap-2 border-b border-white/[0.06] bg-emerald-500/[0.05] px-5 py-3.5 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-2.5">
          <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />
          <div>
            <p className="text-xs font-medium text-emerald-300">Fin&apos;s knowledge is up to date</p>
            <p className="mt-0.5 text-[11px] text-[#8B93A1]">
              All {status.expectedSourceCount} published {status.expectedSourceCount === 1 ? "source is" : "sources are"} active for customer replies.
            </p>
          </div>
        </div>
      </div>
    );
  }

  const issues = issueCount(status);
  return (
    <div className="flex flex-col gap-3 border-b border-white/[0.06] bg-amber-500/[0.05] px-5 py-4 sm:flex-row sm:items-center sm:justify-between">
      <div className="flex min-w-0 items-start gap-2.5">
        <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
        <div>
          <p className="text-xs font-medium text-amber-200">
            {issues} content {issues === 1 ? "update needs" : "updates need"} attention
          </p>
          <p className="mt-0.5 text-[11px] leading-5 text-[#8B93A1]">
            {status.missingSourceIds.length > 0 && `${status.missingSourceIds.length} waiting to be added. `}
            {status.staleSourceIds.length > 0 && `${status.staleSourceIds.length} have newer edits. `}
            {status.metadataBackfillSourceIds.length > 0 && `${status.metadataBackfillSourceIds.length} from an older snapshot. `}
            {status.unexpectedDocumentIds.length > 0 && `${status.unexpectedDocumentIds.length} no longer published or active. `}
            {status.duplicateSourceGroups.length > 0 && `${status.duplicateSourceGroups.length} duplicate ${status.duplicateSourceGroups.length === 1 ? "title needs" : "titles need"} review. `}
            Sync so Fin replies with your latest help articles.
          </p>
        </div>
      </div>
      {status.duplicateSourceGroups.length > 0 ? (
        <Link
          href="/dashboard/knowledge"
          className="inline-flex h-9 shrink-0 items-center justify-center rounded-lg border border-amber-400/25 bg-amber-400/10 px-3.5 text-xs font-medium text-amber-200 transition-colors hover:bg-amber-400/15 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-300"
        >
          Review duplicate titles
        </Link>
      ) : canSync ? (
        <button
          type="button"
          onClick={onSync}
          disabled={syncing}
          className="inline-flex h-9 shrink-0 items-center justify-center gap-2 rounded-lg border border-amber-400/25 bg-amber-400/10 px-3.5 text-xs font-medium text-amber-200 transition-colors hover:bg-amber-400/15 disabled:cursor-not-allowed disabled:opacity-60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-300 cursor-pointer"
          title="Refresh Fin's help content from your latest published articles. No messages are sent to customers."
        >
          {syncing ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <RefreshCw className="h-3.5 w-3.5" />}
          {syncing ? "Syncing…" : "Sync updates"}
        </button>
      ) : null}
    </div>
  );
}
