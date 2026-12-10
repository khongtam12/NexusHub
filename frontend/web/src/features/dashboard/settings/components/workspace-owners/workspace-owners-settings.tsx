"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useMemo, useState } from "react";
import { UserAddOutlined, SwapOutlined, HistoryOutlined } from "@ant-design/icons";
import { SettingsIcon } from "../ui/settings-icon";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { ApiError } from "@/services/api";
import { authService } from "@/services/auth.service";
import {
  membershipService,
  type OwnerEvent,
  type Teammate,
  type WorkspaceOwner,
} from "@/services/membership.service";
import { workspaceService } from "@/services/workspace.service";
import { useAuthStore } from "@/stores/auth-store";

type OwnerAction =
  | { type: "add" }
  | { type: "transfer" }
  | { type: "remove"; owner: WorkspaceOwner };

function errorMessage(err: unknown, fallback: string): string {
  return err instanceof ApiError && err.message ? err.message : fallback;
}

function describeEvent(event: OwnerEvent): string {
  if (event.action === "TRANSFERRED") {
    return `${event.actorName} transferred ownership to ${event.targetName}`;
  }
  if (event.action === "PROMOTED") {
    return `${event.actorName} added ${event.targetName} as an owner`;
  }
  if (event.actorName === event.targetName) {
    return `${event.actorName} stepped down as an owner`;
  }
  return `${event.actorName} removed ${event.targetName} as an owner`;
}

function OwnerActionModal({
  action,
  tenantId,
  workspaceName,
  isSelf,
  isSubmitting,
  onClose,
  onConfirm,
}: {
  action: OwnerAction;
  tenantId: string;
  workspaceName: string;
  isSelf: boolean;
  isSubmitting: boolean;
  onClose: () => void;
  onConfirm: (memberId: string) => void;
}) {
  const needsTarget = action.type !== "remove";
  const [candidates, setCandidates] = useState<Teammate[]>([]);
  const [isLoading, setIsLoading] = useState(needsTarget);
  const [hasError, setHasError] = useState(false);
  const [memberId, setMemberId] = useState("");
  const [confirmName, setConfirmName] = useState("");

  useEffect(() => {
    if (!needsTarget) return;
    let cancelled = false;
    membershipService
      .getTeammates(tenantId, { status: "ACTIVE", seatType: "FULL_SEAT", limit: 100 })
      .then((teammates) => {
        if (!cancelled) setCandidates(teammates.filter((teammate) => teammate.role !== "OWNER"));
      })
      .catch((err) => {
        console.error("Failed to load teammates", err);
        if (!cancelled) setHasError(true);
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [needsTarget, tenantId]);

  const copy =
    action.type === "add"
      ? {
          title: "Add a workspace owner",
          description: "This teammate gets full control of the workspace, including billing and deleting it.",
          confirm: "Add owner",
          isDanger: false,
        }
      : action.type === "transfer"
        ? {
            title: "Transfer ownership",
            description: "This teammate becomes an owner and you become an admin.",
            confirm: "Transfer ownership",
            isDanger: false,
          }
        : {
            title: isSelf ? "Step down as owner" : `Remove ${action.owner.name} as owner`,
            description: isSelf
              ? "You become an admin and lose owner access right away."
              : "They become an admin and lose owner access right away.",
            confirm: isSelf ? "Step down" : "Remove owner",
            isDanger: true,
          };

  const selectedMemberId = action.type === "remove" ? action.owner.memberId : memberId;
  const canConfirm = !isSubmitting && Boolean(selectedMemberId) && confirmName === workspaceName;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm animate-fade-in">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="owner-action-title"
        className="w-full max-w-md space-y-5 rounded-2xl border border-white/10 bg-[#14161f] p-6 text-white shadow-2xl"
      >
        <div className="space-y-1.5">
          <h3 id="owner-action-title" className="text-base font-bold text-white tracking-tight">
            {copy.title}
          </h3>
          <p className="text-xs leading-relaxed text-slate-400">{copy.description}</p>
        </div>

        {needsTarget && (
          <div className="space-y-1.5">
            <label htmlFor="owner-target" className="block text-xs font-semibold text-slate-300">
              Select teammate
            </label>
            {isLoading ? (
              <p className="text-xs text-slate-500 py-1">Loading eligible teammates...</p>
            ) : hasError ? (
              <p className="text-xs text-rose-400 py-1">Failed to load teammates</p>
            ) : candidates.length === 0 ? (
              <p className="text-xs text-slate-500 py-1">No active full seat teammates available.</p>
            ) : (
              <select
                id="owner-target"
                value={memberId}
                onChange={(e) => setMemberId(e.target.value)}
                className="w-full rounded-xl border border-white/10 bg-[#0d0e12] px-3.5 py-2.5 text-xs text-white outline-none focus:border-indigo-500/60 transition"
              >
                <option value="">Select a teammate</option>
                {candidates.map((teammate) => (
                  <option key={teammate.id} value={teammate.id} className="bg-[#14161f] text-white">
                    {teammate.name} ({teammate.email})
                  </option>
                ))}
              </select>
            )}
          </div>
        )}

        <div className="space-y-1.5">
          <label htmlFor="owner-confirm-name" className="block text-xs font-semibold text-slate-300">
            Type <span className="font-mono text-white bg-white/5 px-1.5 py-0.5 rounded border border-white/10">{workspaceName}</span> to confirm
          </label>
          <input
            id="owner-confirm-name"
            type="text"
            autoComplete="off"
            placeholder={workspaceName}
            value={confirmName}
            onChange={(e) => setConfirmName(e.target.value)}
            className="w-full rounded-xl border border-white/10 bg-[#0d0e12] px-3.5 py-2.5 text-xs text-white outline-none focus:border-indigo-500/60 placeholder-slate-600 transition"
          />
        </div>

        <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-white/5">
          <button
            type="button"
            disabled={isSubmitting}
            onClick={onClose}
            className="rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-300 hover:bg-white/10 hover:text-white transition disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={!canConfirm}
            onClick={() => onConfirm(selectedMemberId)}
            className={`rounded-xl px-4 py-2 text-xs font-semibold text-white shadow-md transition disabled:cursor-not-allowed disabled:opacity-40 ${
              copy.isDanger
                ? "bg-rose-600 hover:bg-rose-500 shadow-rose-600/20"
                : "bg-indigo-600 hover:bg-indigo-500 shadow-indigo-600/20"
            }`}
          >
            {isSubmitting ? "Processing..." : copy.confirm}
          </button>
        </div>
      </div>
    </div>
  );
}

export function WorkspaceOwnersSettings() {
  const timezone = useWorkspaceTimezone();
  const tenantId = useActiveWorkspace();
  const currentUserId = useAuthStore((state) => state.user?.id);
  const { userRole } = usePermissions();
  const isOwner = userRole === "OWNER";

  const [owners, setOwners] = useState<WorkspaceOwner[]>([]);
  const [history, setHistory] = useState<OwnerEvent[]>([]);
  const [workspaceName, setWorkspaceName] = useState("");
  const [isLoading, setIsLoading] = useState(true);
  const [hasError, setHasError] = useState(false);
  const [hasHistoryError, setHasHistoryError] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [action, setAction] = useState<OwnerAction | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [historyPage, setHistoryPage] = useState(1);

  const HISTORY_PAGE_SIZE = 5;
  const totalHistoryPages = Math.ceil(history.length / HISTORY_PAGE_SIZE) || 1;
  const paginatedHistory = useMemo(() => {
    const start = (historyPage - 1) * HISTORY_PAGE_SIZE;
    return history.slice(start, start + HISTORY_PAGE_SIZE);
  }, [history, historyPage]);

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    Promise.all([membershipService.getWorkspaceOwners(tenantId), workspaceService.getSettings(tenantId)])
      .then(([loadedOwners, settings]) => {
        if (cancelled) return;
        setOwners(loadedOwners);
        setWorkspaceName(settings.name);
        setHasError(false);
      })
      .catch((err) => {
        console.error("Failed to load workspace owners", err);
        if (!cancelled) setHasError(true);
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, reloadKey]);

  useEffect(() => {
    if (!tenantId || !isOwner) return;
    let cancelled = false;
    membershipService
      .getWorkspaceOwnerHistory(tenantId)
      .then((events) => {
        if (cancelled) return;
        setHistory(events);
        setHasHistoryError(false);
        setHistoryPage(1);
      })
      .catch((err) => {
        console.error("Failed to load owner history", err);
        if (!cancelled) setHasHistoryError(true);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, isOwner, reloadKey]);

  const activeOwnerCount = owners.filter((owner) => owner.status === "ACTIVE").length;
  const isSelfRemoval = action?.type === "remove" && action.owner.userId === currentUserId;

  const handleConfirm = async (memberId: string) => {
    if (!action) return;
    try {
      setIsSubmitting(true);
      if (action.type === "add") {
        await membershipService.addWorkspaceOwner(tenantId, memberId);
        toast.success("Owner added");
      } else if (action.type === "transfer") {
        await membershipService.transferWorkspaceOwnership(tenantId, memberId);
        toast.success("Ownership transferred");
      } else {
        await membershipService.removeWorkspaceOwner(tenantId, memberId);
        toast.success(isSelfRemoval ? "You stepped down as owner" : "Owner removed");
      }
      if (action.type === "transfer" || isSelfRemoval) {
        await authService.getCurrentUser();
      }
      setAction(null);
      setReloadKey((key) => key + 1);
    } catch (err) {
      console.error("Failed to update workspace owners", err);
      toast.error(errorMessage(err, "Failed to update workspace owners"));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="owners" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold text-white tracking-tight">Workspace owners</h1>
            <p className="text-xs text-slate-400 hidden sm:block">
              {isOwner
                ? "Manage workspace ownership, administrative privileges, and transfer controls."
                : "Owners have full control of this workspace. View current active owners."}
            </p>
          </div>
        </div>

        {isOwner && !hasError && !isLoading && (
          <div className="flex items-center gap-2.5">
            <button
              type="button"
              onClick={() => setAction({ type: "transfer" })}
              className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10 hover:text-white transition"
            >
              <SwapOutlined className="text-xs" />
              Transfer ownership
            </button>
            <button
              type="button"
              onClick={() => setAction({ type: "add" })}
              className="flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20 transition"
            >
              <UserAddOutlined className="text-xs" />
              Add owner
            </button>
          </div>
        )}
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        {/* Active Owners Card */}
        <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-5 shadow-sm">
          <div>
            <h2 className="text-sm font-bold text-white tracking-tight">Active Owners</h2>
            <p className="text-xs text-slate-400 mt-0.5">
              Owners have full control of this workspace, including billing, team management, and workspace deletion.
            </p>
          </div>

          {isLoading ? (
            <div className="py-8 text-center text-xs text-slate-500">
              <div className="h-5 w-5 mx-auto mb-2 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
              Loading owners...
            </div>
          ) : hasError ? (
            <div className="py-6 text-center text-xs text-rose-400 bg-rose-500/5 rounded-xl border border-rose-500/10">
              Failed to load workspace owners. Please try refreshing.
            </div>
          ) : (
            <div className="divide-y divide-white/5">
              {owners.map((owner) => {
                const isSelf = owner.userId === currentUserId;
                const isLastActiveOwner = owner.status === "ACTIVE" && activeOwnerCount === 1;
                const initials = (owner.name || owner.email || "OW")
                  .split(" ")
                  .map((p) => p[0])
                  .join("")
                  .slice(0, 2)
                  .toUpperCase();

                return (
                  <div
                    key={owner.memberId}
                    className="flex items-center justify-between gap-4 py-3.5 first:pt-0 last:pb-0"
                  >
                    <div className="flex items-center gap-3.5 min-w-0">
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-tr from-indigo-600 to-purple-600 text-xs font-bold text-white shadow-sm ring-1 ring-white/10">
                        {initials}
                      </div>
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <p className="truncate text-xs md:text-sm font-semibold text-white">{owner.name}</p>
                          {isSelf && (
                            <span className="inline-flex items-center rounded-md px-1.5 py-0.5 text-[10px] font-medium bg-indigo-500/15 text-indigo-300 border border-indigo-500/25">
                              You
                            </span>
                          )}
                        </div>
                        <p className="truncate text-xs text-slate-400">{owner.email}</p>
                      </div>
                    </div>

                    <div className="flex shrink-0 items-center gap-3">
                      <div className="flex w-24 items-center justify-center">
                        {owner.status !== "ACTIVE" ? (
                          <span className="rounded-full bg-amber-500/10 border border-amber-500/20 px-2.5 py-0.5 text-[11px] font-semibold text-amber-400">
                            Suspended
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/10 border border-emerald-500/20 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-400">
                            <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                            Owner
                          </span>
                        )}
                      </div>

                      <div className="flex w-28 items-center justify-end">
                        {isOwner &&
                          (isLastActiveOwner ? (
                            <span className="text-[11px] text-slate-500 italic text-right">Last active owner</span>
                          ) : (
                            <button
                              type="button"
                              onClick={() => setAction({ type: "remove", owner })}
                              className="text-xs font-medium text-slate-400 hover:text-rose-400 hover:bg-rose-500/10 px-2.5 py-1 rounded-lg transition"
                            >
                              {isSelf ? "Step down" : "Remove"}
                            </button>
                          ))}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Audit Trail: Recent Changes */}
        {isOwner && (
          <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
            <div className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <HistoryOutlined className="text-slate-400 text-xs" />
                <h2 className="text-sm font-bold text-white tracking-tight">Recent Changes</h2>
                {history.length > 0 && (
                  <span className="rounded-md bg-white/5 border border-white/5 px-2 py-0.5 text-[10px] font-medium text-slate-400">
                    {history.length} {history.length === 1 ? "change" : "changes"}
                  </span>
                )}
              </div>

              {totalHistoryPages > 1 && (
                <div className="flex items-center gap-2">
                  <span className="text-[11px] text-slate-400">
                    Page {historyPage} of {totalHistoryPages}
                  </span>
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      disabled={historyPage === 1}
                      onClick={() => setHistoryPage((p) => Math.max(1, p - 1))}
                      className="rounded-lg border border-white/10 bg-white/5 px-2 py-1 text-[11px] font-medium text-slate-300 hover:bg-white/10 hover:text-white disabled:opacity-30 disabled:cursor-not-allowed transition"
                    >
                      &larr; Prev
                    </button>
                    <button
                      type="button"
                      disabled={historyPage === totalHistoryPages}
                      onClick={() => setHistoryPage((p) => Math.min(totalHistoryPages, p + 1))}
                      className="rounded-lg border border-white/10 bg-white/5 px-2 py-1 text-[11px] font-medium text-slate-300 hover:bg-white/10 hover:text-white disabled:opacity-30 disabled:cursor-not-allowed transition"
                    >
                      Next &rarr;
                    </button>
                  </div>
                </div>
              )}
            </div>

            {hasHistoryError ? (
              <p className="text-xs text-slate-500">Failed to load recent ownership changes.</p>
            ) : history.length === 0 ? (
              <p className="text-xs text-slate-500 italic">No ownership changes recorded yet.</p>
            ) : (
              <div className="space-y-3 relative before:absolute before:left-2 before:top-2 before:bottom-2 before:w-0.5 before:bg-white/5 pl-6 max-h-72 overflow-y-auto pr-1">
                {paginatedHistory.map((event) => (
                  <div key={event.id} className="relative flex flex-col sm:flex-row sm:items-baseline justify-between gap-1 sm:gap-4">
                    <span className="absolute -left-6 top-1.5 h-2 w-2 rounded-full bg-indigo-500 ring-2 ring-[#12131a]" />
                    <span className="text-xs text-slate-300 leading-relaxed">{describeEvent(event)}</span>
                    <time dateTime={event.createdAt} className="shrink-0 text-[11px] text-slate-500 font-mono">
                      {formatWorkspaceTimestamp(event.createdAt, timezone)}
                    </time>
                  </div>
                ))}
              </div>
            )}
          </section>
        )}
      </div>

      {action && (
        <OwnerActionModal
          action={action}
          tenantId={tenantId}
          workspaceName={workspaceName}
          isSelf={isSelfRemoval}
          isSubmitting={isSubmitting}
          onClose={() => setAction(null)}
          onConfirm={handleConfirm}
        />
      )}
    </div>
  );
}
