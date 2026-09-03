"use client";

import { useState, useRef, useEffect } from "react";
import { useRouter } from "next/navigation";
import { InviteTeammateModal } from "./invite-teammate-modal";

interface Teammate {
  id: string;
  name: string;
  email: string;
  avatarInitials: string;
  avatarColor: string;
  status: "Active" | "Inactive" | "Invited";
  seat: "FULL" | "LITE" | "-";
  copilotAccess: "Unlimited" | "Limited" | "None";
  permission: "Complete Access" | "Can view only" | "Custom";
  teams: string;
  twoFa: "Enabled" | "Disabled";
  alias: string;
  online: boolean;
}

const MOCK_TEAMMATES: Teammate[] = [
  {
    id: "1",
    name: "Tâm Không",
    email: "khongtam53@gmail.com",
    avatarInitials: "TK",
    avatarColor: "#3b5998",
    status: "Active",
    seat: "FULL",
    copilotAccess: "Unlimited",
    permission: "Complete Access",
    teams: "-",
    twoFa: "Disabled",
    alias: "-",
    online: true,
  },
];

const TABS = [
  { id: "teammates", label: "Teammates" },
  { id: "invited", label: "Invited" },
  { id: "roles", label: "Roles" },
  { id: "scim", label: "SCIM Provisioning" },
  { id: "logs", label: "Activity logs" },
];

// ─── Sub-components ──────────────────────────────────────────────────────────

function StatusBadge({ status }: { status: Teammate["status"] }) {
  const config = {
    Active: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
    Inactive: "border-slate-600/40 bg-slate-700/20 text-slate-500",
    Invited: "border-sky-500/30 bg-sky-500/10 text-sky-400",
  };
  return (
    <span
      className={[
        "inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-semibold",
        config[status],
      ].join(" ")}
    >
      {status}
      <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3">
        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
      </svg>
    </span>
  );
}

function FilterBadge({ icon, label }: { icon: React.ReactNode; label: string }) {
  return (
    <button
      type="button"
      className="flex items-center gap-1.5 rounded-xl border border-white/8 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/8 hover:text-white transition"
    >
      <span className="text-slate-500">{icon}</span>
      {label}
    </button>
  );
}

function NewTeammateDropdown({ onInvite }: { onInvite: () => void }) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const h = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", h);
    return () => document.removeEventListener("mousedown", h);
  }, []);

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className="flex items-center gap-2 rounded-xl bg-white px-4 py-1.5 text-sm font-semibold text-black shadow hover:bg-slate-100 transition"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4 w-4">
          <line x1="12" y1="5" x2="12" y2="19" />
          <line x1="5" y1="12" x2="19" y2="12" />
        </svg>
        New teammate
        <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute right-0 top-full z-50 mt-1.5 w-52 rounded-xl border border-white/10 bg-[#16181f] py-1.5 shadow-[0_20px_60px_rgba(0,0,0,0.6)]">
          <button
            type="button"
            onClick={() => { setOpen(false); onInvite(); }}
            className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-sm text-slate-300 hover:bg-white/5 hover:text-white transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 text-slate-500">
              <line x1="12" y1="5" x2="12" y2="19" />
              <line x1="5" y1="12" x2="19" y2="12" />
            </svg>
            Add new teammate
          </button>
          <button
            type="button"
            className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-sm text-slate-300 hover:bg-white/5 hover:text-white transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 text-slate-500">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
              <polyline points="17 8 12 3 7 8" />
              <line x1="12" y1="3" x2="12" y2="15" />
            </svg>
            Import teammates
          </button>
        </div>
      )}
    </div>
  );
}

// ─── Main Component ───────────────────────────────────────────────────────────
export function TeammatesSettings() {
  const router = useRouter();
  const [activeTab, setActiveTab] = useState("teammates");
  const [search, setSearch] = useState("");
  const [inviteOpen, setInviteOpen] = useState(false);
  const [teammates] = useState<Teammate[]>(MOCK_TEAMMATES);

  const filtered = teammates.filter(
    (t) =>
      t.name.toLowerCase().includes(search.toLowerCase()) ||
      t.email.toLowerCase().includes(search.toLowerCase())
  );

  return (
    <>
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        {/* ── Header ─────────────────────────────────────────────────────── */}
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500/10 text-indigo-400">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4.5 w-4.5">
                <path d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87" />
                <circle cx="12" cy="7" r="4" />
                <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
            </span>
            <h1 className="text-lg font-bold tracking-tight text-white">Teammates</h1>
          </div>

          <div className="flex items-center gap-3">
            {/* Learn button */}
            <button
              type="button"
              className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-1.5 text-sm font-medium text-slate-300 hover:bg-white/8 hover:text-white transition"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4">
                <path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" />
                <path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" />
              </svg>
              Learn
              <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-500">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
              </svg>
            </button>

            <NewTeammateDropdown onInvite={() => router.push("/dashboard/settings/teammates/invite")} />
          </div>
        </div>

        {/* ── Scrollable Body ─────────────────────────────────────────────── */}
        <div className="flex-1 overflow-y-auto">
          {/* ── Onboarding Banner ──────────────────────────────────────────── */}
          <div className="relative mx-6 mt-6 overflow-hidden rounded-2xl border border-white/5 bg-[#12131a]">
            <div className="flex flex-col gap-4 p-7 lg:max-w-[56%]">
              <div>
                <h2 className="text-lg font-bold text-white">Invite your teammates to Intercom</h2>
                <p className="mt-1.5 text-sm text-slate-400 leading-relaxed">
                  You can add them one by one or upload many with a CSV file. You'll also be able to set up their permissions and roles.
                </p>
              </div>
              <button
                type="button"
                id="add-new-teammates-banner-btn"
                onClick={() => router.push("/dashboard/settings/teammates/invite")}
                className="inline-flex items-center gap-2 self-start rounded-xl border border-white/10 bg-white/8 px-4 py-2 text-sm font-semibold text-white hover:bg-white/12 transition"
              >
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4 w-4">
                  <line x1="12" y1="5" x2="12" y2="19" />
                  <line x1="5" y1="12" x2="19" y2="12" />
                </svg>
                Add new teammates
              </button>
            </div>

            {/* Decorative illustration */}
            <div className="absolute bottom-0 right-0 hidden lg:flex h-full w-[44%] items-end justify-center overflow-hidden">
              <div className="relative mb-0 flex h-[140px] w-full items-end justify-center">
                {/* Background blue card */}
                <div className="absolute bottom-0 right-6 h-[130px] w-[220px] rounded-t-2xl bg-gradient-to-br from-[#2563eb] to-[#1d4ed8] flex flex-col items-start justify-end p-5">
                  {/* Chat dots icon */}
                  <div className="mb-4 flex items-center gap-1.5">
                    <span className="h-3 w-3 rounded-full bg-white/90" />
                    <span className="h-3 w-3 rounded-full bg-white/60" />
                    <span className="h-3 w-3 rounded-full bg-white/30" />
                  </div>
                  <p className="text-[18px] font-bold leading-tight text-white">
                    Hello, there!<br />How can we help?
                  </p>
                </div>
                {/* Avatar bubbles */}
                <div className="absolute right-8 top-4 flex -space-x-2">
                  {["#e879f9", "#fb923c", "#34d399"].map((color, i) => (
                    <div
                      key={i}
                      className="h-9 w-9 rounded-full border-2 border-[#12131a] flex items-center justify-center text-xs font-bold text-white shadow-lg"
                      style={{ backgroundColor: color }}
                    >
                      {["A", "B", "C"][i]}
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>

          {/* ── Sub-Tabs ────────────────────────────────────────────────────── */}
          <div className="mx-6 mt-5 flex border-b border-white/5">
            {TABS.map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={[
                  "relative px-4 pb-3 pt-1 text-sm font-medium transition",
                  activeTab === tab.id
                    ? "text-orange-400"
                    : "text-slate-400 hover:text-white",
                ].join(" ")}
              >
                {tab.label}
                {activeTab === tab.id && (
                  <span className="absolute bottom-0 left-0 right-0 h-[2px] rounded-full bg-orange-500" />
                )}
              </button>
            ))}
          </div>

          {/* ── Filters Row ─────────────────────────────────────────────────── */}
          <div className="mx-6 mt-4 flex flex-wrap items-center gap-2">
            {/* Search */}
            <div className="relative">
              <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
                </svg>
              </span>
              <input
                type="text"
                id="search-teammates"
                placeholder="Search teammates"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                className="h-9 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white placeholder:text-slate-500 outline-none transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20 w-44"
              />
            </div>

            <FilterBadge
              icon={<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" className="h-3.5 w-3.5"><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></svg>}
              label="Status is Any"
            />
            <FilterBadge
              icon={<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" className="h-3.5 w-3.5"><line x1="4" y1="6" x2="20" y2="6" /><line x1="4" y1="12" x2="20" y2="12" /><line x1="4" y1="18" x2="20" y2="18" /></svg>}
              label="Seat is Any"
            />
            <FilterBadge
              icon={<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" className="h-3.5 w-3.5"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /></svg>}
              label="Team inbox is Any"
            />
            <FilterBadge
              icon={<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" className="h-3.5 w-3.5"><circle cx="12" cy="12" r="10" /><path d="M12 8v4l3 3" /></svg>}
              label="Copilot access is Any"
            />
            <FilterBadge
              icon={<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" className="h-3.5 w-3.5"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" /><circle cx="12" cy="7" r="4" /></svg>}
              label="Alias is Any"
            />
          </div>

          {/* ── Table ───────────────────────────────────────────────────────── */}
          <div className="mx-6 mt-4 mb-6">
            {/* Row count + Export */}
            <div className="mb-3 flex items-center gap-3">
              <span className="text-sm font-bold text-white">
                {filtered.length} teammate{filtered.length !== 1 ? "s" : ""}
              </span>
              <button
                type="button"
                className="flex items-center gap-1.5 rounded-xl border border-white/8 bg-white/5 px-3 py-1 text-xs font-medium text-slate-400 hover:bg-white/8 hover:text-white transition"
              >
                <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 0 0 3 3h10a3 3 0 0 0 3-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4" />
                </svg>
                Export CSV
              </button>
            </div>

            {/* Table header */}
            <div className="rounded-t-xl overflow-hidden border border-white/5 bg-[#0e0f15]">
              <table className="w-full text-left">
                <thead>
                  <tr className="border-b border-white/5 bg-[#12131a]">
                    {[
                      { key: "name", label: "Name", hint: false, sortable: true },
                      { key: "status", label: "Status", hint: false },
                      { key: "seat", label: "Seat", hint: true },
                      { key: "copilot", label: "Copilot access", hint: true },
                      { key: "permission", label: "Permission", hint: false },
                      { key: "teams", label: "Teams", hint: false },
                      { key: "twofa", label: "2fa", hint: true },
                      { key: "alias", label: "Alias", hint: true },
                    ].map((col) => (
                      <th
                        key={col.key}
                        className="px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500 whitespace-nowrap"
                      >
                        <span className="flex items-center gap-1">
                          {col.label}
                          {col.hint && (
                            <span className="flex h-3.5 w-3.5 items-center justify-center rounded-full border border-slate-700 text-slate-600 text-[9px]">?</span>
                          )}
                          {col.sortable && (
                            <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3 text-slate-600">
                              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M7 16V4m0 0L3 8m4-4l4 4m6 0v12m0 0l4-4m-4 4l-4-4" />
                            </svg>
                          )}
                        </span>
                      </th>
                    ))}
                  </tr>
                </thead>

                <tbody className="divide-y divide-white/4">
                  {filtered.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="px-4 py-12 text-center text-sm text-slate-500">
                        No teammates found
                      </td>
                    </tr>
                  ) : (
                    filtered.map((tm) => (
                      <tr
                        key={tm.id}
                        className="group hover:bg-white/[0.025] transition"
                      >
                        {/* Name + Email */}
                        <td className="px-4 py-3.5">
                          <div className="flex items-center gap-3">
                            {/* Avatar */}
                            <div className="relative shrink-0">
                              <div
                                className="flex h-9 w-9 items-center justify-center rounded-full text-xs font-bold text-white shadow"
                                style={{ backgroundColor: tm.avatarColor }}
                              >
                                {tm.avatarInitials}
                              </div>
                              {/* Online Dot */}
                              <span
                                className={[
                                  "absolute -bottom-0.5 -right-0.5 h-2.5 w-2.5 rounded-full border-2 border-[#0e0f15]",
                                  tm.online ? "bg-emerald-400" : "bg-slate-600",
                                ].join(" ")}
                              />
                            </div>
                            <div className="min-w-0">
                              <div className="text-sm font-semibold text-white">{tm.name}</div>
                              <div className="text-xs text-slate-500 truncate">{tm.email}</div>
                            </div>
                          </div>
                        </td>

                        {/* Status */}
                        <td className="px-4 py-3.5">
                          <StatusBadge status={tm.status} />
                        </td>

                        {/* Seat */}
                        <td className="px-4 py-3.5">
                          <span className="text-sm font-semibold text-slate-300">{tm.seat}</span>
                        </td>

                        {/* Copilot Access */}
                        <td className="px-4 py-3.5">
                          <button
                            type="button"
                            className="flex items-center gap-1.5 text-sm text-slate-300 hover:text-white transition"
                          >
                            {tm.copilotAccess}
                            <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-600">
                              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
                            </svg>
                          </button>
                        </td>

                        {/* Permission */}
                        <td className="px-4 py-3.5">
                          <span className="text-sm text-slate-300">{tm.permission}</span>
                        </td>

                        {/* Teams */}
                        <td className="px-4 py-3.5">
                          <span className="text-sm text-slate-500">{tm.teams}</span>
                        </td>

                        {/* 2FA */}
                        <td className="px-4 py-3.5">
                          <span
                            className={[
                              "text-sm font-medium",
                              tm.twoFa === "Enabled" ? "text-emerald-400" : "text-slate-500",
                            ].join(" ")}
                          >
                            {tm.twoFa}
                          </span>
                        </td>

                        {/* Alias */}
                        <td className="px-4 py-3.5">
                          <span className="text-sm text-slate-500">{tm.alias}</span>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </div>

      {/* ── Invite Modal ─────────────────────────────────────────────────────── */}
      <InviteTeammateModal
        open={inviteOpen}
        onClose={() => setInviteOpen(false)}
      />
    </>
  );
}
