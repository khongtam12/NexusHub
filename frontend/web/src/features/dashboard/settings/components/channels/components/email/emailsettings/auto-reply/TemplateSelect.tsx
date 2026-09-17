"use client";

import { useState } from "react";
import { Zap, ChevronDown, Check, AlertCircle, Loader2 } from "lucide-react";
import type { EmailTemplate } from "@/services/email-template.service";

interface TemplateSelectProps {
  templates: EmailTemplate[];
  loading: boolean;
  value: string;
  onChange: (id: string) => void;
}


export function TemplateSelect({
  templates,
  loading,
  value,
  onChange,
}: TemplateSelectProps) {
  const [open, setOpen] = useState(false);
  const selected = templates.find((t) => t.id === value);

  return (
    <div className="relative">
      {/* Trigger button */}
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className={[
          "w-full flex items-center gap-2.5 rounded-xl border px-3.5 py-2.5 text-left text-[13px] transition-all",
          open
            ? "border-[#F48A5B]/40 bg-[#1A1D28] ring-1 ring-[#F48A5B]/20"
            : "border-[#2E3140] bg-[#1A1D28] hover:border-[#3E4255]",
        ].join(" ")}
      >
        {/* {loading ? (
          <Loader2 className="w-3.5 h-3.5 animate-spin text-[#F48A5B] shrink-0" />
        ) : (
          <Zap className="w-3.5 h-3.5 text-[#FF6B35] shrink-0" />
        )} */}
        <span
          className={`flex-1 truncate ${selected ? "text-white" : "text-[#555870]"
            }`}
        >
          {loading
            ? "Loading templates…"
            : selected
              ? selected.name
              : "Select an AUTO_REPLY template"}
        </span>
        <ChevronDown
          className={`w-3.5 h-3.5 text-[#555870] shrink-0 transition-transform duration-150 ${open ? "rotate-180" : ""
            }`}
        />
      </button>

      {/* Dropdown list */}
      {open && (
        <div className="absolute left-0 right-0 top-full z-50 mt-1.5 rounded-xl border border-[#2E3140] bg-[#141621] py-1.5 shadow-[0_20px_60px_rgba(0,0,0,0.7)] max-h-52 overflow-y-auto">
          {templates.length === 0 ? (
            <div className="flex items-center gap-2 px-4 py-3 text-xs text-[#5A5D72]">
              <AlertCircle className="w-3.5 h-3.5 shrink-0" />
              No active AUTO_REPLY templates found.
            </div>
          ) : (
            templates.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => {
                  onChange(t.id);
                  setOpen(false);
                }}
                className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-[13px] text-[#C8CAD4] hover:bg-white/5 transition"
              >
                {/* <Zap className="w-3 h-3 text-[#FF6B35] shrink-0" /> */}
                <span className="flex-1 truncate">{t.name}</span>
                {t.id === value && (
                  <Check className="w-3.5 h-3.5 text-[#F48A5B] shrink-0" />
                )}
              </button>
            ))
          )}
        </div>
      )}
    </div>
  );
}
