"use client";

import React, { useState } from "react";
import { ChevronDown, Sparkles } from "lucide-react";
import {
  PRESET_POLICY_TEMPLATES,
  type PolicyPresetTemplate,
} from "./policy-constants";

interface PolicyPresetsDropdownProps {
  onApply: (template: PolicyPresetTemplate) => void;
}

export function PolicyPresetsDropdown({ onApply }: PolicyPresetsDropdownProps) {
  const [open, setOpen] = useState(false);

  return (
    <div className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#1f212e] bg-[#12131a] px-3.5 text-xs font-medium text-[#F5F6F8] transition hover:bg-[#181a24] cursor-pointer active:scale-98"
      >
        <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2]" />
        <span>Thêm mẫu gợi ý</span>
        <ChevronDown className="h-3 w-3 text-[#8B93A1]" />
      </button>

      {open && (
        <div className="absolute right-0 top-full z-20 mt-1.5 w-84 rounded-xl border border-[#1f212e] bg-[#12131a] p-2.5 shadow-2xl animate-in fade-in zoom-in-95">
          <div className="px-2.5 py-1.5 text-xs font-medium text-[#8B93A1]">
            Mẫu quy tắc an toàn phổ biến
          </div>
          <div className="space-y-1">
            {PRESET_POLICY_TEMPLATES.map((tmpl, idx) => (
              <button
                key={idx}
                type="button"
                onClick={() => {
                  onApply(tmpl);
                  setOpen(false);
                }}
                className="w-full rounded-lg p-2.5 text-left transition hover:bg-[#181a24] cursor-pointer"
              >
                <div className="text-xs font-semibold text-[#F5F6F8] tracking-tight">{tmpl.title}</div>
                <div className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
                  {tmpl.desc}
                </div>
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
