"use client";

import { useEffect, useRef, useState } from "react";
import {
    SearchOutlined,
    LoadingOutlined,
    PlusOutlined,
    AppstoreOutlined,
    UnorderedListOutlined,
    DownOutlined,
    CheckOutlined,
} from "@ant-design/icons";
import { EmailTemplateType } from "@/services/email-template.service";
import { TYPE_META } from "./constants";
import { TemplateCard } from "./TemplateCard";
import { TemplateEmptyState } from "./TemplateEmptyState";
import type { TemplateListPanelProps, ActiveTypeFilter, ActiveStatusFilter } from "./types";

/* ── Type filter config ──────────────────────────────────────────────── */
const TYPE_FILTERS: { key: ActiveTypeFilter; label: string }[] = [
    { key: "ALL", label: "All" },
    ...Object.entries(TYPE_META).map(([k, v]) => ({
        key: k as EmailTemplateType,
        label: v.label,
    })),
];

/* ── Status dropdown options ─────────────────────────────────────────── */
const STATUS_OPTIONS: {
    key: ActiveStatusFilter;
    label: string;
    dotClass: string;
    triggerClass: string;
}[] = [
        {
            key: "ALL",
            label: "All status",
            dotClass: "",
            triggerClass: "border-white/8 text-slate-400",
        },
        {
            key: "ACTIVE",
            label: "Active",
            dotClass: "bg-emerald-400",
            triggerClass: "border-emerald-500/35 text-emerald-300 bg-emerald-500/10",
        },
        {
            key: "INACTIVE",
            label: "Inactive",
            dotClass: "bg-slate-500",
            triggerClass: "border-slate-500/25 text-slate-400 bg-slate-700/25",
        },
    ];

/* ── StatusDropdown ──────────────────────────────────────────────────── */
function StatusDropdown({
    value,
    onChange,
}: {
    value: ActiveStatusFilter;
    onChange: (v: ActiveStatusFilter) => void;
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
                <DownOutlined
                    className={`text-[10px] transition-transform duration-200 ${open ? "rotate-180" : ""}`}
                />
            </button>

            {open && (
                <div className="absolute right-0 top-full mt-1.5 z-50 w-36
                    rounded-xl border border-white/8 bg-[#1A1C2A]
                    shadow-2xl shadow-black/60
                    animate-in fade-in slide-in-from-top-1 duration-150">
                    <div className="p-1">
                        {STATUS_OPTIONS.map((opt) => {
                            const isSel = opt.key === value;
                            return (
                                <button
                                    key={opt.key}
                                    onClick={() => { onChange(opt.key); setOpen(false); }}
                                    className={`w-full flex items-center gap-2 rounded-lg px-2.5 py-2
                                        text-[11px] font-medium transition-colors
                                        ${isSel
                                            ? "bg-white/8 text-white"
                                            : "text-slate-400 hover:bg-white/5 hover:text-white"
                                        }`}
                                >
                                    <span className={`w-1.5 h-1.5 rounded-full flex-shrink-0 ${opt.dotClass || "border border-slate-600"
                                        }`} />
                                    <span className="flex-1 text-left">{opt.label}</span>
                                    {isSel && <CheckOutlined className="text-[11px] text-[#F48A5B] flex-shrink-0" />}
                                </button>
                            );
                        })}
                    </div>
                </div>
            )}
        </div>
    );
}

/* ── Main Component ──────────────────────────────────────────────────── */
export function TemplateListPanel({
    templates,
    loadingTemplates,
    loadingMoreTemplates,
    search,
    filtered,
    activeType,
    activeStatus,
    totalItems,
    hasNext,
    selectedId,
    showEditor,
    togglingId,
    onSearchChange,
    onTypeChange,
    onStatusChange,
    onLoadMore,
    onEdit,
    onToggle,
    onDelete,
    onCreate,
}: TemplateListPanelProps) {
    const pillsRef = useRef<HTMLDivElement>(null);
    const loadMoreRef = useRef<HTMLDivElement>(null);
    const [viewMode, setViewMode] = useState<"grid" | "list">("grid");

    useEffect(() => {
        const target = loadMoreRef.current;
        if (!target || !hasNext || loadingTemplates || loadingMoreTemplates) return;

        const observer = new IntersectionObserver(
            ([entry]) => {
                if (entry.isIntersecting) {
                    onLoadMore();
                }
            },
            {
                root: target.parentElement,
                rootMargin: "120px",
                threshold: 0.1,
            }
        );

        observer.observe(target);
        return () => observer.disconnect();
    }, [hasNext, loadingMoreTemplates, loadingTemplates, onLoadMore]);

    const countByType = (key: ActiveTypeFilter): number => {
        if (key === "ALL") return templates.length;
        return templates.filter((t) => t.templateType === key).length;
    };

    const effectiveMode = showEditor ? "list" : viewMode;

    return (
        <div className={`flex flex-col border-r border-[#222436] transition-all duration-300
            ${showEditor ? "w-80 min-w-[300px]" : "flex-1"}`}
        >
            {/* ── Header ─────────────────────────────────────────────── */}
            <div className="px-4 pt-3 pb-2.5 border-b border-[#222436] space-y-2">

                {/* Row 1: Search | Status dropdown | View toggle | New */}
                <div className={showEditor ? "space-y-2" : "flex items-center gap-2"}>
                    <div className="relative flex-1 min-w-0">
                        <SearchOutlined className="absolute left-3 top-1/2 -translate-y-1/2 text-[13px] text-slate-500 pointer-events-none" />
                        <input
                            type="text"
                            placeholder="Search templates…"
                            value={search}
                            onChange={(e) => onSearchChange(e.target.value)}
                            className="w-full rounded-lg bg-[#181A27] border border-white/6 pl-8 pr-3 py-[7px]
                                text-[11px] text-white placeholder:text-slate-600
                                outline-none focus:border-[#F48A5B]/40 focus:bg-[#1D1F2A]
                                transition-all duration-150"
                        />
                    </div>

                    <div className={showEditor ? "flex items-center justify-between gap-2" : "flex items-center gap-2 shrink-0"}>
                        <StatusDropdown value={activeStatus} onChange={onStatusChange} />

                        {!showEditor && (
                            <div className="flex rounded-lg border border-white/6 bg-[#181A27] p-0.5 flex-shrink-0">
                                {(["grid", "list"] as const).map((mode) => (
                                    <button
                                        key={mode}
                                        onClick={() => setViewMode(mode)}
                                        title={mode === "grid" ? "Grid view" : "List view"}
                                        className={`p-1.5 rounded-md transition-all flex items-center justify-center ${viewMode === mode
                                            ? "bg-[#F48A5B] text-white shadow-sm"
                                            : "text-slate-600 hover:text-slate-300"
                                            }`}
                                    >
                                        {mode === "grid"
                                            ? <AppstoreOutlined className="text-[13px]" />
                                            : <UnorderedListOutlined className="text-[13px]" />
                                        }
                                    </button>
                                ))}
                            </div>
                        )}

                        <button
                            onClick={onCreate}
                            className="flex items-center gap-1.5 rounded-lg px-2.5 py-[7px] text-[11px] font-semibold
                                bg-[#F48A5B] text-white hover:bg-[#f37b44] active:scale-95 transition-all shadow-sm shrink-0 cursor-pointer"
                            title="Create new template"
                        >
                            <PlusOutlined className="text-[12px]" />
                            <span className={showEditor ? "" : "hidden sm:inline"}>
                                {showEditor ? "New" : "New template"}
                            </span>
                        </button>
                    </div>
                </div>

                {/* Row 2: Type filter pills */}
                <div
                    ref={pillsRef}
                    className={`flex gap-1.5 ${showEditor ? "flex-wrap" : "overflow-x-auto scrollbar-none"}`}
                    style={{ scrollbarWidth: "none", msOverflowStyle: "none" }}
                >
                    {TYPE_FILTERS.map(({ key, label }) => {
                        const count = countByType(key);
                        const isActive = activeType === key;

                        return (
                            <button
                                key={key}
                                type="button"
                                onClick={() => onTypeChange(key)}
                                className={`flex items-center gap-1 flex-shrink-0 rounded-full px-2.5 py-1
                                    text-[11px] font-semibold whitespace-nowrap border
                                    transition-all duration-150 active:scale-95 cursor-pointer
                                    ${isActive
                                        ? "bg-[#F48A5B]/15 border-[#F48A5B]/40 text-white"
                                        : "bg-[#181A27] border-white/6 text-slate-400 hover:text-slate-200 hover:border-white/15"
                                    }`}
                            >
                                {label}
                                <span
                                    className={`inline-flex items-center justify-center min-w-[15px] h-[15px] rounded-full px-1 text-[9px] font-bold ml-0.5 ${
                                        isActive
                                            ? "bg-[#F48A5B]/25 text-[#F48A5B]"
                                            : "bg-white/6 text-slate-500"
                                    }`}
                                >
                                    {count}
                                </span>
                            </button>
                        );
                    })}
                </div>
            </div>

            {/* ── Template list / grid ────────────────────────────────── */}
            <div className="flex-1 overflow-y-auto py-3 px-3">
                {loadingTemplates && filtered.length === 0 ? (
                    <div className="flex items-center justify-center py-16">
                        <LoadingOutlined className="text-[18px] animate-spin text-[#F48A5B]" />
                    </div>
                ) : filtered.length === 0 ? (
                    <TemplateEmptyState
                        hasSearch={search.length > 0}
                        hasTypeFilter={activeType !== "ALL"}
                        compact={showEditor}
                        onClear={() => onSearchChange("")}
                        onClearType={() => onTypeChange("ALL")}
                        onCreate={onCreate}
                    />
                ) : effectiveMode === "grid" ? (
                    <>
                        <div className="grid gap-3 grid-cols-2 xl:grid-cols-3 2xl:grid-cols-4">
                            {filtered.map((t) => (
                                <TemplateCard
                                    key={t.id}
                                    template={t}
                                    isSelected={selectedId === t.id && showEditor}
                                    compact={false}
                                    togglingId={togglingId}
                                    onEdit={() => onEdit(t)}
                                    onToggle={() => onToggle(t)}
                                    onDelete={() => onDelete(t)}
                                />
                            ))}

                            {/* New template tile */}
                            <button
                                onClick={onCreate}
                                className="group flex flex-col items-center justify-center gap-2.5
                                rounded-2xl border border-dashed border-white/8
                                bg-transparent min-h-[200px]
                                hover:border-[#F48A5B]/35 hover:bg-[#F48A5B]/4
                                transition-all duration-200 cursor-pointer"
                            >
                                <div className="w-10 h-10 rounded-xl border border-white/8 bg-[#181A27] flex items-center justify-center
                                group-hover:border-[#F48A5B]/35 group-hover:bg-[#F48A5B]/10 transition-all duration-200">
                                    <PlusOutlined className="text-[15px] text-slate-500 group-hover:text-[#F48A5B] transition-colors" />
                                </div>
                                <div className="text-center">
                                    <p className="text-[11px] font-semibold text-slate-500 group-hover:text-slate-300 transition-colors">
                                        New template
                                    </p>
                                    <p className="text-[9px] text-slate-700 group-hover:text-slate-500 mt-0.5 transition-colors">
                                        Start from scratch
                                    </p>
                                </div>
                            </button>
                        </div>
                        {(loadingMoreTemplates || hasNext) && (
                            <div ref={loadMoreRef} className="h-8 flex items-center justify-center">
                                {loadingMoreTemplates && (
                                    <LoadingOutlined className="text-[15px] animate-spin text-[#F48A5B]" />
                                )}
                            </div>
                        )}
                    </>
                ) : (
                    <>
                        <div className="space-y-1">
                            {filtered.map((t) => (
                                <TemplateCard
                                    key={t.id}
                                    template={t}
                                    isSelected={selectedId === t.id && showEditor}
                                    compact={true}
                                    togglingId={togglingId}
                                    onEdit={() => onEdit(t)}
                                    onToggle={() => onToggle(t)}
                                    onDelete={() => onDelete(t)}
                                />
                            ))}
                        </div>
                        {(loadingMoreTemplates || hasNext) && (
                            <div ref={loadMoreRef} className="h-8 flex items-center justify-center">
                                {loadingMoreTemplates && (
                                    <LoadingOutlined className="text-[15px] animate-spin text-[#F48A5B]" />
                                )}
                            </div>
                        )}
                    </>
                )}
            </div>

            {/* ── Footer ─────────────────────────────────────────────── */}
            <div className="border-t border-[#222436]">
                {!loadingTemplates && filtered.length > 0 && (
                    <div className="px-4 py-1.5 text-[10px] text-slate-600">
                        {filtered.length}
                        {totalItems > filtered.length ? ` / ${totalItems}` : ""} template
                        {totalItems !== 1 ? "s" : ""}
                        {activeType !== "ALL" && (
                            <span className="ml-1">· {TYPE_META[activeType as EmailTemplateType]?.label}</span>
                        )}
                        {activeStatus !== "ALL" && (
                            <span className="ml-1">· {activeStatus === "ACTIVE" ? "active" : "inactive"}</span>
                        )}
                        {search && <span className="ml-1">· &quot;{search}&quot;</span>}
                    </div>
                )}

                {(effectiveMode === "list" || showEditor) && (
                    <button
                        onClick={onCreate}
                        className="w-full flex items-center justify-center gap-2 py-2.5 px-4
                            text-[11px] font-medium text-slate-500 hover:text-slate-300 
                            hover:bg-white/4 transition-all group"
                    >
                        <span className="w-5 h-5 rounded-lg bg-[#181A27] border border-white/6 flex items-center justify-center
                            group-hover:border-[#F48A5B]/30 group-hover:bg-[#F48A5B]/8 transition-all">
                            <PlusOutlined className="text-[11px] group-hover:text-[#F48A5B] transition-colors" />
                        </span>
                        New template
                        {activeType !== "ALL" && (
                            <span className="text-slate-700 group-hover:text-slate-500 transition-colors">
                                ({TYPE_META[activeType as EmailTemplateType]?.label})
                            </span>
                        )}
                    </button>
                )}
            </div>
        </div>
    );
}
