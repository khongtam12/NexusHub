"use client";

import React from "react";
import { Bot } from "lucide-react";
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
    <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-4.5">
      {/* Header */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-[#242A35] pb-4">
        <div className="flex items-center gap-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
            <Bot className="h-4.5 w-4.5" />
          </span>
          <div>
            <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
              1. Danh xưng & Tính cách đại diện (Persona)
            </h2>
            <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
              Định hình giọng điệu (Tone & Voice), danh xưng xưng hô và thái độ ứng xử của trợ lý
            </p>
          </div>
        </div>

        <span className="text-xs text-[#8B93A1]">{persona.length} / 250 ký tự</span>
      </div>

      {/* Quick Persona Presets */}
      {editable && (
        <div>
          <label className="block text-xs font-semibold text-[#8B93A1] mb-2">
            Mẫu tính cách gợi ý (Nhấn để áp dụng nhanh):
          </label>
          <div className="flex flex-wrap gap-2">
            {PERSONA_PRESETS.map((preset, idx) => (
              <button
                key={idx}
                type="button"
                onClick={() => {
                  onChangePersona(preset.persona);
                  toast.success(`Đã chọn: ${preset.label}`);
                }}
                className={`rounded-lg border px-3 py-1.5 text-xs text-left transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2] ${
                  persona === preset.persona
                    ? "border-[#DCE6F2]/40 bg-[#191E28] text-[#F5F6F8] font-semibold ring-1 ring-[#DCE6F2]/30"
                    : "border-[#242A35] bg-[#0B0D12] text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
                }`}
                title={preset.desc}
              >
                <span>{preset.label}</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Persona Textarea */}
      <div>
        <textarea
          value={persona}
          disabled={!editable}
          onChange={(e) => onChangePersona(e.target.value)}
          rows={2}
          maxLength={250}
          placeholder="Ví dụ: Trợ lý chăm sóc khách hàng thân thiện, nói tiếng Việt lịch sự, luôn giải thích rõ ràng và đồng cảm..."
          className="w-full rounded-lg border border-[#242A35] bg-[#0B0D12] p-3.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60 resize-none leading-relaxed"
        />
      </div>
    </section>
  );
}
