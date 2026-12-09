"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  Plus,
  FileText,
  Search,
  AlertTriangle,
  ExternalLink,
  CircleHelp,
  CheckCircle2,
  Clock,
  History,
  Loader2,
  RotateCcw,
  X,
} from "lucide-react";
import { ConfirmationModal } from "../shared/confirmation-modal";
import { AgentTabHeader } from "../shared/agent-tab-header";
import {
  finAiKnowledgeGenerationService,
  type KnowledgeGeneration,
  type KnowledgeSyncStatus,
} from "@/services/fin-ai-knowledge-generation.service";
import { toast } from "@/components/ui/toast";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { KnowledgeSyncStatusPanel } from "./knowledge-sync-status";
import {
  knowledgeSourceService,
  type SourcePageResponse,
  type SourceResponse,
  type SourceSyncStatus,
} from "@/services/knowledge-source.service";

interface KnowledgeViewProps {
  workspaceId?: string | null;
  citationCoverage: number;
  gapCount: number;
  gapRows: Array<{ topic: string; impact: string; queries: number }>;
  dataLoadFailed?: boolean;
  onSetupChanged?: () => void;
}

function formatRelativeTime(value?: string | null) {
  if (!value) return "Pending sync";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Unknown";
  const minutes = Math.max(0, Math.floor((Date.now() - date.getTime()) / 60_000));
  if (minutes < 2) return "Just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.floor(hours / 24)}d ago`;
}

function sourceStatus(source: SourceResponse): "Ready" | "Syncing" | "Warning" {
  if (source.syncStatus === "ACTIVE") return "Ready";
  return source.syncStatus === "BROKEN" ? "Warning" : "Syncing";
}

function sourceCount(generation: KnowledgeGeneration): number {
  const snapshots = Object.keys(generation.sourceSnapshots ?? {}).length;
  return snapshots || Object.keys(generation.documentVersions ?? {}).length;
}

function friendlyActor(actor?: string | null): string {
  if (!actor || actor === "knowledge-sync") return "Updated automatically";
  if (/^[0-9a-f]{8}-[0-9a-f-]{27,}$/i.test(actor)) return "Workspace administrator";
  return actor;
}

function changeSummary(generation: KnowledgeGeneration): string {
  const changes = generation.changes ?? [];
  if (changes.length === 0) return "Change details are unavailable for this earlier version.";
  const labels = { ADDED: "Added", UPDATED: "Updated", REMOVED: "Removed" } as const;
  if (changes.length === 1) return `${labels[changes[0].action]} “${changes[0].title}”`;
  const counts = changes.reduce<Record<string, number>>((result, change) => {
    result[change.action] = (result[change.action] ?? 0) + 1;
    return result;
  }, {});
  return (["ADDED", "UPDATED", "REMOVED"] as const)
    .filter((action) => counts[action])
    .map((action) => `${counts[action]} ${labels[action].toLowerCase()}`)
    .join(" · ");
}

function mergeGenerations(
  items: KnowledgeGeneration[],
  active: KnowledgeGeneration | null,
): KnowledgeGeneration[] {
  const merged = active ? [active, ...items.filter((item) => item.id !== active.id)] : items;
  return Array.from(new Map(merged.map((item) => [item.id, item])).values());
}

export function KnowledgeView({
  workspaceId,
  citationCoverage,
  gapCount,
  gapRows,
  dataLoadFailed,
  onSetupChanged,
}: KnowledgeViewProps) {
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const { can, canAccessRoute } = usePermissions();
  const canReleaseAgent = can(PERMISSIONS.automation.releaseAgent);
  const canAccessKnowledge = canAccessRoute("/dashboard/knowledge");
  const canViewKnowledgeAnalytics = can(PERMISSIONS.knowledge.viewAnalytics);
  const canAddKnowledge =
    can(PERMISSIONS.knowledge.manageSources) ||
    can(PERMISSIONS.knowledge.manageContent);
  const [searchTerm, setSearchTerm] = useState("");
  const [sourceQuery, setSourceQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [sourcePageIndex, setSourcePageIndex] = useState(0);
  const [sourcePage, setSourcePage] = useState<SourcePageResponse | null>(null);
  const [sourceLoading, setSourceLoading] = useState(true);
  const [sourceLoadFailed, setSourceLoadFailed] = useState(false);
  const [generations, setGenerations] = useState<KnowledgeGeneration[]>([]);
  const [generationLoading, setGenerationLoading] = useState(true);
  const [generationLoadingMore, setGenerationLoadingMore] = useState(false);
  const [generationNextCursor, setGenerationNextCursor] = useState<string | null>(null);
  const [generationHasMore, setGenerationHasMore] = useState(false);
  const [generationLoadFailed, setGenerationLoadFailed] = useState(false);
  const [knowledgeSyncStatus, setKnowledgeSyncStatus] = useState<KnowledgeSyncStatus | null>(null);
  const [knowledgeSyncLoading, setKnowledgeSyncLoading] = useState(true);
  const [knowledgeSyncing, setKnowledgeSyncing] = useState(false);
  const [loadedWorkspaceId, setLoadedWorkspaceId] = useState<string | null>(null);
  const [rollbackTarget, setRollbackTarget] = useState<KnowledgeGeneration | null>(null);
  const [detailGeneration, setDetailGeneration] = useState<KnowledgeGeneration | null>(null);
  const [rollbackReason, setRollbackReason] = useState("");
  const [rollbackSaving, setRollbackSaving] = useState(false);

  const loadGenerations = async () => {
    if (!workspaceId) return;
    setGenerationLoading(true);
    try {
      const [page, active, syncStatus] = await Promise.all([
        finAiKnowledgeGenerationService.list(5),
        finAiKnowledgeGenerationService.active(),
        finAiKnowledgeGenerationService.syncStatus().catch(() => null),
      ]);
      setGenerations(mergeGenerations(page.items, active));
      if (syncStatus) setKnowledgeSyncStatus(syncStatus);
      setGenerationNextCursor(page.nextCursor ?? null);
      setGenerationHasMore(page.hasMore);
      setLoadedWorkspaceId(workspaceId);
      setGenerationLoadFailed(false);
    } catch {
      setLoadedWorkspaceId(workspaceId);
      setGenerationLoadFailed(true);
    } finally {
      setGenerationLoading(false);
      setKnowledgeSyncLoading(false);
    }
  };

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    const controller = new AbortController();
    queueMicrotask(() => {
      if (!cancelled) setKnowledgeSyncLoading(true);
    });
    Promise.all([
      finAiKnowledgeGenerationService.list(5, null, controller.signal),
      finAiKnowledgeGenerationService.active(controller.signal),
      finAiKnowledgeGenerationService.syncStatus(controller.signal).catch(() => null),
    ])
      .then(([page, active, syncStatus]) => {
        if (cancelled) return;
        setGenerations(mergeGenerations(page.items, active));
        if (syncStatus) setKnowledgeSyncStatus(syncStatus);
        setGenerationNextCursor(page.nextCursor ?? null);
        setGenerationHasMore(page.hasMore);
        setLoadedWorkspaceId(workspaceId);
        setGenerationLoadFailed(false);
      })
      .catch(() => {
        if (cancelled) return;
        setLoadedWorkspaceId(workspaceId);
        setGenerationLoadFailed(true);
      })
      .finally(() => {
        if (!cancelled) {
          setGenerationLoading(false);
          setKnowledgeSyncLoading(false);
        }
      });
    return () => {
      cancelled = true;
      controller.abort();
    };
  }, [workspaceId]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setSourcePageIndex(0);
      setSourceQuery(searchTerm.trim());
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchTerm]);

  useEffect(() => {
    if (!workspaceId || !canAccessKnowledge) {
      setSourceLoading(false);
      setSourcePage(null);
      setSourceLoadFailed(false);
      return;
    }
    let cancelled = false;
    const controller = new AbortController();
    queueMicrotask(() => {
      if (cancelled) return;
      setSourceLoading(true);
      setSourcePage(null);
    });
    const syncStatus: SourceSyncStatus | undefined =
      statusFilter === "READY"
        ? "ACTIVE"
        : statusFilter === "Syncing"
          ? "UNVERIFIED"
          : statusFilter === "Warning"
            ? "BROKEN"
            : undefined;
    knowledgeSourceService
      .searchSources({
        q: sourceQuery || undefined,
        syncStatus,
        page: sourcePageIndex,
        size: 5,
        sort: "lastSyncedAt,desc",
        signal: controller.signal,
      })
      .then((result) => {
        if (cancelled) return;
        setSourcePage(result);
        setSourceLoadFailed(false);
      })
      .catch(() => {
        if (!cancelled) setSourceLoadFailed(true);
      })
      .finally(() => {
        if (!cancelled) setSourceLoading(false);
      });
    return () => {
      cancelled = true;
      controller.abort();
    };
  }, [sourcePageIndex, sourceQuery, statusFilter, workspaceId, canAccessKnowledge]);

  const visibleGenerations = useMemo(
    () => (loadedWorkspaceId === workspaceId ? generations : []),
    [generations, loadedWorkspaceId, workspaceId],
  );
  const isGenerationLoading = Boolean(workspaceId)
    && (generationLoading || loadedWorkspaceId !== workspaceId);

  const activeGeneration = useMemo(
    () => visibleGenerations.find((generation) => generation.status === "ACTIVE"),
    [visibleGenerations],
  );
  const orderedGenerations = useMemo(
    () =>
      [...visibleGenerations].sort((left, right) => {
        if (left.status === "ACTIVE") return -1;
        if (right.status === "ACTIVE") return 1;
        return (
          new Date(right.activatedAt || right.createdAt).getTime() -
          new Date(left.activatedAt || left.createdAt).getTime()
        );
      }),
    [visibleGenerations],
  );

  const activateGeneration = async () => {
    if (!rollbackTarget || !rollbackReason.trim()) return;
    setRollbackSaving(true);
    try {
      await finAiKnowledgeGenerationService.activate(rollbackTarget.id, rollbackReason.trim());
      toast.success(
        rollbackTarget.status === "RETIRED"
          ? "Previous content snapshot restored."
          : "Content snapshot is now active.",
      );
      setRollbackTarget(null);
      setRollbackReason("");
      await loadGenerations();
      onSetupChanged?.();
    } catch {
      toast.error("Could not activate this snapshot. Please try again.");
    } finally {
      setRollbackSaving(false);
    }
  };

  const resyncKnowledge = async () => {
    setKnowledgeSyncing(true);
    try {
      const result = await finAiKnowledgeGenerationService.resync();
      setKnowledgeSyncStatus(result.status);
      if (result.failures.length > 0) {
        toast.error(
          `${result.failures.length} ${result.failures.length === 1 ? "source could" : "sources could"} not be synced. Review the content and try again.`,
        );
      } else if (result.attempted === 0) {
        toast.success("Fin's help content is already up to date.");
      } else {
        toast.success(
          `${result.succeeded} content ${result.succeeded === 1 ? "update was" : "updates were"} synced.`,
        );
      }
      await loadGenerations();
      onSetupChanged?.();
    } catch {
      toast.error("Could not sync help content right now. Try again or check source status.");
    } finally {
      setKnowledgeSyncing(false);
    }
  };

  const loadMoreGenerations = async () => {
    if (!generationNextCursor || generationLoadingMore) return;
    setGenerationLoadingMore(true);
    try {
      const page = await finAiKnowledgeGenerationService.list(5, generationNextCursor);
      setGenerations((current) =>
        Array.from(new Map([...current, ...page.items].map((item) => [item.id, item])).values()),
      );
      setGenerationNextCursor(page.nextCursor ?? null);
      setGenerationHasMore(page.hasMore);
    } catch {
      toast.error("Older content snapshots could not be loaded.");
    } finally {
      setGenerationLoadingMore(false);
    }
  };

  const sourceRows = (sourcePage?.items ?? []).map((source) => ({
    id: source.id,
    contentId: source.lastContentId,
    name: source.name,
    type: source.connectorKind === "PDF_UPLOAD" ? "Document" : source.connectorKind === "WEBSITE_CRAWL" ? "Website" : "GitHub",
    updated: formatRelativeTime(source.lastSyncedAt),
    chunks: source.pendingChangeCount,
    status: sourceStatus(source),
    cited: source.defaultFinEnabled ? "Enabled" : "Disabled",
  }));

  const readyCount = knowledgeSyncStatus?.readySourceCount ?? sourcePage?.readySourceCount ?? 0;
  const expectedCount = knowledgeSyncStatus?.expectedSourceCount ?? sourcePage?.allSourceCount ?? 0;

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading via Standard AgentTabHeader */}
      <AgentTabHeader
        badgeText="Train Fin"
        title="Help content Fin uses"
        description="Manage the help articles, guides, and files Fin references when answering customer questions."
        extraActions={
          canAccessKnowledge ? (
            <Link
              href="/dashboard/knowledge"
              className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#12151C] px-3.5 text-xs font-medium text-[#D1D7E0] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer"
            >
              <span>Knowledge Hub</span>
              <ExternalLink className="h-3.5 w-3.5 text-[#8B93A1]" />
            </Link>
          ) : undefined
        }
        primaryAction={
          canAddKnowledge
            ? {
                label: "Connect source",
                icon: <Plus className="h-3.5 w-3.5" />,
                onClick: () => router.push("/dashboard/knowledge/sources/manage"),
              }
            : undefined
        }
      />

      {dataLoadFailed && (
        <div className="flex items-center gap-2.5 rounded-xl border border-amber-500/20 bg-amber-500/[0.06] px-4 py-3 text-xs text-amber-200">
          <AlertTriangle className="h-4 w-4 text-amber-300 shrink-0" />
          <span>Unable to refresh live numbers right now. Showing the latest available data.</span>
        </div>
      )}

      {/* Summary Cards */}
      <div className="grid gap-4 sm:grid-cols-3">
        <div className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
          <div className="text-xs text-[#8B93A1]">Active help sources</div>
          <div className="mt-2 text-2xl font-semibold tracking-tight text-[#F5F6F8] tabular-nums">
            {readyCount}{" "}
            <span className="text-xs font-normal text-[#8B93A1]">
              / {expectedCount} {expectedCount === 1 ? "source" : "sources"}
            </span>
          </div>
          <div className={`mt-2 text-xs ${knowledgeSyncStatus && !knowledgeSyncStatus.freshnessVerified ? "text-amber-300" : "text-emerald-400/90"}`}>
            {knowledgeSyncStatus && !knowledgeSyncStatus.freshnessVerified
              ? "Some updated content is waiting to sync"
              : "Up to date for customer replies"}
          </div>
        </div>

        <div className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
          <div className="text-xs text-[#8B93A1]">Cited replies</div>
          <div className="mt-2 text-2xl font-semibold tracking-tight text-[#F5F6F8] tabular-nums">
            {canViewKnowledgeAnalytics ? `${citationCoverage}%` : "—"}
          </div>
          <div className="mt-2 text-xs text-[#8B93A1]">
            {canViewKnowledgeAnalytics
              ? "Answers supported by your help articles"
              : "Requires Knowledge analytics permission"}
          </div>
        </div>

        <div className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
          <div className="text-xs text-[#8B93A1]">Unanswered questions</div>
          <div className="mt-2 text-2xl font-semibold tracking-tight text-[#F5F6F8] tabular-nums">
            {canAccessKnowledge ? gapCount : "—"}
          </div>
          <div className={`mt-2 text-xs ${!canAccessKnowledge ? "text-[#8B93A1]" : gapCount > 0 ? "text-amber-300" : "text-emerald-400/90"}`}>
            {!canAccessKnowledge
              ? "Requires Knowledge access"
              : gapCount > 0
                ? "Customer topics needing extra help content"
                : "All recent customer topics are covered"}
          </div>
        </div>
      </div>

      {/* Published Content Snapshots */}
      <section className="overflow-hidden rounded-xl border border-white/[0.07] bg-[#12151C]">
        <div className="flex flex-col gap-3 border-b border-white/[0.06] px-5 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div className="flex items-center gap-2 text-sm font-medium text-[#F5F6F8]">
              <History className="h-4 w-4 text-[#8B93A1]" />
              <span>Published content snapshots</span>
            </div>
            <p className="mt-1 text-xs text-[#8B93A1]">
              See which help content Fin is currently using and restore an earlier snapshot anytime.
            </p>
          </div>
          {activeGeneration && (
            <div className="inline-flex w-fit items-center gap-2 rounded-full border border-emerald-500/20 bg-emerald-500/10 px-3 py-1 text-xs font-medium text-emerald-300">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              Fin is using {sourceCount(activeGeneration)} {sourceCount(activeGeneration) === 1 ? "source" : "sources"}
            </div>
          )}
        </div>

        <KnowledgeSyncStatusPanel
          status={knowledgeSyncStatus}
          loading={knowledgeSyncLoading}
          syncing={knowledgeSyncing}
          canSync={canReleaseAgent}
          onSync={() => void resyncKnowledge()}
        />

        {!workspaceId ? (
          <div className="px-5 py-10 text-center">
            <CircleHelp className="mx-auto h-5 w-5 text-[#8B93A1]" />
            <p className="mt-2 text-sm font-medium text-[#F5F6F8]">Select a workspace</p>
            <p className="mt-1 text-xs text-[#8B93A1]">Content snapshots belong to a workspace and cannot be loaded without one.</p>
          </div>
        ) : isGenerationLoading ? (
          <div className="flex items-center justify-center gap-2 px-5 py-12 text-xs text-[#8B93A1]">
            <Loader2 className="h-4 w-4 animate-spin text-[#DCE6F2]" /> Loading content history…
          </div>
        ) : generationLoadFailed ? (
          <div className="flex items-center justify-between gap-4 px-5 py-8">
            <div className="flex items-center gap-2 text-xs text-amber-200">
              <AlertTriangle className="h-4 w-4 text-amber-300 shrink-0" /> Content history is temporarily unavailable.
            </div>
            <button
              type="button"
              onClick={() => void loadGenerations()}
              className="rounded-lg border border-white/[0.08] bg-[#161922] px-3 py-1.5 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-white/[0.16] hover:bg-[#191E28] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              Try again
            </button>
          </div>
        ) : visibleGenerations.length === 0 ? (
          <div className="px-5 py-10 text-center">
            <Clock className="mx-auto h-5 w-5 text-[#8B93A1]" />
            <p className="mt-2 text-sm font-medium text-[#F5F6F8]">No content snapshots yet</p>
            <p className="mt-1 text-xs text-[#8B93A1]">Publish a help source to create Fin&apos;s first active snapshot.</p>
          </div>
        ) : (
          <div className="divide-y divide-white/[0.06]">
            {orderedGenerations.map((generation, index) => {
              const isActive = generation.status === "ACTIVE";
              const canActivate =
                canReleaseAgent &&
                (generation.status === "RETIRED" || generation.status === "VALIDATED");
              const snapshots = Object.values(generation.sourceSnapshots ?? {});
              return (
                <article
                  key={generation.id}
                  className={`group grid grid-cols-[24px_1fr] gap-3 px-5 py-4 transition-colors duration-150 ease-out sm:grid-cols-[28px_1fr_auto] sm:items-center ${
                    isActive
                      ? "bg-[#161922]"
                      : "hover:bg-[#161922]/60"
                  }`}
                >
                  <div className="relative flex h-full min-h-12 justify-center">
                    {index < orderedGenerations.length - 1 && (
                      <span className="absolute top-6 -bottom-7 w-px bg-white/[0.07]" />
                    )}
                    <span
                      className={`relative z-10 mt-1 flex h-5 w-5 items-center justify-center rounded-full border ${
                        isActive
                          ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400"
                          : "border-white/[0.1] bg-[#12151C] text-[#8B93A1]"
                      }`}
                    >
                      {isActive ? (
                        <CheckCircle2 className="h-3 w-3 text-emerald-400" />
                      ) : (
                        <Clock className="h-3 w-3 text-[#8B93A1]" />
                      )}
                    </span>
                  </div>

                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => setDetailGeneration(generation)}
                        className="rounded text-left text-sm font-medium text-[#F5F6F8] transition-colors hover:text-white cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                        aria-label={`View details for ${isActive ? "current help content" : "earlier snapshot"}`}
                      >
                        {isActive ? "Current help content" : "Earlier snapshot"}
                      </button>
                      <span
                        className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                          isActive
                            ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                            : generation.status === "FAILED"
                            ? "border-rose-500/20 bg-rose-500/10 text-rose-300"
                            : "border-white/[0.08] bg-[#12151C] text-[#9BA3B2]"
                        }`}
                      >
                        {isActive ? "Active" : generation.status === "FAILED" ? "Needs attention" : "Saved"}
                      </span>
                      <span className="text-[11px] text-[#8B93A1]">
                        {sourceCount(generation)} {sourceCount(generation) === 1 ? "source" : "sources"}
                      </span>
                    </div>

                    <div className="mt-1.5 flex flex-wrap gap-x-4 gap-y-1 text-[11px] text-[#8B93A1]">
                      <span>{formatWorkspaceTimestamp(generation.activatedAt || generation.createdAt, timezone)}</span>
                      <span>{friendlyActor(generation.activatedBy || generation.createdBy)}</span>
                    </div>
                    <p className="mt-2 text-xs text-[#B5BBC5]">{changeSummary(generation)}</p>
                    {snapshots.length > 0 ? (
                      <div className="mt-2 flex flex-wrap gap-1.5">
                        {snapshots.slice(0, 3).map((source) =>
                          source.sourceContentId ? (
                            <Link
                              key={source.documentId}
                              href={`/dashboard/knowledge/contents/${source.sourceContentId}`}
                              title={`Open ${source.title}`}
                              className="max-w-56 truncate rounded-md border border-white/[0.07] bg-[#0B0D12] px-2.5 py-1 text-[11px] text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-white/[0.15] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                            >
                              {source.title}
                            </Link>
                          ) : (
                            <span
                              key={source.documentId}
                              className="max-w-56 truncate rounded-md border border-white/[0.07] bg-[#0B0D12] px-2.5 py-1 text-[11px] text-[#8B93A1]"
                            >
                              {source.title}
                            </span>
                          ),
                        )}
                        {snapshots.length > 3 && (
                          <span className="rounded-md border border-white/[0.07] bg-[#0B0D12] px-2.5 py-1 text-[11px] text-[#8B93A1]">
                            +{snapshots.length - 3} more
                          </span>
                        )}
                      </div>
                    ) : (
                      <p className="mt-2 text-[11px] text-[#8B93A1]">Source titles were not saved for this earlier snapshot.</p>
                    )}
                  </div>

                  {canActivate && (
                    <button
                      type="button"
                      onClick={() => {
                        setRollbackTarget(generation);
                        setRollbackReason("");
                      }}
                      className="col-start-2 mt-2 inline-flex h-8 w-fit items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#12151C] px-3 text-xs font-medium text-[#D1D7E0] transition-colors duration-150 ease-out hover:border-white/[0.16] hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] sm:col-start-3 sm:row-start-1 sm:mt-0"
                    >
                      <RotateCcw className="h-3.5 w-3.5 text-[#8B93A1]" />
                      <span>{generation.status === "RETIRED" ? "Restore snapshot" : "Use snapshot"}</span>
                    </button>
                  )}
                </article>
              );
            })}
            {generationHasMore && (
              <div className="flex justify-center px-5 py-3">
                <button
                  type="button"
                  onClick={() => void loadMoreGenerations()}
                  disabled={generationLoadingMore}
                  className="inline-flex h-8 items-center gap-2 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs font-medium text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-white/[0.16] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-60 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                >
                  {generationLoadingMore && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  Show older snapshots
                </button>
              </div>
            )}
          </div>
        )}
      </section>

      {/* Sources Table */}
      <section className="overflow-hidden rounded-xl border border-white/[0.07] bg-[#12151C]">
        <div className="flex flex-col gap-3 border-b border-white/[0.06] p-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-2">
            <FileText className="h-4 w-4 text-[#8B93A1]" />
            <h2 className="text-sm font-medium text-[#F5F6F8]">Connected sources</h2>
            <span className="text-xs text-[#8B93A1]">({sourcePage?.totalElements ?? 0})</span>
          </div>

          <div className="flex items-center gap-2">
            <div className="flex h-9 items-center gap-2 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs text-[#B5BBC5] transition-colors duration-150 ease-out focus-within:border-white/[0.18]">
              <Search className="h-3.5 w-3.5 text-[#8B93A1] shrink-0" />
              <input
                type="text"
                placeholder="Search sources..."
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                className="w-36 sm:w-44 bg-transparent text-xs text-[#F5F6F8] placeholder-[#8B93A1] outline-none"
              />
            </div>

            <select
              value={statusFilter}
              onChange={(e) => {
                setSourcePageIndex(0);
                setStatusFilter(e.target.value);
              }}
              aria-label="Filter status"
              className="h-9 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-white/[0.16] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              <option value="ALL" className="bg-[#12151C] text-[#F5F6F8]">All statuses</option>
              <option value="READY" className="bg-[#12151C] text-[#F5F6F8]">Ready</option>
              <option value="Syncing" className="bg-[#12151C] text-[#F5F6F8]">Updating</option>
              <option value="Warning" className="bg-[#12151C] text-[#F5F6F8]">Needs attention</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-180 text-left text-xs sm:text-sm">
            <thead className="bg-[#0B0D12]/80 text-xs text-[#8B93A1] border-b border-white/[0.06]">
              <tr>
                <th className="px-5 py-3 font-medium">Source</th>
                <th className="px-4 py-3 font-medium">Last updated</th>
                <th className="px-4 py-3 font-medium">Pending updates</th>
                <th className="px-4 py-3 font-medium">Status</th>
                <th className="px-4 py-3 font-medium">Used by Fin</th>
                <th className="px-5 py-3 text-right font-medium" />
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.06]">
              {sourceRows.map((source) => (
                <tr key={source.id} className="hover:bg-[#161922] transition-colors duration-150 ease-out">
                  <td className="px-5 py-3.5">
                    <div className="font-medium text-[#F5F6F8] text-xs sm:text-sm">{source.name}</div>
                    <div className="mt-0.5 text-xs text-[#8B93A1]">{source.type}</div>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">{source.updated}</td>
                  <td className="px-4 py-3.5 text-[#8B93A1] text-xs tabular-nums">
                    {source.chunks > 0 ? `${source.chunks} waiting` : "Up to date"}
                  </td>
                  <td className="px-4 py-3.5">
                    <span
                      className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                        source.status === "Ready"
                          ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                          : source.status === "Warning"
                          ? "border-rose-500/20 bg-rose-500/10 text-rose-300"
                          : "border-amber-500/20 bg-amber-500/10 text-amber-200"
                      }`}
                    >
                      {source.status === "Ready"
                        ? "Ready"
                        : source.status === "Warning"
                        ? "Needs attention"
                        : "Updating"}
                    </span>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">
                    {source.cited === "Enabled" ? "Active" : "Paused"}
                  </td>
                  <td className="px-5 py-3.5 text-right">
                    <Link
                      href={source.contentId ? `/dashboard/knowledge/contents/${source.contentId}` : "/dashboard/knowledge/sources"}
                      className="inline-flex items-center text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] rounded px-1.5 py-0.5 cursor-pointer"
                    >
                      Details →
                    </Link>
                  </td>
                </tr>
              ))}
              {!sourceLoading && !sourceLoadFailed && sourceRows.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-5 py-10 text-center text-xs text-[#8B93A1]">
                    {canAccessKnowledge
                      ? "No help sources match these filters."
                      : "Knowledge access is required to view connected sources."}
                  </td>
                </tr>
              )}
              {sourceLoading && (
                <tr>
                  <td colSpan={6} className="px-5 py-10 text-center text-xs text-[#8B93A1]">
                    <span className="inline-flex items-center gap-2">
                      <Loader2 className="h-4 w-4 animate-spin text-[#DCE6F2]" /> Loading sources…
                    </span>
                  </td>
                </tr>
              )}
              {sourceLoadFailed && !sourceLoading && (
                <tr>
                  <td colSpan={6} className="px-5 py-10 text-center text-xs text-amber-200">
                    Connected sources are temporarily unavailable.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
        {(sourcePage?.totalPages ?? 0) > 1 && (
          <div className="flex items-center justify-between border-t border-white/[0.06] px-5 py-3 text-xs text-[#8B93A1]">
            <span>
              Page {(sourcePage?.page ?? 0) + 1} of {sourcePage?.totalPages ?? 1}
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={sourcePageIndex === 0 || sourceLoading}
                onClick={() => setSourcePageIndex((page) => Math.max(0, page - 1))}
                className="h-8 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 font-medium text-[#B5BBC5] hover:border-white/[0.16] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                Previous
              </button>
              <button
                type="button"
                disabled={sourcePageIndex + 1 >= (sourcePage?.totalPages ?? 0) || sourceLoading}
                onClick={() => setSourcePageIndex((page) => page + 1)}
                className="h-8 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 font-medium text-[#B5BBC5] hover:border-white/[0.16] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </section>

      {/* Unanswered Customer Questions */}
      <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6">
        <div className="flex items-start justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-sm font-medium text-[#F5F6F8]">
              <CircleHelp className="h-4 w-4 text-[#8B93A1]" />
              <span>Questions Fin couldn&apos;t answer</span>
            </div>
            <p className="mt-1 text-xs text-[#8B93A1]">
              Topics customers asked about where Fin did not have enough help content to reply.
            </p>
          </div>
          <Link
            href="/dashboard/knowledge/gap-suggestions"
            className="text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] rounded px-1.5 py-1 shrink-0"
          >
            View all topics
          </Link>
        </div>

        <div className="mt-4 grid gap-3.5 md:grid-cols-3">
          {gapRows.map((gap) => (
            <div
              key={gap.topic}
              className="rounded-lg border border-white/[0.06] bg-[#161922]/70 p-4 flex flex-col justify-between transition-colors duration-150 ease-out hover:border-white/[0.12] hover:bg-[#161922]"
            >
              <div>
                <span className="inline-flex items-center rounded-full border border-amber-500/20 bg-amber-500/10 px-2.5 py-0.5 text-[11px] font-medium text-amber-300">
                  {gap.impact}
                </span>
                <div className="mt-2.5 text-xs sm:text-sm font-medium text-[#F5F6F8]">{gap.topic}</div>
                <div className="mt-1 text-xs text-[#8B93A1]">
                  {gap.queries} customer {gap.queries === 1 ? "question" : "questions"}
                </div>
              </div>

              <Link
                href="/dashboard/knowledge/contents"
                className="mt-3 text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] rounded text-left"
              >
                Write help article →
              </Link>
            </div>
          ))}
        </div>
      </section>

      <ConfirmationModal
        open={rollbackTarget !== null}
        onCancel={() => {
          if (rollbackSaving) return;
          setRollbackTarget(null);
          setRollbackReason("");
        }}
        onConfirm={() => void activateGeneration()}
        title={rollbackTarget?.status === "RETIRED" ? "Restore earlier snapshot" : "Use this content snapshot"}
        description={
          <p>
            Fin will use {rollbackTarget ? sourceCount(rollbackTarget) : 0} help sources from this snapshot for new customer conversations. Your current snapshot will stay saved in history.
          </p>
        }
        type="warning"
        confirmText={rollbackTarget?.status === "RETIRED" ? "Restore snapshot" : "Use snapshot"}
        loading={rollbackSaving}
        disabled={!rollbackReason.trim()}
        extraContent={
          <label className="block">
            <span className="mb-1.5 block text-xs font-medium text-[#DCE6F2]">Note for your team</span>
            <textarea
              value={rollbackReason}
              onChange={(event) => setRollbackReason(event.target.value)}
              maxLength={500}
              rows={3}
              placeholder="Example: Switched back before updating our return policy"
              className="w-full resize-none rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 py-2 text-xs text-[#F5F6F8] outline-none transition-colors duration-150 ease-out placeholder:text-[#8B93A1] hover:border-white/[0.16] focus-visible:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
            />
          </label>
        }
      />

      {detailGeneration && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
          role="dialog"
          aria-modal="true"
          aria-labelledby="knowledge-version-detail-title"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setDetailGeneration(null);
          }}
        >
          <div className="max-h-[85vh] w-full max-w-2xl overflow-y-auto rounded-xl border border-white/[0.1] bg-[#12151C] shadow-2xl">
            <div className="sticky top-0 flex items-start justify-between gap-4 border-b border-white/[0.06] bg-[#12151C] px-5 py-4">
              <div>
                <div className="flex items-center gap-2">
                  <History className="h-4 w-4 text-[#8B93A1]" />
                  <h2 id="knowledge-version-detail-title" className="text-base font-medium text-[#F5F6F8]">
                    Snapshot details
                  </h2>
                </div>
                <p className="mt-1 text-xs text-[#8B93A1]">
                  Review which help articles changed and what Fin used in this snapshot.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setDetailGeneration(null)}
                aria-label="Close snapshot details"
                className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="space-y-5 p-5">
              <dl className="grid gap-3 rounded-lg border border-white/[0.07] bg-[#0B0D12] p-4 sm:grid-cols-2">
                <div>
                  <dt className="text-[11px] font-medium text-[#8B93A1]">Status</dt>
                  <dd className="mt-1 text-sm font-medium text-[#F5F6F8]">
                    {detailGeneration.status === "ACTIVE"
                      ? "Currently active"
                      : detailGeneration.status === "RETIRED"
                      ? "Saved earlier snapshot"
                      : detailGeneration.status === "VALIDATED"
                      ? "Ready to use"
                      : "Needs attention"}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium text-[#8B93A1]">Updated at</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">
                    {formatWorkspaceTimestamp(detailGeneration.activatedAt || detailGeneration.createdAt, timezone)}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium text-[#8B93A1]">Updated by</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">
                    {friendlyActor(detailGeneration.activatedBy || detailGeneration.createdBy)}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium text-[#8B93A1]">Sources included</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">{sourceCount(detailGeneration)}</dd>
                </div>
              </dl>

              <div>
                <h3 className="text-xs font-medium text-[#8B93A1]">Team note</h3>
                <p className="mt-2 rounded-lg border border-white/[0.07] bg-[#0B0D12] p-3 text-sm text-[#DCE6F2]">
                  {detailGeneration.reason?.trim() || "No note was recorded for this automatic update."}
                </p>
              </div>

              <div>
                <h3 className="text-xs font-medium text-[#8B93A1]">What changed</h3>
                <div className="mt-2 space-y-2">
                  {(detailGeneration.changes ?? []).length > 0 ? (
                    detailGeneration.changes.map((change) => (
                      <div
                        key={`${change.documentId}-${change.action}`}
                        className="flex items-center justify-between gap-3 rounded-lg border border-white/[0.07] bg-[#0B0D12] px-3 py-2.5"
                      >
                        <div className="min-w-0">
                          <p className="truncate text-sm font-medium text-[#F5F6F8]">{change.title}</p>
                          <p className="mt-0.5 text-xs text-[#8B93A1]">Help source</p>
                        </div>
                        <span className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                          change.action === "ADDED"
                            ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                            : change.action === "REMOVED"
                              ? "border-rose-500/20 bg-rose-500/10 text-rose-300"
                              : "border-amber-500/20 bg-amber-500/10 text-amber-300"
                        }`}>
                          {change.action === "ADDED" ? "Added" : change.action === "REMOVED" ? "Removed" : "Updated"}
                        </span>
                      </div>
                    ))
                  ) : (
                    <p className="rounded-lg border border-white/[0.07] bg-[#0B0D12] p-3 text-xs text-[#8B93A1]">
                      Detailed changes were not saved for this earlier snapshot.
                    </p>
                  )}
                </div>
              </div>

              <div>
                <h3 className="text-xs font-medium text-[#8B93A1]">Help sources</h3>
                <div className="mt-2 flex flex-wrap gap-2">
                  {Object.values(detailGeneration.sourceSnapshots ?? {}).map((source) =>
                    source.sourceContentId ? (
                      <Link
                        key={source.documentId}
                        href={`/dashboard/knowledge/contents/${source.sourceContentId}`}
                        className="rounded-lg border border-white/[0.07] bg-[#0B0D12] px-3 py-2 text-xs text-[#B5BBC5] hover:border-white/[0.15] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                      >
                        {source.title} ↗
                      </Link>
                    ) : (
                      <span key={source.documentId} className="rounded-lg border border-white/[0.07] bg-[#0B0D12] px-3 py-2 text-xs text-[#8B93A1]">
                        {source.title}
                      </span>
                    ),
                  )}
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
