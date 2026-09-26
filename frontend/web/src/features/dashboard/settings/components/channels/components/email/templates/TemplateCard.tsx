"use client";

import {
    Pencil, Trash2, Loader2,
    Zap, MessageSquare, Wrench,
    Power, PowerOff, ArrowRight,
} from "lucide-react";
import type { LucideIcon } from "lucide-react";
import { TYPE_META, interpolate } from "./constants";
import type { TemplateCardProps } from "./types";


const TRIGGER_CTX_META: Record<string, { label: string; color: string }> = {
    GENERAL: { label: "General", color: "text-slate-400 bg-slate-800/50 border-slate-600/40" },
    ALWAYS: { label: "Always", color: "text-blue-400 bg-blue-900/20 border-blue-500/30" },
    FIRST_MESSAGE_ONLY: { label: "First Msg", color: "text-violet-400 bg-violet-900/20 border-violet-500/30" },
    OUTSIDE_OFFICE_HOURS: { label: "Off-Hours", color: "text-amber-400 bg-amber-900/20 border-amber-500/30" },
    HOLIDAY: { label: "Holiday", color: "text-emerald-400 bg-emerald-900/20 border-emerald-500/30" },
    CUSTOM_RULE: { label: "Custom", color: "text-rose-400 bg-rose-900/20 border-rose-500/30" },
};

/* ─── Icon map ────────────────────────────────────────────────────────── */
const ICON_MAP: Record<string, LucideIcon> = {
    Zap, MessageSquare, Wrench,
};

function TypeIcon({ name, className, style }: { name: string; className?: string; style?: React.CSSProperties }) {
    const Icon = ICON_MAP[name] ?? Wrench;
    return <Icon className={className} style={style} />;
}

/* ─── Miniature email chrome ───────────────────────────────────────────── */
function EmailChrome({ subject }: { subject: string }) {
    return (
        <div className="bg-[#F0F0F0] border-b border-[#D8D8D8]">
            {/* Traffic lights + address bar */}
            <div className="flex items-center gap-1.5 px-2.5 py-1.5">
                <span className="w-2 h-2 rounded-full bg-[#FF5F57] shadow-sm" />
                <span className="w-2 h-2 rounded-full bg-[#FEBC2E] shadow-sm" />
                <span className="w-2 h-2 rounded-full bg-[#28C840] shadow-sm" />
                <div className="flex-1 mx-1.5 rounded-md bg-white/80 border border-black/8 px-2 py-0.5 flex items-center gap-1">
                    <span className="w-1.5 h-1.5 rounded-full bg-gray-400 flex-shrink-0" />
                    <span className="text-[5px] text-gray-500 truncate">support@nexushub.io</span>
                </div>
            </div>
            {/* Email meta row */}
            <div className="px-2.5 pb-1.5 space-y-0.5">
                <p className="text-[5px] text-gray-500 truncate">
                    <span className="text-gray-400">From:</span> NexusHub Support
                </p>
                <p className="text-[6px] font-semibold text-gray-800 truncate">
                    {interpolate(subject) || "No subject"}
                </p>
            </div>
        </div>
    );
}

export function TemplateCard({
    template,
    isSelected,
    compact,
    togglingId,
    onEdit,
    onToggle,
    onDelete,
}: TemplateCardProps) {
    const meta = TYPE_META[template.templateType] || TYPE_META.AUTO_REPLY;
    const isToggling = togglingId === template.id;

    /* ── Compact row view ─────────────────────────────────────────────── */
    if (compact) {
        return (
            <div
                onClick={onEdit}
                className={`group relative flex items-center gap-3 rounded-xl border p-3 cursor-pointer transition-all duration-150 ${isSelected
                    ? " bg-[#1F2231] shadow-lg shadow-[#F48A5B]/10"
                    : "border-[#2A2D37] bg-[#161824] hover:border-slate-700 hover:bg-[#1C1F2E]"
                    }`}
            >
                {/* Left accent bar */}
                {/* <div
                    className="w-1 self-stretch rounded-full flex-shrink-0"
                    style={{ background: meta.accent }}
                /> */}

                {/* Type icon */}
                {/* <div
                    className="w-6 h-6 rounded-lg flex items-center justify-center flex-shrink-0"
                    style={{ background: `${meta.accent}18`, border: `1px solid ${meta.accent}30` }}
                >
                    <TypeIcon name={meta.icon} className="w-3 h-3" style={{ color: meta.accent }} />
                </div> */}

                {/* Name + subject */}
                <div className="min-w-0 flex-1">
                    <p className="text-[11px] font-semibold text-white truncate leading-tight">
                        {template.name}
                    </p>
                    <p className="text-[10px] text-slate-500 truncate mt-0.5">{template.subject}</p>
                </div>

                {/* Active dot */}
                <span
                    className={`w-2 h-2 rounded-full flex-shrink-0 ${template.active
                        ? "bg-emerald-400 shadow-[0_0_6px_rgba(52,211,153,0.8)]"
                        : "bg-slate-600"
                        }`}
                />

                {/* Type label badge */}
                <span className={`rounded-full px-2 py-0.5 text-[9px] font-bold flex-shrink-0 ${meta.color}`}>
                    {meta.label}
                </span>

                {/* Trigger context badge (AUTO_REPLY only) */}
                {template.templateType === "AUTO_REPLY" && template.triggerContext && (() => {
                    const ctxMeta = TRIGGER_CTX_META[template.triggerContext];
                    return ctxMeta ? (
                        <span className={`rounded border px-1.5 py-0.5 text-[9px] font-semibold uppercase tracking-wide flex-shrink-0 ${ctxMeta.color}`}>
                            {ctxMeta.label}
                        </span>
                    ) : null;
                })()}
            </div>
        );
    }

    /* ── Full Card View ──────────────────────────────────────────────── */
    return (
        <div
            onClick={onEdit}
            className={`group relative flex flex-col rounded-2xl border transition-all duration-200 cursor-pointer overflow-hidden ${isSelected
                ? "border-[#F48A5B] bg-[#1D202D] shadow-xl shadow-[#F48A5B]/15 ring-1 ring-[#F48A5B]/30"
                : "border-[#2A2D37] bg-[#161824] hover:border-slate-700 hover:bg-[#1A1D2B] hover:shadow-xl hover:-translate-y-0.5"
                }`}
        >
            {/* Top accent strip (per-type vivid identity) */}
            {/* <div className="h-[3px] w-full" style={{ background: meta.accent }} /> */}

            {/* Email header section */}
            <div className="p-3.5 space-y-2.5 flex-1">
                {/* Type badge + status indicator */}
                <div className="flex items-center justify-between">
                    <span className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold flex items-center gap-1 ${meta.color}`}>
                        {/* <TypeIcon name={meta.icon} className="w-3 h-3" /> */}
                        {meta.label}
                    </span>

                    {/* Status pulse pill */}
                    <span
                        className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[9px] font-semibold ${template.active
                            ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/20"
                            : "bg-slate-800 text-slate-500 border border-slate-700"
                            }`}
                    >
                        <span
                            className={`w-1.5 h-1.5 rounded-full ${template.active
                                ? "bg-emerald-400 shadow-[0_0_6px_rgba(52,211,153,0.8)] animate-pulse"
                                : "bg-slate-600"
                                }`}
                        />
                        {template.active ? "Active" : "Inactive"}
                    </span>
                </div>

                {/* Template Name */}
                <h4 className="text-xs font-bold text-white transition-colors truncate">
                    {template.name}
                </h4>

                {/* Email Chrome Preview Box */}
                <div className="rounded-lg overflow-hidden shadow-inner border border-black/20">
                    <EmailChrome subject={template.subject} />
                    <div className="bg-white p-2.5 min-h-[52px]">
                        <p className="text-[10px] text-gray-700 line-clamp-3 leading-relaxed font-sans">
                            {template.bodyHtml
                                ? interpolate(template.bodyHtml).replace(/<[^>]+>/g, " ")
                                : "No preview HTML available…"}
                        </p>
                    </div>
                </div>
            </div>

            {/* Footer row */}
            <div className="px-3.5 py-2 bg-[#12141F] border-t border-[#2A2D37] flex items-center justify-between text-[10px] text-slate-500 font-medium">
                <span className="font-mono uppercase text-slate-400">
                    🌐 {template.language || "en"}
                </span>

                {/* Hover action toolbar */}
                <div className="flex items-center gap-1">
                    <button
                        onClick={(e) => {
                            e.stopPropagation();
                            onToggle();
                        }}
                        disabled={isToggling}
                        className="p-1 rounded-md text-slate-400 hover:text-white hover:bg-white/10 transition cursor-pointer"
                        title={template.active ? "Deactivate" : "Activate"}
                    >
                        {isToggling ? (
                            <Loader2 className="w-3.5 h-3.5 animate-spin" />
                        ) : template.active ? (
                            <PowerOff className="w-3.5 h-3.5 text-emerald-400" />
                        ) : (
                            <Power className="w-3.5 h-3.5 text-slate-500" />
                        )}
                    </button>

                    <button
                        onClick={(e) => {
                            e.stopPropagation();
                            onDelete();
                        }}
                        className="p-1 rounded-md text-slate-400 hover:text-rose-400 hover:bg-rose-500/10 transition cursor-pointer"
                        title="Delete template"
                    >
                        <Trash2 className="w-3.5 h-3.5" />
                    </button>

                    <button
                        onClick={(e) => {
                            e.stopPropagation();
                            onEdit();
                        }}
                        className="flex items-center gap-1 rounded-lg px-2.5 py-1 text-[10px] font-bold text-white shadow-sm transition-all hover:scale-105 active:scale-95 cursor-pointer  bg-amber-700"
                    // style={{ background: meta.accent }}
                    >
                        <span>Edit</span>
                        <ArrowRight className="w-2.5 h-2.5" />
                    </button>
                </div>
            </div>
        </div>
    );
}
