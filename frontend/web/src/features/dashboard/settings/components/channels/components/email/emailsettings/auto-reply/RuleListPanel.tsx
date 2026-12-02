"use client";

import { useRef, useState, useEffect } from "react";
import {
  SearchOutlined,
  LoadingOutlined,
  PlusOutlined,
  DownOutlined,
  CheckOutlined,
  DeleteOutlined,
  EditOutlined,
  SlidersOutlined,
  MailOutlined,
  InboxOutlined,
  GlobalOutlined,
  ClockCircleOutlined,
  FileTextOutlined,
} from "@ant-design/icons";
import type { RuleListPanelProps, ActiveRuleStatusFilter } from "./types";

const STATUS_OPTIONS: {
  key: ActiveRuleStatusFilter;
  label: string;
  dotClass: string;
  triggerClass: string;
}[] = [
  {
    key: "ALL",
    label: "All rules",
    dotClass: "",
    triggerClass: "border-white/8 text-slate-400",
  },
  {
    key: "ENABLED",
    label: "Enabled",
    dotClass: "bg-emerald-400",
    triggerClass: "border-emerald-500/35 text-emerald-300 bg-emerald-500/10",
  },
  {
    key: "DISABLED",
    label: "Disabled",
    dotClass: "bg-slate-500",
    triggerClass: "border-slate-500/25 text-slate-400 bg-slate-700/25",
  },
];

function StatusDropdown({
  value,
  onChange,
}: {
  value: ActiveRuleStatusFilter;
  onChange: (v: ActiveRuleStatusFilter) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    function onClickOutside(e: MouseEvent) {
      if (ref.current && !ref.current.contains(e.target as Node))
        setOpen(false);
    }
    if (open) document.addEventListener("mousedown", onClickOutside);
    return () => document.removeEventListener("mousedown", onClickOutside);
  }, [open]);

  const current = STATUS_OPTIONS.find((o) => o.key === value)!;

  return (
    <div ref={ref} className="relative flex-shrink-0">
      <button
        onClick={() => setOpen((p) => !p)}
        className={`flex items-center gap-1.5 rounded-lg border px-2.5 py-[7px] text-[11px] font-semibold
            bg-[#181A27] transition-all duration-150 hover:brightness-110 active:scale-95 whitespace-nowrap
            ${current.triggerClass}`}
      >
        {current.dotClass && (
          <span className={`w-1.5 h-1.5 rounded-full ${current.dotClass}`} />
        )}
        {current.label}
        <DownOutlined
          className={`text-[10px] transition-transform duration-200 ${open ? "rotate-180" : ""}`}
        />
      </button>

      {open && (
        <div
          className="absolute right-0 top-full mt-1.5 z-50 w-36
            rounded-xl border border-white/8 bg-[#1A1C2A]
            shadow-2xl shadow-black/60
            animate-in fade-in slide-in-from-top-1 duration-150"
        >
          <div className="p-1">
            {STATUS_OPTIONS.map((opt) => {
              const isSel = opt.key === value;
              return (
                <button
                  key={opt.key}
                  onClick={() => {
                    onChange(opt.key);
                    setOpen(false);
                  }}
                  className={`w-full flex items-center gap-2 rounded-lg px-2.5 py-2
                      text-[11px] font-medium transition-colors
                      ${
                        isSel
                          ? "bg-white/8 text-white"
                          : "text-slate-400 hover:bg-white/5 hover:text-white"
                      }`}
                >
                  <span
                    className={`w-1.5 h-1.5 rounded-full flex-shrink-0 ${
                      opt.dotClass || "border border-slate-600"
                    }`}
                  />
                  <span className="flex-1 text-left">{opt.label}</span>
                  {isSel && (
                    <CheckOutlined className="text-[11px] text-[#F48A5B] flex-shrink-0" />
                  )}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}

function getScopeIcon(scopeType: string) {
  switch (scopeType) {
    case "WORKSPACE":
      return GlobalOutlined;
    case "INBOX":
      return InboxOutlined;
    case "CHANNEL":
      return MailOutlined;
    default:
      return GlobalOutlined;
  }
}

function getTriggerLabel(triggerType: string) {
  switch (triggerType) {
    case "ALWAYS":
      return "Always";
    case "FIRST_MESSAGE_ONLY":
      return "First msg";
    case "OUTSIDE_OFFICE_HOURS":
      return "Outside hours";
    case "HOLIDAY":
      return "Holiday";
    default:
      return triggerType;
  }
}

export function RuleListPanel({
  rules,
  loading,
  loadingMore,
  search,
  filtered,
  activeStatus,
  totalItems,
  hasNext,
  selectedId,
  compact = true,
  togglingId,
  onSearchChange,
  onStatusChange,
  onLoadMore,
  onEdit,
  onToggle,
  onDelete,
  onCreate,
}: RuleListPanelProps) {
  const loadMoreRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const target = loadMoreRef.current;
    if (!target || !hasNext || loading || loadingMore) return;

    const observer = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) {
          onLoadMore();
        }
      },
      {
        root: target.parentElement,
        rootMargin: "80px",
        threshold: 0.1,
      },
    );

    observer.observe(target);
    return () => observer.disconnect();
  }, [hasNext, loading, loadingMore, onLoadMore]);

  return (
    <div
      className={`flex flex-col h-full transition-all duration-200 ${
        compact
          ? "w-80 min-w-[300px] border-r border-slate-800/80 bg-[#0f111a]"
          : "flex-1 bg-[#14151b]"
      }`}
    >
      {/* ── Toolbar ────────────────────────────────────────────── */}
      <div className="px-4 py-3 border-b border-slate-800/80 shrink-0">
        <div className={compact ? "space-y-2" : "flex items-center gap-2"}>
          <div className="relative flex-1 min-w-0">
            <SearchOutlined className="absolute left-3 top-1/2 -translate-y-1/2 text-[13px] text-slate-500 pointer-events-none" />
            <input
              type="text"
              placeholder="Search rules..."
              value={search}
              onChange={(e) => onSearchChange(e.target.value)}
              className="w-full rounded-lg bg-[#181A27] border border-white/6 pl-8 pr-3 py-[7px]
                  text-[11px] text-white placeholder:text-slate-600
                  outline-none focus:border-[#F48A5B]/40 focus:bg-[#1D1F2A]
                  transition-all duration-150"
            />
          </div>

          <div
            className={
              compact
                ? "flex items-center justify-between gap-2"
                : "flex items-center gap-2 shrink-0"
            }
          >
            <StatusDropdown value={activeStatus} onChange={onStatusChange} />
            <button
              type="button"
              onClick={onCreate}
              className="flex items-center gap-1.5 rounded-lg px-2.5 py-[7px] text-[11px] font-semibold
                  bg-[#F48A5B] text-white hover:bg-[#f37b44] active:scale-95 transition-all shadow-sm shrink-0 cursor-pointer"
              title="Create new auto-reply rule"
            >
              <PlusOutlined className="text-[12px]" />
              <span>{compact ? "New" : "New rule"}</span>
            </button>
          </div>
        </div>
      </div>

      {/* ── Rule List ──────────────────────────────────────────── */}
      <div className="flex-1 overflow-y-auto p-3.5">
        {loading && filtered.length === 0 ? (
          <div className="flex items-center justify-center py-16">
            <LoadingOutlined className="text-[18px] animate-spin text-[#F48A5B]" />
          </div>
        ) : filtered.length === 0 ? (
          <div className="flex flex-col items-center justify-center py-14 px-4 text-center">
            <div className="w-11 h-11 rounded-2xl bg-[#1D1F2A] border border-white/8 flex items-center justify-center mb-3 text-slate-500">
              <SlidersOutlined className="text-[18px]" />
            </div>
            <p className="text-sm font-medium text-slate-300">No rules found</p>
            <p className="text-xs text-slate-500 mt-1 max-w-xs">
              {search || activeStatus !== "ALL"
                ? "Try adjusting your search or filters."
                : "Create your first auto-reply rule to automatically respond to inbound emails."}
            </p>
            {!search && activeStatus === "ALL" && (
              <button
                type="button"
                onClick={onCreate}
                className="mt-3 inline-flex items-center gap-1.5 rounded-xl bg-[#F48A5B] px-3.5 py-2 text-xs font-semibold text-white hover:bg-[#f37b44] transition active:scale-95 cursor-pointer"
              >
                <PlusOutlined className="text-[12px]" />
                <span>Create Rule</span>
              </button>
            )}
          </div>
        ) : (
          <>
            <div
              className={
                compact ? "space-y-2" : "grid grid-cols-1 md:grid-cols-2 gap-3"
              }
            >
              {filtered.map((rule) => {
                const isSelected = selectedId === rule.id;
                const ScopeIcon = getScopeIcon(rule.scopeType);
                const isToggling = togglingId === rule.id;

                return (
                  <div
                    key={rule.id}
                    onClick={() => onEdit(rule)}
                    className={`group relative flex flex-col p-3.5 rounded-xl border transition-all cursor-pointer ${
                      isSelected
                        ? "bg-[#1C1F2E] border-[#F48A5B]/50 shadow-[0_0_12px_rgba(244,138,91,0.15)]"
                        : "bg-[#090a0d] border-slate-800/80 hover:border-slate-700 hover:bg-[#161824]"
                    }`}
                  >
                    {/* Header: Name + Toggle Switch */}
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-2 min-w-0">
                        <span
                          className={`w-2 h-2 rounded-full flex-shrink-0 ${
                            rule.enabled ? "bg-emerald-400" : "bg-slate-600"
                          }`}
                        />
                        <h3 className="text-xs font-semibold text-white truncate">
                          {rule.name}
                        </h3>
                      </div>

                      <div
                        onClick={(e) => e.stopPropagation()}
                        className="flex items-center gap-1 shrink-0"
                      >
                        <button
                          type="button"
                          disabled={isToggling}
                          onClick={() => onToggle(rule)}
                          className={`relative inline-flex h-4 w-7 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out ${
                            rule.enabled ? "bg-[#F48A5B]" : "bg-[#2E3140]"
                          }`}
                        >
                          <span
                            className={`pointer-events-none inline-block h-3 w-3 rounded-full bg-white shadow transform transition duration-200 ease-in-out ${
                              rule.enabled ? "translate-x-3" : "translate-x-0"
                            }`}
                          />
                        </button>
                      </div>
                    </div>

                    {/* Details Badges */}
                    <div className="flex flex-wrap items-center gap-1.5 mt-2.5 text-[10px]">
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-white/5 border border-white/6 text-slate-300 font-medium">
                        <ScopeIcon className="text-[11px] text-slate-400" />
                        {rule.scopeType}
                        {rule.inboxName ? ` (${rule.inboxName})` : ""}
                      </span>

                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-blue-500/10 border border-blue-500/20 text-blue-300 font-medium">
                        <ClockCircleOutlined className="text-[11px]" />
                        {getTriggerLabel(rule.triggerType)}
                      </span>

                      <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-amber-500/10 text-amber-400 font-mono font-bold">
                        P{rule.priority}
                      </span>
                    </div>

                    {/* Template Name & Action Buttons */}
                    <div className="flex items-center justify-between gap-2 mt-3 pt-2.5 border-t border-slate-800/80 text-[11px] text-slate-400">
                      <span
                        className="inline-flex items-center gap-1.5 min-w-0 truncate"
                        title={rule.templateName}
                      >
                        <FileTextOutlined className="text-[11px] text-slate-500 shrink-0" />
                        <span className="truncate">
                          {rule.templateName || "No template"}
                        </span>
                      </span>

                      <div className="flex items-center gap-1 shrink-0">
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onEdit(rule);
                          }}
                          className="p-1 rounded-md text-slate-400 hover:text-white hover:bg-white/10 transition cursor-pointer"
                          title="Edit rule"
                        >
                          <EditOutlined className="text-[12px]" />
                        </button>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onDelete(rule);
                          }}
                          className="p-1 rounded-md text-slate-400 hover:text-rose-400 hover:bg-rose-500/10 transition cursor-pointer"
                          title="Delete rule"
                        >
                          <DeleteOutlined className="text-[12px]" />
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })}

              {!compact && (
                <button
                  type="button"
                  onClick={onCreate}
                  className="group flex flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-slate-800/90 bg-transparent min-h-[126px] hover:border-[#F48A5B]/40 hover:bg-[#F48A5B]/5 transition-all duration-200 cursor-pointer"
                >
                  <div className="w-9 h-9 rounded-xl border border-slate-800 bg-[#181A27] flex items-center justify-center group-hover:border-[#F48A5B]/40 group-hover:bg-[#F48A5B]/10 transition-all duration-200">
                    <PlusOutlined className="text-[14px] text-slate-500 group-hover:text-[#F48A5B] transition-colors" />
                  </div>
                  <div className="text-center">
                    <p className="text-[11px] font-semibold text-slate-400 group-hover:text-slate-200 transition-colors">
                      New rule
                    </p>
                    <p className="text-[10px] text-slate-600 group-hover:text-slate-500 mt-0.5 transition-colors">
                      Add an automated email reply
                    </p>
                  </div>
                </button>
              )}
            </div>

            {(loadingMore || hasNext) && (
              <div
                ref={loadMoreRef}
                className="h-8 flex items-center justify-center"
              >
                {loadingMore && (
                  <LoadingOutlined className="text-[15px] animate-spin text-[#F48A5B]" />
                )}
              </div>
            )}
          </>
        )}
      </div>

      {/* ── Footer ─────────────────────────────────────────────── */}
      <div className="px-4 py-2 border-t border-slate-800/80 text-[10px] text-slate-500 flex items-center justify-between shrink-0">
        <span>
          {filtered.length}
          {totalItems > filtered.length ? ` / ${totalItems}` : ""} rule
          {totalItems !== 1 ? "s" : ""}
        </span>
      </div>
    </div>
  );
}
