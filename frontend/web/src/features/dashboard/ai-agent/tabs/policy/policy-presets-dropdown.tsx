"use client";

import { useEffect, useRef, useState } from "react";
import { BookOpen, Check, ChevronDown } from "lucide-react";
import {
  POLICY_ACTIONS,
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
    const close = (event: MouseEvent) => {
      if (
        dropdownRef.current &&
        !dropdownRef.current.contains(event.target as Node)
      )
        setOpen(false);
    };
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [open]);

  return (
    <div className="relative" ref={dropdownRef}>
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#161922] px-3.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:border-white/[0.16] hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer"
      >
        <BookOpen className="h-3.5 w-3.5 text-[#8B93A1]" />
        Templates
        <ChevronDown
          className={`h-3 w-3 text-[#8B93A1] transition-transform ${open ? "rotate-180" : ""}`}
        />
      </button>

      {open && (
        <div className="absolute right-0 top-full z-30 mt-2 w-[420px] max-w-[calc(100vw-2rem)] rounded-xl border border-white/[0.1] bg-[#161922] p-2 shadow-2xl">
          <div className="px-2.5 pb-2 pt-1">
            <p className="text-xs font-medium text-[#F5F6F8]">
              Common support policy templates
            </p>
            <p className="mt-0.5 text-[11px] text-[#8B93A1]">
              Add a template, then click it in the list to customize phrases.
            </p>
          </div>
          <div className="space-y-1">
            {PRESET_POLICY_TEMPLATES.map((template) => {
              const added = existingRuleCodes.includes(template.rule.code);
              const action = POLICY_ACTIONS[template.rule.action];
              return (
                <button
                  key={template.rule.code}
                  type="button"
                  disabled={added}
                  onClick={() => {
                    onApply(template);
                    setOpen(false);
                  }}
                  className="w-full rounded-lg border border-transparent p-3 text-left transition-colors hover:border-white/[0.08] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer"
                >
                  <div className="flex items-center justify-between gap-3">
                    <span className="text-xs font-medium text-[#F5F6F8]">
                      {template.title}
                    </span>
                    <span className="inline-flex items-center gap-1 rounded-full border border-white/[0.08] bg-[#12151C] px-2 py-0.5 text-[10px] text-[#B5BBC5]">
                      {added && (
                        <Check className="h-2.5 w-2.5 text-emerald-400" />
                      )}
                      {added ? "Added" : action.shortLabel}
                    </span>
                  </div>
                  <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">
                    {template.desc}
                  </p>
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
