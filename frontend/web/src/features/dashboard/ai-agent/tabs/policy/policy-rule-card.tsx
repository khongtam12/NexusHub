"use client";

import React from "react";
import {
  ArrowRightLeft,
  ChevronDown,
  EyeOff,
  Hash,
  Shield,
  ShieldAlert,
  Trash2,
} from "lucide-react";
import type { PolicyRule } from "@/services/fin-ai-test-lab.service";
import { TagChipInput } from "../../components/shared/tag-chip-input";

interface PolicyRuleCardProps {
  rule: PolicyRule;
  index: number;
  editable: boolean;
  onUpdate: (patch: Partial<PolicyRule>) => void;
  onDelete: () => void;
  onAddPhrase: (phrase: string) => void;
  onRemovePhrase: (pIdx: number) => void;
}

export function PolicyRuleCard({
  rule,
  index,
  editable,
  onUpdate,
  onDelete,
  onAddPhrase,
  onRemovePhrase,
}: PolicyRuleCardProps) {
  const isPre = rule.stage === "PRE";
  const isHandoff = rule.action === "FORCE_HANDOFF";
  const isBlock = rule.action === "BLOCK";
  const isRedact = rule.action === "REDACT";

  return (
    <div
      className={`rounded-xl border transition-colors duration-150 ease-out p-5 space-y-4.5 ${
        rule.enabled
          ? "border-[#242A35] bg-[#141820]"
          : "border-dashed border-[#242A35]/70 bg-[#0B0D12]/70 opacity-60"
      }`}
    >
      {/* 1. Header: Index, Slug Code, Toggle & Delete */}
      <div className="flex items-center justify-between gap-3 border-b border-[#242A35] pb-3.5">
        <div className="flex items-center gap-2.5 min-w-0 flex-1">
          <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-xs font-mono font-bold text-[#8B93A1]">
            #{index + 1}
          </span>

          {editable ? (
            <div className="relative flex items-center min-w-0 max-w-sm flex-1">
              <Hash className="absolute left-2.5 h-3.5 w-3.5 text-[#8B93A1] pointer-events-none" />
              <input
                type="text"
                value={rule.code}
                onChange={(e) =>
                  onUpdate({
                    code: e.target.value.toLowerCase().replace(/[^a-z0-9_-]/g, ""),
                  })
                }
                placeholder="mã_slug (ví dụ: legal-advice)"
                className="h-8.5 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] pl-8 pr-3 text-xs font-mono text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              />
            </div>
          ) : (
            <div className="flex items-center gap-2 min-w-0">
              <span className="font-mono text-xs font-bold text-[#F5F6F8] tracking-tight truncate">
                #{rule.code || "unnamed-rule"}
              </span>
              <span
                className={`rounded-md border px-2 py-0.5 text-[10px] font-mono font-semibold tracking-wide whitespace-nowrap ${
                  isPre
                    ? "border-sky-500/30 bg-sky-500/10 text-sky-400"
                    : "border-slate-700/60 bg-slate-800/40 text-slate-300"
                }`}
              >
                {isPre ? "PRE" : "POST"}
              </span>
            </div>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {/* Custom Styled Switch Toggle */}
          <button
            type="button"
            disabled={!editable}
            onClick={() => onUpdate({ enabled: !rule.enabled })}
            aria-pressed={rule.enabled}
            className={`relative inline-flex h-5 w-9 shrink-0 items-center rounded-full transition-colors duration-150 ease-out cursor-pointer disabled:cursor-not-allowed focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
              rule.enabled ? "bg-emerald-500" : "bg-[#242A35]"
            }`}
          >
            <span
              className={`inline-block h-3.5 w-3.5 transform rounded-full bg-white transition-transform duration-150 ease-out ${
                rule.enabled ? "translate-x-4.5" : "translate-x-0.5"
              }`}
            />
          </button>
          <span className="text-[11px] font-medium text-[#8B93A1] w-6 whitespace-nowrap">
            {rule.enabled ? "Bật" : "Tắt"}
          </span>

          {/* Delete Button */}
          {editable && (
            <button
              type="button"
              onClick={onDelete}
              className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-rose-500/10 hover:text-rose-400 transition-colors duration-150 ease-out cursor-pointer ml-1 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-rose-400 shrink-0"
              title="Xóa quy tắc này"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
        </div>
      </div>

      {/* 2. Configure Stage, Action & Priority */}
      {editable && (
        <div className="grid gap-3.5 sm:grid-cols-3 bg-[#0B0D12] p-4 rounded-xl border border-[#242A35]">
          {/* Stage selection */}
          <div className="space-y-1.5">
            <label className="block text-[11px] font-semibold text-[#8B93A1] whitespace-nowrap">
              Giai đoạn kiểm tra (Stage)
            </label>
            <div className="relative">
              <select
                value={rule.stage}
                onChange={(e) =>
                  onUpdate({ stage: e.target.value as PolicyRule["stage"] })
                }
                className="w-full appearance-none rounded-lg border border-[#242A35] bg-[#141820] pl-3 pr-8 py-2 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <option value="PRE">PRE (Trước Retrieval - Chặn sớm)</option>
                <option value="POST">POST (Trước Gửi tin - Lọc kết quả)</option>
              </select>
              <ChevronDown className="pointer-events-none absolute right-2.5 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
            </div>
            <p className="text-[10px] text-[#8B93A1] leading-relaxed">
              {isPre ? "Ngăn chặn ngay khi nhận câu hỏi" : "Kiểm tra nội dung AI vừa sinh"}
            </p>
          </div>

          {/* Action selection */}
          <div className="space-y-1.5">
            <label className="block text-[11px] font-semibold text-[#8B93A1] whitespace-nowrap">
              Hành động áp dụng (Action)
            </label>
            <div className="relative">
              <select
                value={rule.action}
                onChange={(e) =>
                  onUpdate({ action: e.target.value as PolicyRule["action"] })
                }
                className="w-full appearance-none rounded-lg border border-[#242A35] bg-[#141820] pl-3 pr-8 py-2 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <option value="FORCE_HANDOFF">FORCE_HANDOFF (Chuyển nhân viên)</option>
                <option value="BLOCK">BLOCK (Chặn trả lời câu hỏi)</option>
                <option value="REDACT">REDACT (Lọc & ẩn thông tin)</option>
              </select>
              <ChevronDown className="pointer-events-none absolute right-2.5 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
            </div>
            <p className="text-[10px] text-[#8B93A1] leading-relaxed">
              {isHandoff
                ? "Tự động điều hướng cuộc trò chuyện"
                : isBlock
                ? "Dừng xử lý và phản hồi an toàn"
                : "Thay thế từ khóa nhạy cảm bằng [REDACTED]"}
            </p>
          </div>

          {/* Priority selection */}
          <div className="space-y-1.5">
            <div className="flex items-center justify-between text-[11px] font-semibold text-[#8B93A1]">
              <span className="whitespace-nowrap">Độ ưu tiên (Priority)</span>
              <span className="font-mono text-xs font-bold text-[#DCE6F2] rounded border border-[#242A35] bg-[#141820] px-1.5 py-0.5">
                {rule.priority}
              </span>
            </div>
            <div className="pt-2">
              <input
                type="range"
                min="0"
                max="100"
                step="5"
                value={rule.priority}
                onChange={(e) => onUpdate({ priority: Number(e.target.value) })}
                className="h-1.5 w-full cursor-pointer appearance-none rounded-lg bg-[#242A35] accent-[#DCE6F2]"
              />
            </div>
            <div className="flex items-center justify-between text-[10px] text-[#8B93A1]">
              <span>Thấp (0)</span>
              <span>Mặc định (50)</span>
              <span>Cao (100)</span>
            </div>
          </div>
        </div>
      )}

      {/* 3. Phrases & Keyword Tags with TagChipInput */}
      <TagChipInput
        tags={rule.phrases}
        editable={editable}
        onAddTag={onAddPhrase}
        onRemoveTag={onRemovePhrase}
      />
    </div>
  );
}

