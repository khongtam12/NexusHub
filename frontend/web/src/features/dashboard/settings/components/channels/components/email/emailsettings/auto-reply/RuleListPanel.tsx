"use client";

import { useRef, useState, useEffect } from "react";
import {
  Search,
  Loader2,
  Plus,
  ChevronDown,
  Check,
  Zap,
  Trash2,
  Edit3,
  Sliders,
  Mail,
  Inbox,
  Globe,
  Clock,
  Sparkles,
} from "lucide-react";
import type { RuleListPanelProps, ActiveRuleStatusFilter } from "./types";
import type { EmailAutoReplyRule } from "@/services/email-auto-reply.service";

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
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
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
        <ChevronDown
          className={`w-3 h-3 transition-transform duration-200 ${open ? "rotate-180" : ""}`}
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
                      ${isSel
                      ? "bg-white/8 text-white"
                      : "text-slate-400 hover:bg-white/5 hover:text-white"
                    }`}
                >
                  <span
                    className={`w-1.5 h-1.5 rounded-full flex-shrink-0 ${opt.dotClass || "border border-slate-600"
                      }`}
                  />
                  <span className="flex-1 text-left">{opt.label}</span>
                  {isSel && (
                    <Check className="w-3 h-3 text-[#F48A5B] flex-shrink-0" />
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
      return Globe;
    case "INBOX":
      return Inbox;
    case "CHANNEL":
      return Mail;
    default:
      return Globe;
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
      }
    );

    observer.observe(target);
    return () => observer.disconnect();
  }, [hasNext, loading, loadingMore, onLoadMore]);

  return (
    <div className="flex flex-col w-80 min-w-[300px] border-r border-[#222436] h-full bg-[#0f111a]">
      {/* ── Header ─────────────────────────────────────────────── */}
      <div className="px-4 pt-3.5 pb-3 border-b border-[#222436] space-y-2.5 shrink-0">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            {/* <Zap className="w-4 h-4 text-[#F48A5B]" /> */}
            <h2 className="text-[13px] font-bold text-white tracking-wide">
              Auto Reply Rules
            </h2>
          </div>
          <button
            onClick={onCreate}
            className="flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#F48A5B] hover:bg-[#F07A48] text-white text-[11px] font-semibold transition active:scale-95 shadow-sm"
          >
            <Plus className="w-3.5 h-3.5" />
            New
          </button>
        </div>

        {/* Search & Filter */}
        <div className="flex items-center gap-2">
          <div className="relative flex-1 min-w-0">
            <Search className="absolute left-2.5 top-1/2 -translate-y-1/2 w-3.5 h-3.5 text-slate-600 pointer-events-none" />
            <input
              type="text"
              placeholder="Search rules..."
              value={search}
              onChange={(e) => onSearchChange(e.target.value)}
              className="w-full rounded-lg bg-[#181A27] border border-white/6 pl-8 pr-2.5 py-[6px]
                  text-[11px] text-white placeholder:text-slate-600
                  outline-none 
                  transition-all duration-150"
            />
          </div>
          <StatusDropdown value={activeStatus} onChange={onStatusChange} />
        </div>
      </div>

      {/* ── Rule List ──────────────────────────────────────────── */}
      <div className="flex-1 overflow-y-auto p-2.5 space-y-2">
        {loading && filtered.length === 0 ? (
          <div className="flex items-center justify-center py-16">
            <Loader2 className="w-5 h-5 animate-spin text-[#F48A5B]" />
          </div>
        ) : filtered.length === 0 ? (
          <div className="flex flex-col items-center justify-center py-12 px-4 text-center">
            <div className="w-10 h-10 rounded-xl bg-white/4 border border-white/6 flex items-center justify-center mb-3 text-slate-500">
              <Sliders className="w-5 h-5" />
            </div>
            <p className="text-xs font-semibold text-slate-300">No rules found</p>
            <p className="text-[11px] text-slate-500 mt-1 max-w-[200px]">
              {search || activeStatus !== "ALL"
                ? "Try adjusting your search or filters."
                : "Create your first auto reply rule to handle inbound emails."}
            </p>
            {!search && activeStatus === "ALL" && (
              <button
                onClick={onCreate}
                className="mt-3 text-xs font-semibold text-[#F48A5B] hover:underline"
              >
                + Create a rule
              </button>
            )}
          </div>
        ) : (
          <>
            {filtered.map((rule) => {
              const isSelected = selectedId === rule.id;
              const ScopeIcon = getScopeIcon(rule.scopeType);
              const isToggling = togglingId === rule.id;

              return (
                <div
                  key={rule.id}
                  onClick={() => onEdit(rule)}
                  className={`group relative flex flex-col p-3 rounded-xl border transition-all cursor-pointer ${isSelected
                    ? "bg-[#1C1F2E] border-[#F48A5B]/50 shadow-[0_0_12px_rgba(244,138,91,0.15)]"
                    : "bg-[#141622] border-white/6 hover:border-white/12 hover:bg-[#181B2A]"
                    }`}
                >
                  {/* Header: Name + Toggle Switch */}
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                      <span
                        className={`w-2 h-2 rounded-full flex-shrink-0 ${rule.enabled ? "bg-emerald-400" : "bg-slate-600"
                          }`}
                      />
                      <h3 className="text-[12px] font-bold text-white truncate  transition-colors">
                        {rule.name}
                      </h3>
                    </div>

                    <div
                      onClick={(e) => e.stopPropagation()}
                      className="flex items-center gap-1"
                    >
                      <button
                        type="button"
                        disabled={isToggling}
                        onClick={() => onToggle(rule)}
                        className={`relative inline-flex h-4 w-7 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out ${rule.enabled ? "bg-[#F48A5B]" : "bg-[#2E3140]"
                          }`}
                      >
                        <span
                          className={`pointer-events-none inline-block h-3 w-3 rounded-full bg-white shadow transform transition duration-200 ease-in-out ${rule.enabled ? "translate-x-3" : "translate-x-0"
                            }`}
                        />
                      </button>
                    </div>
                  </div>

                  {/* Details Badges */}
                  <div className="flex flex-wrap items-center gap-1.5 mt-2.5 text-[10px]">
                    {/* Scope badge */}
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-white/5 border border-white/6 text-slate-300 font-medium">
                      <ScopeIcon className="w-3 h-3 text-slate-400" />
                      {rule.scopeType}
                      {rule.inboxName ? ` (${rule.inboxName})` : ""}
                    </span>

                    {/* Trigger badge */}
                    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-blue-500/10 border border-blue-500/20 text-blue-300 font-medium">
                      <Clock className="w-3 h-3" />
                      {getTriggerLabel(rule.triggerType)}
                    </span>

                    {/* Priority */}
                    <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-amber-500/10 text-amber-400 font-mono font-bold">
                      P{rule.priority}
                    </span>
                  </div>

                  {/* Template Name & Action Buttons */}
                  <div className="flex items-center justify-between mt-2.5 pt-2 border-t border-white/4 text-[10px] text-slate-500">
                    <span className="truncate max-w-[170px]" title={rule.templateName}>
                      📄 {rule.templateName || "No template"}
                    </span>

                    <div className="flex items-center gap-1 opacity-0 group-hover:opacity-100 transition-opacity">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onEdit(rule);
                        }}
                        className="p-1 hover:text-white transition"
                        title="Edit rule"
                      >
                        <Edit3 className="w-3 h-3" />
                      </button>
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onDelete(rule);
                        }}
                        className="p-1 hover:text-red-400 transition"
                        title="Delete rule"
                      >
                        <Trash2 className="w-3 h-3" />
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}

            <div ref={loadMoreRef} className="h-8 flex items-center justify-center">
              {loadingMore && (
                <Loader2 className="w-4 h-4 animate-spin text-[#F48A5B]" />
              )}
            </div>
          </>
        )}
      </div>

      {/* ── Footer ─────────────────────────────────────────────── */}
      <div className="px-4 py-2 border-t border-[#222436] text-[10px] text-slate-500 flex items-center justify-between shrink-0">
        <span>
          {filtered.length}
          {totalItems > filtered.length ? ` / ${totalItems}` : ""} rule
          {totalItems !== 1 ? "s" : ""}
        </span>
        {/* <button
          onClick={onCreate}
          className="flex items-center gap-1 text-[#F48A5B] hover:underline font-semibold"
        >
          <Sparkles className="w-3 h-3" />
          Add Rule
        </button> */}
      </div>
    </div>
  );
}
