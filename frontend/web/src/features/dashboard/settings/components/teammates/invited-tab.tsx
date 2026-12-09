"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  membershipService,
  PendingInvitation,
} from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { getActionErrorFeedback } from "@/lib/action-error";

interface InvitedTabProps {
  onCountChange?: (count: number) => void;
  refreshKey?: number;
}

type InviteFilterState = "ALL" | "PENDING" | "EXPIRED";

function isInvitationExpired(inv: PendingInvitation): boolean {
  if (typeof inv.expired === "boolean") return inv.expired;
  if (!inv.expiresAt) return false;
  return new Date(inv.expiresAt).getTime() < Date.now();
}

function formatRelativeExpiry(expiresAt?: string): string {
  if (!expiresAt) return "—";
  const target = new Date(expiresAt).getTime();
  if (Number.isNaN(target)) return "—";
  const diffMs = target - Date.now();
  const absMins = Math.max(1, Math.round(Math.abs(diffMs) / 60_000));

  let unit: string;
  if (absMins < 60) {
    unit = `${absMins}m`;
  } else if (absMins < 60 * 24) {
    unit = `${Math.round(absMins / 60)}h`;
  } else {
    unit = `${Math.round(absMins / (60 * 24))}d`;
  }

  return diffMs >= 0 ? `Expires in ${unit}` : `Expired ${unit} ago`;
}

function DarkCheckbox({
  checked,
  indeterminate = false,
  onChange,
  ariaLabel,
}: {
  checked: boolean;
  indeterminate?: boolean;
  onChange: () => void;
  ariaLabel: string;
}) {
  const active = checked || indeterminate;
  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={indeterminate ? "mixed" : checked}
      aria-label={ariaLabel}
      onClick={onChange}
      className={`flex h-4 w-4 cursor-pointer items-center justify-center rounded border transition ${
        active
          ? "border-orange-500 bg-orange-500 text-white shadow-[0_0_8px_rgba(249,115,22,0.3)]"
          : "border-white/20 bg-white/[0.04] hover:border-white/40 hover:bg-white/[0.08]"
      }`}
    >
      {checked ? (
        <svg
          viewBox="0 0 16 16"
          fill="none"
          stroke="currentColor"
          strokeWidth={2.5}
          className="h-3 w-3"
        >
          <path
            strokeLinecap="round"
            strokeLinejoin="round"
            d="M3.5 8.5l3 3 6-6.5"
          />
        </svg>
      ) : indeterminate ? (
        <span className="h-0.5 w-2 rounded-full bg-white" />
      ) : null}
    </button>
  );
}

export function InvitedTab({ onCountChange, refreshKey = 0 }: InvitedTabProps) {
  const timezone = useWorkspaceTimezone();
  const [invitations, setInvitations] = useState<PendingInvitation[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [stateFilter, setStateFilter] = useState<InviteFilterState>("ALL");
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [actionLoadingId, setActionLoadingId] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [bulkBusy, setBulkBusy] = useState(false);
  const [revokeModalTarget, setRevokeModalTarget] =
    useState<PendingInvitation | null>(null);
  const [bulkRevokeOpen, setBulkRevokeOpen] = useState(false);

  const tenantId =
    (typeof window !== "undefined"
      ? localStorage.getItem("activeWorkspaceId")
      : null) ||
    useAuthStore.getState().user?.lastActiveTenantId ||
    "";
  const agentId =
    useAuthStore.getState().user?.agentId ||
    useAuthStore.getState().user?.id ||
    "";

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(search.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [search]);

  const fetchPendingInvitations = useCallback(async () => {
    if (!tenantId) return;
    try {
      setLoading(true);
      const list = await membershipService.getPendingInvitations(tenantId, {
        agentId: agentId || undefined,
        query: debouncedSearch || undefined,
        state: stateFilter,
      });
      const safeList = list || [];
      setInvitations(safeList);
      setSelectedIds(new Set());
      if (stateFilter === "ALL" && !debouncedSearch) {
        onCountChange?.(safeList.length);
      }
    } catch (err) {
      console.error("Failed to fetch pending invitations:", err);
      toast.error("Failed to load pending invitations.");
      setInvitations([]);
    } finally {
      setLoading(false);
    }
  }, [tenantId, agentId, debouncedSearch, stateFilter, onCountChange]);

  useEffect(() => {
    void fetchPendingInvitations();
  }, [fetchPendingInvitations, refreshKey]);

  const allSelected = useMemo(
    () =>
      invitations.length > 0 &&
      invitations.every((inv) => selectedIds.has(inv.id)),
    [invitations, selectedIds],
  );
  const someSelected = selectedIds.size > 0 && !allSelected;

  const toggleSelectAll = () => {
    if (allSelected) {
      setSelectedIds(new Set());
    } else {
      setSelectedIds(new Set(invitations.map((i) => i.id)));
    }
  };

  const toggleSelectRow = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleResend = async (inv: PendingInvitation, copyLink = false) => {
    try {
      setActionLoadingId(inv.id);
      const res = await membershipService.resendInvitation(inv.id);
      if (copyLink && res?.inviteLink) {
        try {
          await navigator.clipboard.writeText(res.inviteLink);
          setCopiedId(inv.id);
          window.setTimeout(() => {
            setCopiedId((cur) => (cur === inv.id ? null : cur));
          }, 2000);
          toast.success(
            `Refreshed invitation and copied invite link for ${inv.email}.`,
          );
        } catch {
          toast.success(`Resent invitation email to ${inv.email}.`);
        }
      } else {
        toast.success(`Resent invitation email to ${inv.email}.`);
      }
      await fetchPendingInvitations();
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to resend invitation.");
      toast.error(fb.message);
    } finally {
      setActionLoadingId(null);
    }
  };

  const confirmRevoke = async () => {
    if (!revokeModalTarget) return;
    const id = revokeModalTarget.id;
    try {
      setActionLoadingId(id);
      await membershipService.revokeInvitation(id);
      setInvitations((prev) => {
        const next = prev.filter((item) => item.id !== id);
        if (stateFilter === "ALL" && !debouncedSearch) {
          onCountChange?.(next.length);
        }
        return next;
      });
      setSelectedIds((prev) => {
        const next = new Set(prev);
        next.delete(id);
        return next;
      });
      toast.success("Revoked invitation successfully!");
      setRevokeModalTarget(null);
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to revoke invitation.");
      toast.error(fb.message);
    } finally {
      setActionLoadingId(null);
    }
  };

  const handleBulkResend = async () => {
    const ids = Array.from(selectedIds);
    if (ids.length === 0) return;
    setBulkBusy(true);
    let ok = 0;
    let failed = 0;
    try {
      for (const id of ids) {
        try {
          await membershipService.resendInvitation(id);
          ok += 1;
        } catch {
          failed += 1;
        }
      }
      if (ok > 0) {
        toast.success(`Resent ${ok} invitation${ok > 1 ? "s" : ""}.`);
      }
      if (failed > 0) {
        toast.error(`Failed to resend ${failed} invitation(s).`);
      }
      await fetchPendingInvitations();
    } finally {
      setBulkBusy(false);
    }
  };

  const confirmBulkRevoke = async () => {
    const ids = Array.from(selectedIds);
    if (ids.length === 0) return;
    setBulkBusy(true);
    let ok = 0;
    let failed = 0;
    try {
      for (const id of ids) {
        try {
          await membershipService.revokeInvitation(id);
          ok += 1;
        } catch {
          failed += 1;
        }
      }
      if (ok > 0) {
        toast.success(`Revoked ${ok} invitation${ok > 1 ? "s" : ""}.`);
      }
      if (failed > 0) {
        toast.error(`Failed to revoke ${failed} invitation(s).`);
      }
      setBulkRevokeOpen(false);
      await fetchPendingInvitations();
    } finally {
      setBulkBusy(false);
    }
  };

  const hasFilters = Boolean(debouncedSearch) || stateFilter !== "ALL";

  return (
    <div className="mt-4 space-y-3">
      {/* Toolbar: Search + State filter pills + Bulk actions */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
              <svg
                fill="none"
                viewBox="0 0 24 24"
                stroke="currentColor"
                className="h-3.5 w-3.5"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeWidth={2}
                  d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z"
                />
              </svg>
            </span>
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search email or inviter..."
              className="h-8 w-56 rounded-xl border border-white/10 bg-white/5 pl-8 pr-3 text-xs text-white outline-none placeholder:text-slate-500 transition focus:border-white/25"
            />
          </div>

          <div className="inline-flex rounded-xl border border-white/10 bg-white/[0.03] p-0.5 text-xs">
            {(
              [
                { value: "ALL", label: "All" },
                { value: "PENDING", label: "Pending" },
                { value: "EXPIRED", label: "Expired" },
              ] as const
            ).map((opt) => (
              <button
                key={opt.value}
                type="button"
                onClick={() => setStateFilter(opt.value)}
                className={`cursor-pointer rounded-lg px-2.5 py-1 font-medium transition ${
                  stateFilter === opt.value
                    ? "bg-white/12 text-white"
                    : "text-slate-400 hover:text-slate-200"
                }`}
              >
                {opt.label}
              </button>
            ))}
          </div>

          {hasFilters && (
            <button
              type="button"
              onClick={() => {
                setSearch("");
                setDebouncedSearch("");
                setStateFilter("ALL");
              }}
              className="cursor-pointer rounded-lg px-2 py-1 text-xs text-slate-400 transition hover:bg-white/5 hover:text-white"
            >
              Clear
            </button>
          )}
        </div>

        {selectedIds.size > 0 && (
          <div className="flex items-center gap-2 rounded-xl border border-white/12 bg-white/[0.05] px-3 py-1.5 text-xs">
            <span className="font-semibold text-white">
              {selectedIds.size} selected
            </span>
            <button
              type="button"
              disabled={bulkBusy}
              onClick={() => void handleBulkResend()}
              className="cursor-pointer rounded-lg border border-white/15 bg-white/10 px-2.5 py-1 text-[11px] font-semibold text-white transition hover:bg-white/15 disabled:opacity-50"
            >
              {bulkBusy ? "Working..." : "Resend selected"}
            </button>
            <button
              type="button"
              disabled={bulkBusy}
              onClick={() => setBulkRevokeOpen(true)}
              className="cursor-pointer rounded-lg border border-rose-500/30 bg-rose-500/15 px-2.5 py-1 text-[11px] font-semibold text-rose-300 transition hover:bg-rose-500/25 disabled:opacity-50"
            >
              Revoke selected
            </button>
          </div>
        )}
      </div>

      {/* Content */}
      {loading ? (
        <div className="flex h-64 items-center justify-center rounded-xl border border-white/5 bg-[#0e0f15] text-sm text-slate-400">
          <div className="flex items-center gap-2">
            <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
            <span>Loading pending invites...</span>
          </div>
        </div>
      ) : invitations.length === 0 ? (
        <div className="flex h-72 flex-col items-center justify-center space-y-3 rounded-xl border border-white/5 bg-[#0e0f15] text-center">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-white/5 text-slate-400">
            <svg
              className="h-6 w-6"
              fill="none"
              viewBox="0 0 24 24"
              stroke="currentColor"
              strokeWidth={1.5}
            >
              <path
                strokeLinecap="round"
                strokeLinejoin="round"
                d="M18 18.72a9.094 9.094 0 003.741-.479 3 3 0 00-4.682-2.72m.94 3.198l.001.031c0 .225-.012.447-.037.666A11.944 11.944 0 0112 21c-2.17 0-4.207-.576-5.963-1.584A6.062 6.062 0 016 18.719m12 0a5.971 5.971 0 00-.941-3.197m0 0A5.995 5.995 0 0012 12.75a5.995 5.995 0 00-5.058 2.772m0 0a5.97 5.97 0 00-.942 3.197m0 0A9.093 9.093 0 012.25 18.24a3 3 0 014.682-2.72m.94 3.198l.002.031c0 .225.012.447.037.666A11.944 11.944 0 0012 21c2.17 0 4.207-.576 5.963-1.584M15 8.25a3 3 0 11-6 0 3 3 0 016 0zm6 3a2.25 2.25 0 11-4.5 0 2.25 2.25 0 014.5 0zm-13.5 0a2.25 2.25 0 11-4.5 0 2.25 2.25 0 014.5 0z"
              />
            </svg>
          </div>
          <h3 className="text-base font-semibold text-white">
            {hasFilters ? "No matching invitations" : "No invites yet"}
          </h3>
          <p className="text-xs text-slate-400">
            {hasFilters
              ? "Try adjusting your search or status filter."
              : "Invite teammates individually or import a CSV to work together on NexusHub."}
          </p>
        </div>
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/5 bg-[#0e0f15]">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-white/5 bg-[#12131a] text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500">
                <th className="w-10 px-4 py-3">
                  <DarkCheckbox
                    checked={allSelected}
                    indeterminate={someSelected}
                    onChange={toggleSelectAll}
                    ariaLabel="Select all invitations"
                  />
                </th>
                <th className="px-4 py-3">Email</th>
                <th className="px-4 py-3">Role</th>
                <th className="px-4 py-3">Seat</th>
                <th className="px-4 py-3">Invited by</th>
                <th className="px-4 py-3">Status &amp; Expiry</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/4 text-slate-300">
              {invitations.map((inv) => {
                const expired = isInvitationExpired(inv);
                const isBusy = actionLoadingId === inv.id || bulkBusy;
                const isCopied = copiedId === inv.id;
                const exactExpiry = inv.expiresAt
                  ? formatWorkspaceTimestamp(inv.expiresAt, timezone)
                  : undefined;
                return (
                  <tr
                    key={inv.id}
                    className="transition hover:bg-white/[0.025]"
                  >
                    <td className="px-4 py-3.5">
                      <DarkCheckbox
                        checked={selectedIds.has(inv.id)}
                        onChange={() => toggleSelectRow(inv.id)}
                        ariaLabel={`Select invitation for ${inv.email}`}
                      />
                    </td>
                    <td className="px-4 py-3.5 font-medium text-white">
                      {inv.email}
                    </td>
                    <td className="px-4 py-3.5">
                      <span className="rounded-md border border-indigo-500/20 bg-indigo-500/10 px-2.5 py-1 text-[10px] font-bold text-indigo-300">
                        {inv.customRoleName || inv.role}
                      </span>
                    </td>
                    <td className="px-4 py-3.5">
                      <span className="rounded-md border border-white/10 bg-white/5 px-2.5 py-1 text-[10px] font-medium text-slate-300">
                        {inv.seatType === "FULL_SEAT" ? "FULL" : "LITE"}
                      </span>
                    </td>
                    <td className="px-4 py-3.5 text-slate-400">
                      {inv.invitedByName || "—"}
                    </td>
                    <td className="px-4 py-3.5">
                      <div
                        className="flex flex-col gap-0.5"
                        title={exactExpiry}
                      >
                        <span
                          className={`inline-flex w-fit items-center gap-1 rounded-md border px-2 py-0.5 text-[10px] font-semibold ${
                            expired
                              ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
                              : "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                          }`}
                        >
                          <span
                            className={`h-1.5 w-1.5 rounded-full ${
                              expired ? "bg-amber-400" : "bg-emerald-400"
                            }`}
                          />
                          {expired ? "Expired" : "Pending"}
                        </span>
                        <span className="text-[11px] text-slate-400">
                          {formatRelativeExpiry(inv.expiresAt)}
                        </span>
                      </div>
                    </td>
                    <td className="px-4 py-3.5 text-right">
                      <div className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => void handleResend(inv, true)}
                          disabled={isBusy}
                          title="Refresh token & copy fresh invite link"
                          className={`cursor-pointer rounded-lg border px-2.5 py-1.5 text-[11px] font-semibold transition disabled:opacity-50 ${
                            isCopied
                              ? "border-emerald-500/35 bg-emerald-500/15 text-emerald-300"
                              : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
                          }`}
                        >
                          {isCopied ? "Copied ✓" : "Copy link"}
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleResend(inv, false)}
                          disabled={isBusy}
                          className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-2.5 py-1.5 text-[11px] font-semibold text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-50"
                        >
                          {actionLoadingId === inv.id
                            ? "Resending..."
                            : "Resend"}
                        </button>
                        <button
                          type="button"
                          onClick={() => setRevokeModalTarget(inv)}
                          disabled={isBusy}
                          className="cursor-pointer rounded-lg border border-red-500/20 bg-red-500/10 px-2.5 py-1.5 text-[11px] font-semibold text-red-400 transition hover:bg-red-500/20 disabled:opacity-50"
                        >
                          Revoke
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Single Revoke ConfirmModal */}
      <ConfirmModal
        isOpen={!!revokeModalTarget}
        title="Revoke invitation?"
        description={`Are you sure you want to revoke the invitation for "${revokeModalTarget?.email || "this user"}"? The invitation link sent will no longer be valid.`}
        confirmText="Revoke Invitation"
        cancelText="Cancel"
        variant="danger"
        isLoading={actionLoadingId === revokeModalTarget?.id}
        onConfirm={confirmRevoke}
        onClose={() => setRevokeModalTarget(null)}
      />

      {/* Bulk Revoke ConfirmModal */}
      <ConfirmModal
        isOpen={bulkRevokeOpen}
        title={`Revoke ${selectedIds.size} invitation${selectedIds.size > 1 ? "s" : ""}?`}
        description="The selected invitation links will be permanently invalidated and cannot be used to join the workspace."
        confirmText="Revoke Selected"
        cancelText="Cancel"
        variant="danger"
        isLoading={bulkBusy}
        onConfirm={confirmBulkRevoke}
        onClose={() => setBulkRevokeOpen(false)}
      />
    </div>
  );
}
