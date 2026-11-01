"use client";

import { useEffect, useState } from "react";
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
        }
      : action.type === "transfer"
        ? {
            title: "Transfer ownership",
            description: "This teammate becomes an owner and you become an admin.",
            confirm: "Transfer ownership",
          }
        : {
            title: isSelf ? "Step down as owner" : `Remove ${action.owner.name} as owner`,
            description: isSelf
              ? "You become an admin and lose owner access right away."
              : "They become an admin and lose owner access right away.",
            confirm: isSelf ? "Step down" : "Remove owner",
          };

  const selectedMemberId = action.type === "remove" ? action.owner.memberId : memberId;
  const canConfirm = !isSubmitting && Boolean(selectedMemberId) && confirmName === workspaceName;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="owner-action-title"
        className="w-full max-w-md space-y-4 rounded-2xl border border-slate-800 bg-[#14151b] p-6 text-white shadow-2xl"
      >
        <div>
          <h3 id="owner-action-title" className="text-base font-bold">
            {copy.title}
          </h3>
          <p className="mt-1 text-xs leading-relaxed text-slate-300">{copy.description}</p>
        </div>

        {needsTarget && (
          <div className="space-y-1.5">
            <label htmlFor="owner-target" className="block text-xs font-semibold text-slate-300">
              Teammate
            </label>
            {isLoading ? (
              <p className="text-xs text-slate-500">Loading...</p>
            ) : hasError ? (
              <p className="text-xs text-rose-400">Failed to load teammates</p>
            ) : candidates.length === 0 ? (
              <p className="text-xs text-slate-500">No active full seat teammates are available.</p>
            ) : (
              <select
                id="owner-target"
                value={memberId}
                onChange={(e) => setMemberId(e.target.value)}
                className="w-full rounded-lg border border-white/10 bg-[#161820] px-3 py-2 text-sm text-white outline-none focus:border-orange-500"
              >
                <option value="">Select a teammate</option>
                {candidates.map((teammate) => (
                  <option key={teammate.id} value={teammate.id}>
                    {teammate.name} ({teammate.email})
                  </option>
                ))}
              </select>
            )}
          </div>
        )}

        <div className="space-y-1.5">
          <label htmlFor="owner-confirm-name" className="block text-xs font-semibold text-slate-300">
            Type <span className="text-white">{workspaceName}</span> to confirm
          </label>
          <input
            id="owner-confirm-name"
            type="text"
            autoComplete="off"
            value={confirmName}
            onChange={(e) => setConfirmName(e.target.value)}
            className="w-full rounded-lg border border-white/10 bg-[#161820] px-3 py-2 text-sm text-white outline-none focus:border-orange-500"
          />
        </div>

        <div className="flex justify-end gap-2.5 pt-2">
          <button
            type="button"
            disabled={isSubmitting}
            onClick={onClose}
            className="rounded-lg border border-white/10 px-4 py-2 text-xs font-semibold text-slate-300 hover:bg-white/5 disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={!canConfirm}
            onClick={() => onConfirm(selectedMemberId)}
            className="rounded-lg bg-rose-600 px-4 py-2 text-xs font-semibold text-white hover:bg-rose-700 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {isSubmitting ? "Saving..." : copy.confirm}
          </button>
        </div>
      </div>
    </div>
  );
}

export function WorkspaceOwnersSettings() {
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
    <div className="mx-auto w-full max-w-3xl flex-1 space-y-5 overflow-y-auto bg-[#161820] p-6 text-slate-100 md:p-8">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-white">Workspace owners</h2>
          <p className="mt-1 text-sm text-slate-400">
            {isOwner
              ? "Owners have full control of this workspace. It always keeps at least one active owner."
              : "Owners have full control of this workspace. Only owners can change this list."}
          </p>
        </div>
        {isOwner && !hasError && !isLoading && (
          <div className="flex shrink-0 gap-2">
            <button
              type="button"
              onClick={() => setAction({ type: "transfer" })}
              className="rounded-lg border border-white/10 px-3 py-2 text-xs font-semibold text-slate-200 hover:bg-white/5"
            >
              Transfer ownership
            </button>
            <button
              type="button"
              onClick={() => setAction({ type: "add" })}
              className="rounded-lg bg-orange-500 px-3 py-2 text-xs font-semibold text-white hover:bg-orange-600"
            >
              Add owner
            </button>
          </div>
        )}
      </div>

      <section className="rounded-xl border border-white/10 bg-[#1c1e28] p-5">
        {isLoading ? (
          <p className="py-4 text-center text-sm text-slate-500">Loading...</p>
        ) : hasError ? (
          <p className="py-4 text-center text-sm text-slate-500">Failed to load workspace owners</p>
        ) : (
          <ul className="divide-y divide-white/5">
            {owners.map((owner) => {
              const isSelf = owner.userId === currentUserId;
              const isLastActiveOwner = owner.status === "ACTIVE" && activeOwnerCount === 1;
              return (
                <li key={owner.memberId} className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-white">
                      {owner.name}
                      {isSelf && <span className="ml-1.5 text-xs font-normal text-slate-400">(you)</span>}
                    </p>
                    <p className="truncate text-xs text-slate-400">{owner.email}</p>
                  </div>
                  <div className="flex shrink-0 items-center gap-3">
                    {owner.status !== "ACTIVE" && (
                      <span className="rounded-full bg-amber-500/10 px-2 py-0.5 text-[11px] font-semibold text-amber-400">
                        Suspended
                      </span>
                    )}
                    {isOwner &&
                      (isLastActiveOwner ? (
                        <span className="text-xs text-slate-500">Last active owner</span>
                      ) : (
                        <button
                          type="button"
                          onClick={() => setAction({ type: "remove", owner })}
                          className="text-xs font-semibold text-rose-400 hover:underline"
                        >
                          {isSelf ? "Step down" : "Remove"}
                        </button>
                      ))}
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </section>

      {isOwner && (
        <section className="space-y-3 rounded-xl border border-white/10 bg-[#1c1e28] p-5">
          <h3 className="text-sm font-bold text-white">Recent changes</h3>
          {hasHistoryError ? (
            <p className="text-sm text-slate-500">Failed to load recent changes</p>
          ) : history.length === 0 ? (
            <p className="text-sm text-slate-500">No changes yet.</p>
          ) : (
            <ul className="space-y-2">
              {history.map((event) => (
                <li key={event.id} className="flex items-baseline justify-between gap-4">
                  <span className="min-w-0 text-xs text-slate-300">{describeEvent(event)}</span>
                  <time dateTime={event.createdAt} className="shrink-0 text-[11px] text-slate-500">
                    {new Date(event.createdAt).toLocaleString()}
                  </time>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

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
