"use client";

import React, { useEffect, useRef, useState } from "react";
import {
  BadgeDollarSign,
  ChevronDown,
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
  onApply: (template: PolicyPresetTemplate) => void;
}

export function PolicyPresetsDropdown({ onApply }: PolicyPresetsDropdownProps) {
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

  return (
    <div className="relative" ref={dropdownRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-9 items-center gap-1.5 whitespace-nowrap shrink-0 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
      >
        <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2] shrink-0" />
        <span>Thêm mẫu gợi ý</span>
        <ChevronDown className={`h-3 w-3 text-[#8B93A1] shrink-0 transition-transform duration-150 ${open ? "rotate-180" : ""}`} />
      </button>

      {open && (
        <div className="absolute right-0 top-full z-30 mt-1.5 w-88 rounded-xl border border-[#242A35] bg-[#191E28] p-2 shadow-2xl animate-in fade-in">
          <div className="flex items-center justify-between px-2.5 py-1.5 border-b border-[#242A35]/60 mb-1">
            <span className="text-[11px] font-semibold text-[#8B93A1] tracking-wide uppercase">
              Mẫu quy tắc an toàn
            </span>
            <span className="text-[10px] text-[#8B93A1]">Zero-LLM</span>
          </div>

          <div className="space-y-1">
            {PRESET_POLICY_TEMPLATES.map((tmpl) => (
              <button
                key={tmpl.rule.code}
                type="button"
                onClick={() => {
                  onApply(tmpl);
                  setOpen(false);
                }}
                className="w-full rounded-lg p-2.5 text-left transition-colors duration-150 ease-out hover:bg-[#141820] border border-transparent hover:border-[#242A35] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2">
                    {getTemplateIcon(tmpl.rule.code)}
                    <span className="text-xs font-semibold text-[#F5F6F8] tracking-tight">
                      {tmpl.title}
                    </span>
                  </div>
                  <span className="rounded px-1.5 py-0.5 text-[9px] font-mono font-medium border border-[#242A35] bg-[#0B0D12] text-[#8B93A1]">
                    {tmpl.rule.stage}
                  </span>
                </div>
                <p className="mt-1 text-[11px] text-[#8B93A1] leading-relaxed line-clamp-2">
                  {tmpl.desc}
                </p>
                <div className="mt-1.5 flex items-center gap-1.5 text-[10px] text-[#8B93A1]">
                  <span className="font-mono text-[#DCE6F2]">{tmpl.rule.phrases.length} từ khóa</span>
                  <span>•</span>
                  <span>Ưu tiên {tmpl.rule.priority}</span>
                </div>
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

