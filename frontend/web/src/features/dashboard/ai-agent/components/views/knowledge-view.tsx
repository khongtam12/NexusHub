"use client";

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
  GitCommitHorizontal,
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
}: KnowledgeViewProps) {
  const router = useRouter();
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
    if (!workspaceId) return;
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
  }, [sourcePageIndex, sourceQuery, statusFilter, workspaceId]);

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
          ? "Previous knowledge version restored."
          : "Knowledge version is now active.",
      );
      setRollbackTarget(null);
      setRollbackReason("");
      await loadGenerations();
    } catch {
      toast.error("The knowledge version could not be activated.");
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
          `${result.failures.length} ${result.failures.length === 1 ? "source could" : "sources could"} not be synced. Review the source content and try again.`,
        );
      } else if (result.attempted === 0) {
        toast.success("AI knowledge is already current.");
      } else {
        toast.success(
          `${result.succeeded} knowledge ${result.succeeded === 1 ? "update was" : "updates were"} synced.`,
        );
      }
      await loadGenerations();
    } catch {
      toast.error("AI knowledge could not be synced. Try again or review the source status.");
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
      toast.error("Older knowledge versions could not be loaded.");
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

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading via Standard AgentTabHeader */}
      <AgentTabHeader
        badgeText="Knowledge Readiness"
        title="Agent Knowledge Sources"
        description="Monitor ground-truth source quality and detected knowledge gaps. The agent relies exclusively on verified documents."
        extraActions={
          <Link
            href="/dashboard/knowledge"
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer"
          >
            <span>Knowledge Hub</span>
            <ExternalLink className="h-3.5 w-3.5 text-[#8B93A1]" />
          </Link>
        }
        primaryAction={{
          label: "Add Source",
          icon: <Plus className="h-3.5 w-3.5" />,
          onClick: () => router.push("/dashboard/knowledge/sources/manage"),
        }}
      />

      {dataLoadFailed && (
        <div className="flex items-center gap-2.5 rounded-lg border border-amber-500/25 bg-amber-500/10 px-4 py-3 text-xs text-amber-300">
          <AlertTriangle className="h-4 w-4 text-amber-400 shrink-0" />
          <span>Realtime knowledge backend unreachable. Displaying cached demonstration metrics.</span>
        </div>
      )}

      {/* Metric Cards - Informational / Static Cards */}
      <div className="grid gap-4 sm:grid-cols-3">
        <div className="rounded-lg border border-[#242A35] bg-[#141820] p-5">
          <div className="text-xs font-medium text-[#8B93A1]">Ready Sources</div>
          <div className="mt-2 text-2xl font-bold tracking-tight text-[#F5F6F8]">
            {knowledgeSyncStatus?.readySourceCount ?? sourcePage?.readySourceCount ?? 0}{" "}
            <span className="text-xs font-normal text-[#8B93A1]">
              / {knowledgeSyncStatus?.expectedSourceCount ?? sourcePage?.allSourceCount ?? 0} sources
            </span>
          </div>
          <div className={`mt-2 text-xs font-medium ${knowledgeSyncStatus && !knowledgeSyncStatus.freshnessVerified ? "text-amber-400" : "text-emerald-400"}`}>
            {knowledgeSyncStatus && !knowledgeSyncStatus.freshnessVerified
              ? "Some published sources need to be synced"
              : "Indexed and ready for grounding"}
          </div>
        </div>

        <div className="rounded-lg border border-[#242A35] bg-[#141820] p-5">
          <div className="text-xs font-medium text-[#8B93A1]">Citation Groundedness</div>
          <div className="mt-2 text-2xl font-bold tracking-tight text-[#F5F6F8]">{citationCoverage}%</div>
          <div className="mt-2 text-xs text-[#8B93A1]">Responses backed by primary reference</div>
        </div>

        <div className="rounded-lg border border-[#242A35] bg-[#141820] p-5">
          <div className="text-xs font-medium text-[#8B93A1]">Knowledge Gaps</div>
          <div className="mt-2 text-2xl font-bold tracking-tight text-[#F5F6F8]">{gapCount}</div>
          <div className="mt-2 text-xs font-medium text-amber-400">Missing content topics detected</div>
        </div>
      </div>

      {/* Tenant-facing knowledge versions */}
      <section className="overflow-hidden rounded-lg border border-[#242A35] bg-[#141820]">
        <div className="flex flex-col gap-3 border-b border-[#242A35] px-5 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div className="flex items-center gap-2 text-sm font-semibold text-[#F5F6F8]">
              <History className="h-4 w-4 text-[#DCE6F2]" />
              <span>AI knowledge versions</span>
            </div>
            <p className="mt-1 text-xs text-[#8B93A1]">
              See which sources the AI currently uses and restore an earlier set if a content update causes problems.
            </p>
          </div>
          {activeGeneration && (
            <div className="inline-flex w-fit items-center gap-2 rounded-full border border-emerald-500/25 bg-emerald-500/10 px-3 py-1.5 text-xs font-medium text-emerald-400">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              AI is using {sourceCount(activeGeneration)} {sourceCount(activeGeneration) === 1 ? "source" : "sources"}
            </div>
          )}
        </div>

        <KnowledgeSyncStatusPanel
          status={knowledgeSyncStatus}
          loading={knowledgeSyncLoading}
          syncing={knowledgeSyncing}
          onSync={() => void resyncKnowledge()}
        />

        {!workspaceId ? (
          <div className="px-5 py-10 text-center">
            <CircleHelp className="mx-auto h-5 w-5 text-[#8B93A1]" />
            <p className="mt-2 text-sm font-medium text-[#F5F6F8]">Select a workspace</p>
            <p className="mt-1 text-xs text-[#8B93A1]">Knowledge versions belong to a workspace and cannot be loaded without one.</p>
          </div>
        ) : isGenerationLoading ? (
          <div className="flex items-center justify-center gap-2 px-5 py-12 text-xs text-[#8B93A1]">
            <Loader2 className="h-4 w-4 animate-spin text-[#DCE6F2]" /> Loading release history…
          </div>
        ) : generationLoadFailed ? (
          <div className="flex items-center justify-between gap-4 px-5 py-8">
            <div className="flex items-center gap-2 text-xs text-amber-300">
              <AlertTriangle className="h-4 w-4 text-amber-400 shrink-0" /> Release history is temporarily unavailable.
            </div>
            <button
              type="button"
              onClick={() => void loadGenerations()}
              className="rounded-lg border border-[#242A35] bg-[#141820] px-3 py-1.5 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              Try again
            </button>
          </div>
        ) : visibleGenerations.length === 0 ? (
          <div className="px-5 py-10 text-center">
            <GitCommitHorizontal className="mx-auto h-5 w-5 text-[#8B93A1]" />
            <p className="mt-2 text-sm font-medium text-[#F5F6F8]">No knowledge version yet</p>
            <p className="mt-1 text-xs text-[#8B93A1]">Publish a knowledge source to create the first version used by AI.</p>
          </div>
        ) : (
          <div className="divide-y divide-[#242A35]">
            {orderedGenerations.map((generation, index) => {
              const isActive = generation.status === "ACTIVE";
              const canActivate = generation.status === "RETIRED" || generation.status === "VALIDATED";
              const snapshots = Object.values(generation.sourceSnapshots ?? {});
              return (
                <article
                  key={generation.id}
                  className={`group grid grid-cols-[24px_1fr] gap-3 px-5 py-4 transition-colors duration-150 ease-out sm:grid-cols-[28px_1fr_auto] sm:items-center ${
                    isActive
                      ? "bg-[#191E28] ring-1 ring-inset ring-emerald-500/20"
                      : "hover:bg-[#191E28]"
                  }`}
                >
                  <div className="relative flex h-full min-h-12 justify-center">
                    {index < orderedGenerations.length - 1 && (
                      <span className="absolute top-6 -bottom-7 w-px bg-[#242A35]" />
                    )}
                    <span
                      className={`relative z-10 mt-1 flex h-5 w-5 items-center justify-center rounded-full border ${
                        isActive
                          ? "border-emerald-500/40 bg-emerald-500/10 text-emerald-400"
                          : "border-[#343D4C] bg-[#141820] text-[#8B93A1]"
                      }`}
                    >
                      {isActive ? (
                        <CheckCircle2 className="h-3 w-3 text-emerald-400" />
                      ) : (
                        <GitCommitHorizontal className="h-3 w-3 text-[#8B93A1]" />
                      )}
                    </span>
                  </div>

                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => setDetailGeneration(generation)}
                        className="rounded text-left text-sm font-semibold text-[#F5F6F8] transition-colors hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                        aria-label={`View audit details for ${isActive ? "current knowledge" : "previous knowledge version"}`}
                      >
                        {isActive ? "Current knowledge" : "Previous knowledge version"}
                      </button>
                      <span
                        className={`rounded-md border px-2 py-0.5 text-[10px] font-semibold tracking-wide ${
                          isActive
                            ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-400"
                            : generation.status === "FAILED"
                            ? "border-rose-500/25 bg-rose-500/10 text-rose-400"
                            : "border-[#242A35] bg-[#141820] text-[#8B93A1]"
                        }`}
                      >
                        {isActive ? "IN USE" : generation.status === "FAILED" ? "FAILED" : "AVAILABLE TO RESTORE"}
                      </span>
                      <span className="text-[11px] text-[#8B93A1]">
                        {sourceCount(generation)} {sourceCount(generation) === 1 ? "knowledge source" : "knowledge sources"}
                      </span>
                    </div>

                    <div className="mt-1.5 flex flex-wrap gap-x-4 gap-y-1 text-[11px] text-[#8B93A1]">
                      <span>{new Date(generation.activatedAt || generation.createdAt).toLocaleString()}</span>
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
                              className="max-w-56 truncate rounded-md border border-[#242A35] bg-[#0B0D12] px-2 py-1 text-[11px] text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-1 focus-visible:ring-offset-[#141820]"
                            >
                              {source.title}
                            </Link>
                          ) : (
                            <span
                              key={source.documentId}
                              className="max-w-56 truncate rounded-md border border-[#242A35] bg-[#0B0D12] px-2 py-1 text-[11px] text-[#8B93A1]"
                            >
                              {source.title}
                            </span>
                          ),
                        )}
                        {snapshots.length > 3 && (
                          <span className="rounded-md border border-[#242A35] bg-[#0B0D12] px-2 py-1 text-[11px] text-[#8B93A1]">
                            +{snapshots.length - 3} more
                          </span>
                        )}
                      </div>
                    ) : (
                      <p className="mt-2 text-[11px] text-[#8B93A1]">Source names were not recorded for this earlier version.</p>
                    )}
                  </div>

                  {canActivate && (
                    <button
                      type="button"
                      onClick={() => {
                        setRollbackTarget(generation);
                        setRollbackReason("");
                      }}
                      className="col-start-2 mt-2 inline-flex h-8 w-fit items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-1 focus-visible:ring-offset-[#141820] sm:col-start-3 sm:row-start-1 sm:mt-0"
                    >
                      <RotateCcw className="h-3.5 w-3.5 text-[#8B93A1]" />
                      <span>{generation.status === "RETIRED" ? "Restore version" : "Use this version"}</span>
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
                  className="inline-flex h-8 items-center gap-2 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs font-medium text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                >
                  {generationLoadingMore && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  Load older versions
                </button>
              </div>
            )}
          </div>
        )}
      </section>

      {/* Sources Table */}
      <section className="overflow-hidden rounded-lg border border-[#242A35] bg-[#141820]">
        <div className="flex flex-col gap-3 border-b border-[#242A35] p-4 sm:flex-row sm:items-center sm:justify-between bg-[#141820]">
          <div className="flex items-center gap-2">
            <FileText className="h-4 w-4 text-[#DCE6F2]" />
            <h2 className="text-sm font-semibold text-[#F5F6F8]">Connected Sources</h2>
            <span className="text-xs text-[#8B93A1]">({sourcePage?.totalElements ?? 0})</span>
          </div>

          <div className="flex items-center gap-2">
            <div className="flex h-9 items-center gap-2 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-[#B5BBC5] transition-colors duration-150 ease-out focus-within:border-[#343D4C] focus-within:ring-1 focus-within:ring-[#DCE6F2]/30">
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
              className="h-9 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              <option value="ALL" className="bg-[#141820] text-[#F5F6F8]">All statuses</option>
              <option value="READY" className="bg-[#141820] text-[#F5F6F8]">Ready</option>
              <option value="Syncing" className="bg-[#141820] text-[#F5F6F8]">Syncing</option>
              <option value="Warning" className="bg-[#141820] text-[#F5F6F8]">Warning</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-180 text-left text-xs sm:text-sm">
            <thead className="bg-[#0B0D12] text-xs font-semibold text-[#8B93A1] border-b border-[#242A35]">
              <tr>
                <th className="px-5 py-3 font-medium">Source</th>
                <th className="px-4 py-3 font-medium">Last Synced</th>
                <th className="px-4 py-3 font-medium">Pending Chunks</th>
                <th className="px-4 py-3 font-medium">Status</th>
                <th className="px-4 py-3 font-medium">Usage</th>
                <th className="px-5 py-3 text-right font-medium" />
              </tr>
            </thead>
            <tbody className="divide-y divide-[#242A35]">
              {sourceRows.map((source) => (
                <tr key={source.id} className="hover:bg-[#191E28] transition-colors duration-150 ease-out">
                  <td className="px-5 py-3.5">
                    <div className="font-medium text-[#F5F6F8] text-xs sm:text-sm">{source.name}</div>
                    <div className="mt-0.5 text-xs text-[#8B93A1]">{source.type}</div>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">{source.updated}</td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] font-mono text-xs">{source.chunks}</td>
                  <td className="px-4 py-3.5">
                    <span
                      className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-medium ${
                        source.status === "Ready"
                          ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-400"
                          : source.status === "Warning"
                          ? "border-rose-500/25 bg-rose-500/10 text-rose-400"
                          : "border-amber-500/25 bg-amber-500/10 text-amber-400"
                      }`}
                    >
                      {source.status}
                    </span>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">{source.cited}</td>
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
                    No knowledge sources match these filters.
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
                  <td colSpan={6} className="px-5 py-10 text-center text-xs text-amber-300">
                    Connected sources are temporarily unavailable.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
        {(sourcePage?.totalPages ?? 0) > 1 && (
          <div className="flex items-center justify-between border-t border-[#242A35] px-5 py-3 text-xs text-[#8B93A1]">
            <span>
              Page {(sourcePage?.page ?? 0) + 1} of {sourcePage?.totalPages ?? 1}
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={sourcePageIndex === 0 || sourceLoading}
                onClick={() => setSourcePageIndex((page) => Math.max(0, page - 1))}
                className="h-8 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 font-medium text-[#B5BBC5] hover:border-[#343D4C] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                Previous
              </button>
              <button
                type="button"
                disabled={sourcePageIndex + 1 >= (sourcePage?.totalPages ?? 0) || sourceLoading}
                onClick={() => setSourcePageIndex((page) => page + 1)}
                className="h-8 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 font-medium text-[#B5BBC5] hover:border-[#343D4C] hover:text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </section>

      {/* Knowledge Gaps Section */}
      <section className="rounded-lg border border-[#242A35] bg-[#141820] p-5 sm:p-6">
        <div className="flex items-start justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-sm font-semibold text-[#F5F6F8]">
              <CircleHelp className="h-4 w-4 text-amber-400" />
              <span>Unanswered Query Gaps</span>
            </div>
            <p className="mt-1 text-xs text-[#8B93A1]">
              Customer queries where the model did not find reliable primary references.
            </p>
          </div>
          <Link
            href="/dashboard/knowledge/gap-suggestions"
            className="text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] rounded px-1.5 py-1"
          >
            View all gaps
          </Link>
        </div>

        <div className="mt-4 grid gap-3.5 md:grid-cols-3">
          {gapRows.map((gap) => (
            <div
              key={gap.topic}
              className="rounded-lg border border-[#242A35] bg-[#0B0D12] p-4 flex flex-col justify-between transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28]"
            >
              <div>
                <span className="inline-flex items-center rounded-md border border-amber-500/25 bg-amber-500/10 px-2 py-0.5 text-[11px] font-medium text-amber-400">
                  {gap.impact}
                </span>
                <div className="mt-2.5 text-xs sm:text-sm font-semibold text-[#F5F6F8]">{gap.topic}</div>
                <div className="mt-1 text-xs text-[#8B93A1]">{gap.queries} recorded sample queries</div>
              </div>

              <Link
                href="/dashboard/knowledge/contents"
                className="mt-3 text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] rounded text-left"
              >
                Draft article →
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
        title={rollbackTarget?.status === "RETIRED" ? "Restore previous knowledge" : "Use this knowledge version"}
        description={
          <p>
            New AI conversations will use {rollbackTarget ? sourceCount(rollbackTarget) : 0} knowledge sources from this version. The current version will remain available if you need to restore it later.
          </p>
        }
        type="warning"
        confirmText={rollbackTarget?.status === "RETIRED" ? "Restore version" : "Use this version"}
        loading={rollbackSaving}
        disabled={!rollbackReason.trim()}
        extraContent={
          <label className="block">
            <span className="mb-1.5 block text-xs font-semibold text-[#DCE6F2]">Reason for this change</span>
            <textarea
              value={rollbackReason}
              onChange={(event) => setRollbackReason(event.target.value)}
              maxLength={500}
              rows={3}
              placeholder="Example: Restore the version before the pricing policy update"
              className="w-full resize-none rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2 text-xs text-[#F5F6F8] outline-none transition-colors duration-150 ease-out placeholder:text-[#8B93A1] hover:border-[#343D4C] focus-visible:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#191E28]"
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
          <div className="max-h-[85vh] w-full max-w-2xl overflow-y-auto rounded-xl border border-[#343D4C] bg-[#141820] shadow-2xl">
            <div className="sticky top-0 flex items-start justify-between gap-4 border-b border-[#242A35] bg-[#141820] px-5 py-4">
              <div>
                <div className="flex items-center gap-2">
                  <History className="h-4 w-4 text-[#DCE6F2]" />
                  <h2 id="knowledge-version-detail-title" className="text-base font-semibold text-[#F5F6F8]">
                    Knowledge change details
                  </h2>
                </div>
                <p className="mt-1 text-xs text-[#8B93A1]">
                  Audit information for this immutable AI knowledge version.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setDetailGeneration(null)}
                aria-label="Close knowledge version details"
                className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="space-y-5 p-5">
              <dl className="grid gap-3 rounded-lg border border-[#242A35] bg-[#0B0D12] p-4 sm:grid-cols-2">
                <div>
                  <dt className="text-[11px] font-medium uppercase tracking-wide text-[#8B93A1]">Status</dt>
                  <dd className="mt-1 text-sm font-medium text-[#F5F6F8]">
                    {detailGeneration.status === "ACTIVE" ? "Currently in use" : detailGeneration.status}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium uppercase tracking-wide text-[#8B93A1]">Changed at</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">
                    {new Date(detailGeneration.activatedAt || detailGeneration.createdAt).toLocaleString()}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium uppercase tracking-wide text-[#8B93A1]">Changed by</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">
                    {friendlyActor(detailGeneration.activatedBy || detailGeneration.createdBy)}
                  </dd>
                </div>
                <div>
                  <dt className="text-[11px] font-medium uppercase tracking-wide text-[#8B93A1]">Sources in this version</dt>
                  <dd className="mt-1 text-sm text-[#F5F6F8]">{sourceCount(detailGeneration)}</dd>
                </div>
              </dl>

              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-[#8B93A1]">Reason</h3>
                <p className="mt-2 rounded-lg border border-[#242A35] bg-[#0B0D12] p-3 text-sm text-[#DCE6F2]">
                  {detailGeneration.reason?.trim() || "No reason was recorded for this automatic update."}
                </p>
              </div>

              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-[#8B93A1]">What changed</h3>
                <div className="mt-2 space-y-2">
                  {(detailGeneration.changes ?? []).length > 0 ? (
                    detailGeneration.changes.map((change) => (
                      <div
                        key={`${change.documentId}-${change.action}`}
                        className="flex items-center justify-between gap-3 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2.5"
                      >
                        <div className="min-w-0">
                          <p className="truncate text-sm font-medium text-[#F5F6F8]">{change.title}</p>
                          <p className="mt-0.5 text-xs text-[#8B93A1]">Knowledge document</p>
                        </div>
                        <span className={`rounded-md border px-2 py-0.5 text-[10px] font-semibold ${
                          change.action === "ADDED"
                            ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-400"
                            : change.action === "REMOVED"
                              ? "border-rose-500/25 bg-rose-500/10 text-rose-400"
                              : "border-amber-500/25 bg-amber-500/10 text-amber-400"
                        }`}>
                          {change.action}
                        </span>
                      </div>
                    ))
                  ) : (
                    <p className="rounded-lg border border-[#242A35] bg-[#0B0D12] p-3 text-xs text-[#8B93A1]">
                      Detailed changes were not recorded for this earlier version.
                    </p>
                  )}
                </div>
              </div>

              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-[#8B93A1]">Knowledge sources</h3>
                <div className="mt-2 flex flex-wrap gap-2">
                  {Object.values(detailGeneration.sourceSnapshots ?? {}).map((source) =>
                    source.sourceContentId ? (
                      <Link
                        key={source.documentId}
                        href={`/dashboard/knowledge/contents/${source.sourceContentId}`}
                        className="rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2 text-xs text-[#B5BBC5] hover:border-[#343D4C] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                      >
                        {source.title} ↗
                      </Link>
                    ) : (
                      <span key={source.documentId} className="rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2 text-xs text-[#8B93A1]">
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
