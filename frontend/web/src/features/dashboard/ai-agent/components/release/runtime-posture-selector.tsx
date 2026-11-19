"use client";

import React from "react";
import { Eye, PauseCircle, Radio } from "lucide-react";
import type { ReleaseMode } from "../../types";

interface RuntimePostureSelectorProps {
  releaseMode: ReleaseMode;
  disabled: boolean;
  onSelectMode: (mode: ReleaseMode) => void;
}

const MODE_OPTIONS: Array<{
  mode: ReleaseMode;
  title: string;
  subtitle: string;
  description: string;
  icon: typeof PauseCircle;
}> = [
  {
    mode: "OFF",
    title: "Paused",
    subtitle: "Off for customers",
    description:
      "Fin stays inactive. All customer inquiries go straight to your human support team inboxes.",
    icon: PauseCircle,
  },
  {
    mode: "SHADOW",
    title: "Internal preview",
    subtitle: "Team review only",
    description:
      "Fin prepares draft replies in the background for your team to review. No messages are sent to customers.",
    icon: Eye,
  },
  {
    mode: "LIVE",
    title: "Live for customers",
    subtitle: "Auto-replies active",
    description:
      "Fin answers incoming customer questions across your enabled support channels using your published content.",
    icon: Radio,
  },
];

export function RuntimePostureSelector({
  releaseMode,
  disabled,
  onSelectMode,
}: RuntimePostureSelectorProps) {
  return (
    <section className="space-y-3">
      <div>
        <h2 className="text-sm sm:text-base font-medium text-[#F5F6F8]">Default workspace mode</h2>
        <p className="mt-0.5 text-xs text-[#8B93A1]">
          Applies across all channels unless you customize an individual channel below.
        </p>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        {MODE_OPTIONS.map(({ mode, title, subtitle, description, icon: Icon }) => {
          const isSelected = releaseMode === mode;

          const cardTone = isSelected
            ? mode === "LIVE"
              ? "border-emerald-500/40 bg-[#161922] ring-1 ring-emerald-500/25"
              : mode === "OFF"
              ? "border-rose-500/35 bg-[#161922] ring-1 ring-rose-500/20"
              : "border-white/[0.22] bg-[#161922] ring-1 ring-white/[0.12]"
            : "border-white/[0.07] bg-[#12151C] hover:border-white/[0.15] hover:bg-[#161922]";

          const iconTone = isSelected
            ? mode === "LIVE"
              ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-300"
              : mode === "OFF"
              ? "border-rose-500/25 bg-rose-500/10 text-rose-300"
              : "border-white/[0.16] bg-[#191E28] text-[#F5F6F8]"
            : "border-white/[0.08] bg-[#161922] text-[#8B93A1]";

          const badgeTone =
            mode === "LIVE"
              ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
              : mode === "OFF"
              ? "border-rose-500/20 bg-rose-500/10 text-rose-300"
              : "border-white/[0.12] bg-[#191E28] text-[#D1D7E0]";

          return (
            <button
              key={mode}
              type="button"
              disabled={disabled}
              onClick={() => onSelectMode(mode)}
              className={`relative flex flex-col justify-between rounded-xl border p-5 text-left transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${cardTone} ${
                disabled ? "opacity-50 cursor-not-allowed" : "cursor-pointer"
              }`}
            >
              <div>
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-3">
                    <span
                      className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border ${iconTone}`}
                    >
                      <Icon className="h-4 w-4" />
                    </span>
                    <div>
                      <div className="text-sm font-medium text-[#F5F6F8]">{title}</div>
                      <div className="text-xs text-[#8B93A1]">{subtitle}</div>
                    </div>
                  </div>
                  {isSelected && (
                    <span className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium shrink-0 ${badgeTone}`}>
                      Active
                    </span>
                  )}
                </div>
                <p className="mt-3.5 text-xs leading-relaxed text-[#9BA3B2]">{description}</p>
              </div>

              <div className="mt-4 border-t border-white/[0.06] pt-3 text-xs font-medium text-[#8B93A1]">
                {isSelected ? "Currently selected" : "Click to switch"}
              </div>
            </button>
          );
        })}
      </div>
    </section>
  );
}
