"use client";

import React, { useEffect, useRef, useState } from "react";
import {
  ArrowRightLeft,
  BadgeDollarSign,
  Check,
  ChevronDown,
  EyeOff,
  KeyRound,
  Scale,
  ShieldAlert,
  Sparkles,
} from "lucide-react";
import {
  PRESET_POLICY_TEMPLATES,
  type PolicyPresetTemplate,
} from "./policy-constants";

interface PolicyPresetsDropdownProps {
  existingRuleCodes?: string[];
  onApply: (template: PolicyPresetTemplate) => void;
}

export function PolicyPresetsDropdown({
  existingRuleCodes = [],
  onApply,
}: PolicyPresetsDropdownProps) {
  const [open, setOpen] = useState(false);
  const dropdownRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const handleClickOutside = (e: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", handleClickOutside);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open]);

  const getTemplateIcon = (code: string) => {
    if (code.includes("legal")) return <Scale className="h-3.5 w-3.5 text-amber-400 shrink-0" />;
    if (code.includes("refund")) return <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-400 shrink-0" />;
    if (code.includes("profanity")) return <ShieldAlert className="h-3.5 w-3.5 text-rose-400 shrink-0" />;
    if (code.includes("otp")) return <KeyRound className="h-3.5 w-3.5 text-sky-400 shrink-0" />;
    return <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2] shrink-0" />;
  };

  const getActionBadge = (action: string) => {
    if (action === "BLOCK") {
      return (
        <span className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[9px] font-semibold border border-rose-500/30 bg-rose-500/10 text-rose-400">
          <ShieldAlert className="h-2.5 w-2.5" />
          BLOCK
        </span>
      );
    }
    if (action === "FORCE_HANDOFF") {
      return (
        <span className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[9px] font-semibold border border-amber-500/30 bg-amber-500/10 text-amber-400">
          <ArrowRightLeft className="h-2.5 w-2.5" />
          HANDOFF
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[9px] font-semibold border border-indigo-500/30 bg-indigo-500/10 text-indigo-400">
        <EyeOff className="h-2.5 w-2.5" />
        REDACT
      </span>
    );
  };

  return (
    <div className="relative" ref={dropdownRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
      >
        <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2] shrink-0" />
        <span>Add Preset Template</span>
        <ChevronDown className={`h-3 w-3 text-[#8B93A1] shrink-0 transition-transform duration-150 ${open ? "rotate-180" : ""}`} />
      </button>

      {open && (
        <div className="absolute right-0 top-full z-30 mt-1.5 w-[420px] max-w-[calc(100vw-2rem)] rounded-xl border border-[#242A35] bg-[#191E28] p-2.5 shadow-2xl animate-in fade-in">
          <div className="flex items-center justify-between px-2.5 py-1.5 border-b border-[#242A35]/60 mb-1.5">
            <span className="text-[11px] font-semibold text-[#8B93A1] tracking-wide uppercase">
              Guardrail Template Library
            </span>
            <span className="text-[10px] font-mono text-emerald-400">Zero-LLM Latency</span>
          </div>

          <div className="space-y-1.5 max-h-[380px] overflow-y-auto">
            {PRESET_POLICY_TEMPLATES.map((tmpl) => {
              const isAlreadyAdded = existingRuleCodes.includes(tmpl.rule.code);

              return (
                <button
                  key={tmpl.rule.code}
                  type="button"
                  disabled={isAlreadyAdded}
                  onClick={() => {
                    if (!isAlreadyAdded) {
                      onApply(tmpl);
                      setOpen(false);
                    }
                  }}
                  className={`w-full rounded-lg p-2.5 text-left transition-colors duration-150 ease-out border ${
                    isAlreadyAdded
                      ? "opacity-60 bg-[#141820]/40 border-transparent cursor-not-allowed"
                      : "hover:bg-[#141820] border-transparent hover:border-[#242A35] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                  }`}
                >
                  {/* Row 1: Title + Stage + Action + Priority Badge (or Added badge) */}
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                      {getTemplateIcon(tmpl.rule.code)}
                      <span className="text-xs font-semibold text-[#F5F6F8] tracking-tight truncate">
                        {tmpl.title}
                      </span>
                    </div>

                    <div className="flex items-center gap-1.5 shrink-0">
                      <span
                        className={`rounded px-1.5 py-0.5 text-[9px] font-mono font-medium border ${
                          tmpl.rule.stage === "PRE"
                            ? "border-sky-500/30 bg-sky-500/10 text-sky-400"
                            : "border-purple-500/30 bg-purple-500/10 text-purple-400"
                        }`}
                      >
                        {tmpl.rule.stage}
                      </span>
                      {getActionBadge(tmpl.rule.action)}
                      {isAlreadyAdded ? (
                        <span className="inline-flex items-center gap-0.5 rounded px-1.5 py-0.5 text-[9px] font-medium border border-emerald-500/30 bg-emerald-500/10 text-emerald-400">
                          <Check className="h-2.5 w-2.5" />
                          Added
                        </span>
                      ) : (
                        <span className="rounded px-1.5 py-0.5 text-[9px] font-mono font-bold border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
                          P{tmpl.rule.priority}
                        </span>
                      )}
                    </div>
                  </div>

                  {/* Description */}
                  <p className="mt-1 text-[11px] text-[#8B93A1] leading-relaxed line-clamp-1">
                    {tmpl.desc}
                  </p>

                  {/* Row 2: 3-4 Preview phrase pills */}
                  <div className="mt-2 flex flex-wrap items-center gap-1">
                    {tmpl.rule.phrases.slice(0, 3).map((phrase, pIdx) => (
                      <span
                        key={pIdx}
                        className="rounded px-1.5 py-0.5 text-[10px] font-medium bg-[#0B0D12] border border-[#242A35] text-[#B5BBC5]"
                      >
                        {phrase}
                      </span>
                    ))}
                    {tmpl.rule.phrases.length > 3 && (
                      <span className="text-[10px] text-[#8B93A1] font-mono pl-1">
                        +{tmpl.rule.phrases.length - 3} more
                      </span>
                    )}
                  </div>
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
