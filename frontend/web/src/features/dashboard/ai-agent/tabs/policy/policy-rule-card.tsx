"use client";

import React from "react";
import { ArrowRightLeft, EyeOff, ShieldAlert, Trash2 } from "lucide-react";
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
      className={`rounded-2xl border transition-all duration-200 ${
        rule.enabled
          ? "border-[#1f212e] bg-[#12131a]"
          : "border-[#1f212e]/50 bg-[#0d0e12] opacity-65"
      } p-5 space-y-4 shadow-xs`}
    >
      {/* 1. Header: Rule Code, Badges, Switch, Delete */}
      <div className="flex flex-wrap items-center justify-between gap-2.5 border-b border-[#1f212e]/60 pb-3.5">
        <div className="flex items-center gap-2.5 min-w-0">
          <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-lg border border-[#1f212e] bg-[#0d0e12] text-xs font-bold text-[#8B93A1]">
            #{index + 1}
          </span>

          {editable ? (
            <div className="flex items-center gap-1.5">
              <input
                type="text"
                value={rule.code}
                onChange={(e) =>
                  onUpdate({
                    code: e.target.value.toLowerCase().replace(/[^a-z0-9_-]/g, ""),
                  })
                }
                placeholder="mã_rule, ví dụ: legal-advice"
                className="w-48 sm:w-60 rounded-xl border border-[#1f212e] bg-[#0d0e12] px-3 py-1.5 text-xs font-mono text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none focus:border-[#DCE6F2] focus-visible:ring-2 focus-visible:ring-[#DCE6F2]/30 transition"
              />
              <span
                className="text-[10px] text-[#8B93A1] hidden sm:inline"
                title="Mã định danh duy nhất (slug)"
              >
                [slug]
              </span>
            </div>
          ) : (
            <span className="font-mono text-xs font-bold text-[#F5F6F8] tracking-tight">
              {rule.code}
            </span>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {/* Stage Badge */}
          <span
            className="rounded-lg border border-[#1f212e] bg-[#181a24] px-2.5 py-1 text-xs font-semibold text-[#F5F6F8]"
            title={
              isPre
                ? "Kiểm tra trước khi tìm kiếm tri thức"
                : "Kiểm tra trước khi gửi câu trả lời"
            }
          >
            {isPre ? "PRE (Trước Retrieval)" : "POST (Trước Gửi)"}
          </span>

          {/* Action Badge */}
          <span
            className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-xs font-semibold ${
              isHandoff
                ? "border-amber-500/30 bg-amber-500/10 text-amber-400"
                : isBlock
                ? "border-rose-500/30 bg-rose-500/10 text-rose-400"
                : "border-sky-500/30 bg-sky-500/10 text-sky-400"
            }`}
          >
            {isHandoff && <ArrowRightLeft className="h-3.5 w-3.5" />}
            {isBlock && <ShieldAlert className="h-3.5 w-3.5" />}
            {isRedact && <EyeOff className="h-3.5 w-3.5" />}
            <span>
              {isHandoff
                ? "Chuyển Nhân Viên"
                : isBlock
                ? "Chặn Phản Hồi"
                : "Lọc Thông Tin (Redact)"}
            </span>
          </span>

          {/* Enable/Disable Toggle */}
          <label className="flex items-center gap-1.5 cursor-pointer ml-1 select-none">
            <input
              type="checkbox"
              disabled={!editable}
              checked={rule.enabled}
              onChange={(e) => onUpdate({ enabled: e.target.checked })}
              className="accent-[#DCE6F2] cursor-pointer h-3.5 w-3.5 rounded"
            />
            <span
              className={`text-xs font-medium ${
                rule.enabled ? "text-[#F5F6F8]" : "text-[#8B93A1]"
              }`}
            >
              {rule.enabled ? "Bật" : "Tắt"}
            </span>
          </label>

          {/* Delete Button */}
          {editable && (
            <button
              type="button"
              onClick={onDelete}
              className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-rose-500/10 hover:text-rose-400 transition cursor-pointer ml-1"
              title="Xóa quy tắc này"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
        </div>
      </div>

      {/* 2. Configure Stage, Action & Priority (when editable) */}
      {editable && (
        <div className="grid gap-3.5 sm:grid-cols-3 bg-[#0d0e12] p-4 rounded-xl border border-[#1f212e]">
          {/* Stage selection */}
          <div>
            <label className="block text-xs font-semibold text-[#8B93A1] mb-1.5">
              Giai đoạn kiểm tra (Stage)
            </label>
            <select
              value={rule.stage}
              onChange={(e) =>
                onUpdate({ stage: e.target.value as PolicyRule["stage"] })
              }
              className="w-full rounded-xl border border-[#1f212e] bg-[#12131a] px-3.5 py-2 text-xs text-[#F5F6F8] outline-none cursor-pointer focus:border-[#DCE6F2] transition"
            >
              <option value="PRE">PRE: Trước Retrieval (Chặn sớm)</option>
              <option value="POST">POST: Trước Gửi tin (Kiểm duyệt đầu ra)</option>
            </select>
          </div>

          {/* Action selection */}
          <div>
            <label className="block text-xs font-semibold text-[#8B93A1] mb-1.5">
              Hành động áp dụng (Action)
            </label>
            <select
              value={rule.action}
              onChange={(e) =>
                onUpdate({ action: e.target.value as PolicyRule["action"] })
              }
              className="w-full rounded-xl border border-[#1f212e] bg-[#12131a] px-3.5 py-2 text-xs text-[#F5F6F8] outline-none cursor-pointer focus:border-[#DCE6F2] transition"
            >
              <option value="FORCE_HANDOFF">FORCE_HANDOFF (Chuyển nhân viên)</option>
              <option value="BLOCK">BLOCK (Chặn trả lời câu hỏi)</option>
              <option value="REDACT">REDACT (Lọc & ẩn thông tin)</option>
            </select>
          </div>

          {/* Priority selection */}
          <div>
            <div className="flex items-center justify-between text-xs font-semibold text-[#8B93A1] mb-1.5">
              <span>Độ ưu tiên (Priority)</span>
              <span className="font-mono text-[#DCE6F2]">{rule.priority}</span>
            </div>
            <div className="flex items-center gap-2 pt-1">
              <input
                type="range"
                min="0"
                max="100"
                step="5"
                value={rule.priority}
                onChange={(e) => onUpdate({ priority: Number(e.target.value) })}
                className="w-full accent-[#DCE6F2] cursor-pointer"
              />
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
