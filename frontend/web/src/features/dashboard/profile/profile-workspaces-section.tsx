"use client";

import { useEffect, useMemo, useState } from "react";
import { formatServerTime } from "@/lib/datetime";
import { membershipService, type UserMembership } from "@/services/membership.service";
import type { User } from "@/services/auth.service";
import type { WorkspaceResponse } from "@/services/workspace.service";

interface WorkspaceRow {
  tenantId: string;
  name: string;
  role: string;
  seat: string;
  joinedAt: string;
  status: UserMembership["status"];
}

const ROLE_LABELS: Record<UserMembership["role"], string> = {
  OWNER: "Owner",
  ADMIN: "Admin",
  AGENT: "Agent",
  MEMBER: "Member",
  CUSTOM: "Custom",
};

const STATUS_LABELS: Record<UserMembership["status"], string> = {
  ACTIVE: "Active",
  SUSPENDED: "Suspended",
  PENDING_INVITATION: "Pending invitation",
};

function toRow(membership: UserMembership, name: string): WorkspaceRow {
  return {
    tenantId: membership.tenantId,
    name,
    role:
      membership.role === "CUSTOM" && membership.customRole?.name
        ? membership.customRole.name
        : ROLE_LABELS[membership.role] ?? membership.role,
    seat: membership.seatType === "LITE_SEAT" ? "Lite" : membership.seatType === "FULL_SEAT" ? "Full" : "-",
    joinedAt: formatServerTime(membership.joinedAt, "YYYY-MM-DD") || "-",
    status: membership.status,
  };
}

export function ProfileWorkspacesSection({
  user,
  workspaces,
  workspacesFailed,
}: {
  user: User;
  workspaces: WorkspaceResponse[] | null;
  workspacesFailed: boolean;
}) {
  const [memberships, setMemberships] = useState<UserMembership[] | null>(null);
  const [membershipsFailed, setMembershipsFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    membershipService
      .getMembershipsByUser(user.id)
      .then((loaded) => {
        if (!cancelled) setMemberships(loaded);
      })
      .catch(() => {
        if (!cancelled) setMembershipsFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, [user.id]);

  const failed = workspacesFailed || membershipsFailed;
  const rows = useMemo(() => {
    if (!workspaces || !memberships) return null;
    const names = new Map(workspaces.filter((w) => w.id).map((w) => [w.id as string, w.name]));
    return memberships
      .filter((m) => names.has(m.tenantId))
      .map((m) => toRow(m, names.get(m.tenantId) as string));
  }, [workspaces, memberships]);

  return (
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <h2 className="text-base font-semibold text-white">Workspaces</h2>
      <p className="mt-1 text-sm text-slate-400">
        Workspaces you belong to. Switch workspace from the sidebar.
      </p>

      <div className="mt-6">
        {failed ? (
          <p className="text-sm text-slate-400">Couldn&apos;t load your workspaces.</p>
        ) : rows === null ? (
          <p className="text-sm text-slate-500">Loading...</p>
        ) : rows.length === 0 ? (
          <p className="text-sm text-slate-400">You aren&apos;t a member of any workspace yet.</p>
        ) : (
          <ul className="divide-y divide-white/5">
            {rows.map((row) => (
              <li key={row.tenantId} className="flex flex-wrap items-center justify-between gap-3 py-3">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <span className="truncate text-sm font-medium text-white">{row.name}</span>
                    {row.tenantId === user.lastActiveTenantId && (
                      <span className="rounded bg-sky-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-sky-300">
                        Current
                      </span>
                    )}
                    {row.status !== "ACTIVE" && (
                      <span className="rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-amber-300">
                        {STATUS_LABELS[row.status] ?? row.status}
                      </span>
                    )}
                  </div>
                  <div className="mt-0.5 text-xs text-slate-500">Joined {row.joinedAt}</div>
                </div>
                <div className="flex items-center gap-2 text-xs">
                  <span className="rounded bg-white/5 px-2 py-0.5 font-medium text-slate-300">{row.role}</span>
                  <span className="rounded bg-white/5 px-2 py-0.5 font-medium uppercase tracking-wider text-slate-400">
                    {row.seat}
                  </span>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}
