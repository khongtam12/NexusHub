"use client";

import { useEffect, useState } from "react";
import { membershipService, PendingInvitation } from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";

export function InvitedTab() {
  const [invitations, setInvitations] = useState<PendingInvitation[]>([]);
  const [loading, setLoading] = useState(true);
  const [actionLoadingId, setActionLoadingId] = useState<string | null>(null);
  const [revokeModalTarget, setRevokeModalTarget] = useState<PendingInvitation | null>(null);

  const tenantId =
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") : null) ||
    useAuthStore.getState().user?.lastActiveTenantId ||
    "";
  const agentId =
    useAuthStore.getState().user?.agentId ||
    useAuthStore.getState().user?.id ||
    "";

  const fetchPendingInvitations = async () => {
    if (!tenantId) return;
    try {
      setLoading(true);
      const list = await membershipService.getPendingInvitations(tenantId, agentId);
      setInvitations(list || []);
    } catch (err) {
      console.error("Failed to fetch pending invitations:", err);
      toast.error("Failed to load pending invitations.");
      setInvitations([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void (async () => {
      await fetchPendingInvitations();
    })();
  }, [tenantId, agentId]);

  const handleResend = async (id: string) => {
    try {
      setActionLoadingId(id);
      await membershipService.resendInvitation(id);
      toast.success("Resent invitation email successfully!");
    } catch (err) {
      console.error("Failed to resend:", err);
      toast.error("Failed to resend invitation.");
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
      setInvitations((prev) => prev.filter((item) => item.id !== id));
      toast.success("Revoked invitation successfully!");
      setRevokeModalTarget(null);
    } catch (err) {
      console.error("Failed to revoke:", err);
      toast.error("Failed to revoke invitation.");
    } finally {
      setActionLoadingId(null);
    }
  };

  if (loading) {
    return (
      <div className="flex h-64 items-center justify-center text-sm text-slate-400">
        <div className="flex items-center gap-2">
          <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
          <span>Loading pending invites...</span>
        </div>
      </div>
    );
  }

  if (invitations.length === 0) {
    return (
      <div className="flex h-80 flex-col items-center justify-center space-y-3 text-center">
        <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-white/5 text-slate-400">
          <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.5}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M18 18.72a9.094 9.094 0 003.741-.479 3 3 0 00-4.682-2.72m.94 3.198l.001.031c0 .225-.012.447-.037.666A11.944 11.944 0 0112 21c-2.17 0-4.207-.576-5.963-1.584A6.062 6.062 0 016 18.719m12 0a5.971 5.971 0 00-.941-3.197m0 0A5.995 5.995 0 0012 12.75a5.995 5.995 0 00-5.058 2.772m0 0a5.97 5.97 0 00-.942 3.197m0 0A9.093 9.093 0 012.25 18.24a3 3 0 014.682-2.72m.94 3.198l.002.031c0 .225.012.447.037.666A11.944 11.944 0 0012 21c2.17 0 4.207-.576 5.963-1.584M15 8.25a3 3 0 11-6 0 3 3 0 016 0zm6 3a2.25 2.25 0 11-4.5 0 2.25 2.25 0 014.5 0zm-13.5 0a2.25 2.25 0 11-4.5 0 2.25 2.25 0 014.5 0z" />
          </svg>
        </div>
        <h3 className="text-base font-semibold text-white">No invites yet</h3>
        <p className="text-xs text-slate-400">Invite a teammate to work with you on NexusHub</p>
      </div>
    );
  }

  return (
    <div className="mt-4 overflow-hidden rounded-t-xl border border-white/5 bg-[#0e0f15]">
      <table className="w-full text-left text-xs">
        <thead>
          <tr className="border-b border-white/5 bg-[#12131a] text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500">
            <th className="px-4 py-3">Email</th>
            <th className="px-4 py-3">Role</th>
            <th className="px-4 py-3">Seat Type</th>
            <th className="px-4 py-3">Expires At</th>
            <th className="px-4 py-3 text-right">Actions</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-white/4 text-slate-300">
          {invitations.map((inv) => (
            <tr key={inv.id} className="hover:bg-white/[0.025] transition">
              <td className="px-4 py-3.5 font-medium text-white">{inv.email}</td>
              <td className="px-4 py-3.5">
                <span className="rounded-md bg-indigo-500/10 px-2.5 py-1 text-[10px] font-bold text-indigo-400 border border-indigo-500/20">
                  {inv.customRoleName || inv.role}
                </span>
              </td>
              <td className="px-4 py-3.5">
                <span className="rounded-md bg-white/5 px-2.5 py-1 text-[10px] font-medium text-slate-300 border border-white/10">
                  {inv.seatType === "FULL_SEAT" ? "FULL" : "LITE"}
                </span>
              </td>
              <td className="px-4 py-3.5 text-slate-400">
                {inv.expiresAt ? new Date(inv.expiresAt).toLocaleString() : "-"}
              </td>
              <td className="px-4 py-3.5 text-right space-x-2">
                <button
                  type="button"
                  onClick={() => handleResend(inv.id)}
                  disabled={actionLoadingId === inv.id}
                  className="rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-[11px] font-semibold text-slate-300 hover:bg-white/10 hover:text-white transition disabled:opacity-50"
                >
                  {actionLoadingId === inv.id ? "Resending..." : "Resend"}
                </button>
                <button
                  type="button"
                  onClick={() => setRevokeModalTarget(inv)}
                  disabled={actionLoadingId === inv.id}
                  className="rounded-lg border border-red-500/20 bg-red-500/10 px-3 py-1.5 text-[11px] font-semibold text-red-400 hover:bg-red-500/20 transition disabled:opacity-50"
                >
                  Revoke
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      {/* ConfirmModal xác nhận Thu hồi */}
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
    </div>
  );
}
