"use client";

import React from "react";
import { MessageSquare } from "lucide-react";
import { toast } from "sonner";
import { PERSONA_PRESETS } from "./instructions-constants";

interface PersonaStudioProps {
  persona: string;
  editable: boolean;
  onChangePersona: (val: string) => void;
}

export function PersonaStudio({
  persona,
  editable,
  onChangePersona,
}: PersonaStudioProps) {
  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6 space-y-4">
      {/* Header */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-white/[0.06] pb-4">
        <div className="flex items-center gap-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
            <MessageSquare className="h-4 w-4" />
          </span>
          <div>
            <h2 className="text-[15px] font-medium text-[#F5F6F8] tracking-tight">
              1. How Fin sounds to customers
            </h2>
            <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
              Choose the tone and personality customers experience in every reply.
            </p>
          </div>
        </div>

        <span className="text-xs text-[#8B93A1] tabular-nums">{persona.length} / 200 characters</span>
      </div>

      {/* Quick Tone Presets */}
      {editable && (
        <div>
          <label className="block text-xs font-medium text-[#8B93A1] mb-2">
            Start with a preset style
          </label>
          <div className="flex flex-wrap gap-2">
            {PERSONA_PRESETS.map((preset, idx) => (
              <button
                key={idx}
                type="button"
                onClick={() => {
                  onChangePersona(preset.persona);
                  toast.success(`Selected: ${preset.label}`);
                }}
                className={`rounded-lg border px-3 py-1.5 text-xs text-left transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2] ${
                  persona === preset.persona
                    ? "border-white/[0.22] bg-[#191E28] text-[#F5F6F8] font-medium"
                    : "border-white/[0.07] bg-[#0B0D12] text-[#B5BBC5] hover:border-white/[0.14] hover:bg-[#161922] hover:text-[#F5F6F8]"
                }`}
                title={preset.desc}
              >
                <span>{preset.label}</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Tone Textarea */}
      <div>
        <textarea
          value={persona}
          disabled={!editable}
          onChange={(e) => onChangePersona(e.target.value)}
          rows={2}
          maxLength={200}
          placeholder="For example: Friendly, clear, patient, and concise customer support assistant."
          className="w-full rounded-lg border border-white/[0.08] bg-[#0B0D12] p-3.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-white/[0.16] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60 resize-none leading-relaxed"
        />
      </div>
    </section>
  );
}
