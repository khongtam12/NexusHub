"use client";

import { useEffect, useMemo, useState } from "react";
import { AppstoreOutlined } from "@ant-design/icons";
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
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
      <div>
        <div className="flex items-center gap-2">
          <AppstoreOutlined className="text-xs text-white" />
          <h2 className="text-sm font-bold text-white tracking-tight">Workspaces</h2>
        </div>
        <p className="text-xs text-slate-400 mt-0.5">
          Workspaces your account is affiliated with. You can switch the active workspace from the sidebar.
        </p>
      </div>

      <div>
        {failed ? (
          <div className="rounded-xl border border-rose-500/20 bg-rose-500/10 p-3 text-xs text-rose-300">
            Could not load workspaces. Please try refreshing.
          </div>
        ) : rows === null ? (
          <div className="flex items-center gap-2 py-4 text-xs text-slate-500">
            <div className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
            <span>Loading workspaces...</span>
          </div>
        ) : rows.length === 0 ? (
          <div className="rounded-xl border border-dashed border-white/10 bg-[#0d0e12] p-6 text-center text-xs text-slate-500">
            You are not a member of any workspace yet.
          </div>
        ) : (
          <div className="divide-y divide-white/5 rounded-xl border border-white/5 bg-[#0d0e12] px-4">
            {rows.map((row) => {
              const isCurrent = row.tenantId === user.lastActiveTenantId;
              const initials = (row.name || "WS")
                .split(" ")
                .map((p) => p[0])
                .join("")
                .slice(0, 2)
                .toUpperCase();
              return (
                <div key={row.tenantId} className="flex flex-wrap items-center justify-between gap-3 py-3.5 first:pt-3.5 last:pb-3.5">
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/5 text-xs font-semibold text-white border border-white/10">
                      {initials}
                    </div>
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="truncate text-xs md:text-sm font-semibold text-white">{row.name}</span>
                        {isCurrent && (
                          <span className="inline-flex items-center gap-1 rounded-md bg-indigo-500/15 border border-indigo-500/25 px-1.5 py-0.5 text-[10px] font-medium text-indigo-300">
                            <span className="h-1.5 w-1.5 rounded-full bg-indigo-400" />
                            Active
                          </span>
                        )}
                        {row.status !== "ACTIVE" && (
                          <span className="rounded-md bg-amber-500/15 border border-amber-500/25 px-1.5 py-0.5 text-[10px] font-medium text-amber-300">
                            {STATUS_LABELS[row.status] ?? row.status}
                          </span>
                        )}
                      </div>
                      <div className="mt-0.5 text-[11px] text-slate-400 font-mono">
                        Joined {row.joinedAt}
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center gap-2">
                    <span
                      className={`rounded-lg px-2.5 py-1 text-xs font-semibold border ${
                        row.role === "Owner"
                          ? "bg-purple-500/10 border-purple-500/20 text-purple-300"
                          : row.role === "Admin"
                          ? "bg-indigo-500/10 border-indigo-500/20 text-indigo-300"
                          : "bg-white/5 border-white/10 text-slate-300"
                      }`}
                    >
                      {row.role}
                    </span>
                    <span className="rounded-lg bg-white/5 border border-white/10 px-2.5 py-1 text-[11px] font-semibold text-slate-400">
                      {row.seat} Seat
                    </span>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
