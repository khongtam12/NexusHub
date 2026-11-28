"use client";

import { Loader2 } from "lucide-react";

interface ToggleSwitchProps {
  enabled: boolean;
  label?: string;
  sublabel?: string;
  saving?: boolean;
  disabled?: boolean;
  onChange: (value: boolean) => void;
  accentColor?: string;
}

export function ToggleSwitch({
  enabled,
  label,
  sublabel,
  saving,
  disabled,
  onChange,
  accentColor = "bg-[#F48A5B]",
}: ToggleSwitchProps) {
  const locked = !!saving || !!disabled;
  return (
    <div className="flex items-start gap-2">
      <button
        type="button"
        role="switch"
        aria-checked={enabled}
        disabled={locked}
        onClick={() => onChange(!enabled)}
        className={`relative mt-0.5 inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
          enabled ? accentColor : "bg-[#3A3D4A]"
        } ${saving ? "opacity-50 cursor-wait" : ""} ${disabled ? "opacity-50 cursor-not-allowed" : ""}`}
      >
        <span
          className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${
            enabled ? "translate-x-4" : "translate-x-0"
          }`}
        />
      </button>

      {(label || sublabel) && (
        <div
          className={`text-left select-none ${disabled ? "cursor-not-allowed opacity-50" : "cursor-pointer"}`}
          onClick={() => !locked && onChange(!enabled)}
        >
          {label && <span className="text-xs font-medium text-[#F2F2F3]">{label}</span>}
          {sublabel && <p className="text-[11px] text-[#A1A3AF] mt-0.5 leading-tight">{sublabel}</p>}
        </div>
      )}

      {saving && <Loader2 className="w-3.5 h-3.5 animate-spin text-slate-400 mt-1 ml-1" />}
    </div>
  );
}
