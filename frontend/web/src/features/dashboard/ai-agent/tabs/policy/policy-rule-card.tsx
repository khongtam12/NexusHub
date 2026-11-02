"use client";

import React, { useEffect, useState } from "react";
import {
  ArrowRightLeft,
  ChevronDown,
  ChevronUp,
  EyeOff,
  Hash,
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
  highlighted?: boolean;
  expanded?: boolean;
  onToggleExpand?: () => void;
}

export function PolicyRuleCard({
  rule,
  index,
  editable,
  onUpdate,
  onDelete,
  onAddPhrase,
  onRemovePhrase,
  highlighted = false,
  expanded: controlledExpanded,
  onToggleExpand,
}: PolicyRuleCardProps) {
  const [internalExpanded, setInternalExpanded] = useState(true);

  // Use controlled state if provided, otherwise internal
  const isExpanded = controlledExpanded !== undefined ? controlledExpanded : internalExpanded;

  const toggleExpand = () => {
    if (onToggleExpand) {
      onToggleExpand();
    } else {
      setInternalExpanded((v) => !v);
    }
  };

  // Auto-expand if highlighted
  useEffect(() => {
    if (highlighted && !isExpanded) {
      if (onToggleExpand) {
        onToggleExpand();
      } else {
        setInternalExpanded(true);
      }
    }
  }, [highlighted, isExpanded, onToggleExpand]);

  const isPre = rule.stage === "PRE";
  const isHandoff = rule.action === "FORCE_HANDOFF";
  const isBlock = rule.action === "BLOCK";
  const isRedact = rule.action === "REDACT";

  // Action badge styling
  const renderActionBadge = () => {
    if (isBlock) {
      return (
        <span className="inline-flex items-center gap-1.5 rounded-md border border-rose-500/30 bg-rose-500/10 px-2 py-0.5 text-[11px] font-semibold text-rose-400">
          <ShieldAlert className="h-3 w-3 shrink-0" />
          <span>BLOCK</span>
        </span>
      );
    }
    if (isHandoff) {
      return (
        <span className="inline-flex items-center gap-1.5 rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-[11px] font-semibold text-amber-400">
          <ArrowRightLeft className="h-3 w-3 shrink-0" />
          <span>FORCE_HANDOFF</span>
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1.5 rounded-md border border-indigo-500/30 bg-indigo-500/10 px-2 py-0.5 text-[11px] font-semibold text-indigo-400">
        <EyeOff className="h-3 w-3 shrink-0" />
        <span>REDACT</span>
      </span>
    );
  };

  // Stage badge styling
  const renderStageBadge = () => {
    if (isPre) {
      return (
        <span className="inline-flex items-center gap-1 rounded-md border border-sky-500/30 bg-sky-500/10 px-2 py-0.5 text-[11px] font-mono font-medium text-sky-400">
          <span>Gate 1: PRE</span>
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded-md border border-purple-500/30 bg-purple-500/10 px-2 py-0.5 text-[11px] font-mono font-medium text-purple-400">
        <span>Gate 2: POST</span>
      </span>
    );
  };

  return (
    <div
      className={`rounded-xl border transition-all duration-300 ease-out p-4.5 space-y-4 ${
        highlighted
          ? "border-amber-400/90 bg-amber-500/[0.04] ring-2 ring-amber-400/80 shadow-lg shadow-amber-500/10"
          : rule.enabled
          ? "border-[#242A35] bg-[#141820] hover:border-[#343D4C]"
          : "border-dashed border-[#242A35]/70 bg-[#0B0D12]/70 opacity-60"
      }`}
    >
      {/* 1. Header Row */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#242A35] pb-3.5">
        <div className="flex flex-wrap items-center gap-2.5 min-w-0 flex-1">
          {/* Index indicator */}
          <span className="flex h-7 px-2 shrink-0 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-xs font-mono font-bold text-[#8B93A1]">
            #{index + 1}
          </span>

          {/* Slug Code */}
          {editable ? (
            <div className="relative flex items-center min-w-0 max-w-xs flex-1">
              <Hash className="absolute left-2.5 h-3.5 w-3.5 text-[#8B93A1] pointer-events-none" />
              <input
                type="text"
                value={rule.code}
                onChange={(e) =>
                  onUpdate({
                    code: e.target.value.toLowerCase().replace(/[^a-z0-9_-]/g, ""),
                  })
                }
                placeholder="slug_code (e.g. legal-advice)"
                className="h-8.5 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] pl-8 pr-3 text-xs font-mono font-semibold text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              />
            </div>
          ) : (
            <span className="font-mono text-xs font-bold text-[#F5F6F8] tracking-tight truncate">
              #{rule.code || "unnamed-rule"}
            </span>
          )}

          {/* Stage & Action Badges */}
          <div className="flex items-center gap-1.5 flex-wrap">
            {renderStageBadge()}
            {renderActionBadge()}
            <span
              className={`rounded-md border px-1.5 py-0.5 text-[10px] font-mono font-bold ${
                rule.priority >= 80
                  ? "border-amber-500/30 bg-amber-500/10 text-amber-400"
                  : rule.priority >= 40
                  ? "border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]"
                  : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1]"
              }`}
              title="Execution Priority"
            >
              P{rule.priority}
            </span>
          </div>

          {/* Quick phrases summary when collapsed */}
          {!isExpanded && (
            <div className="text-[11px] text-[#8B93A1] truncate max-w-sm hidden md:inline-flex items-center gap-1.5 ml-2">
              <span className="font-semibold text-[#F5F6F8]">{rule.phrases.length} phrases:</span>
              <span className="truncate italic">
                {rule.phrases.length > 0
                  ? rule.phrases.slice(0, 3).join(", ") + (rule.phrases.length > 3 ? "…" : "")
                  : "No phrases added"}
              </span>
            </div>
          )}
        </div>

        {/* Right controls: Enable Switch, Collapse, Delete */}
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
            title={rule.enabled ? "Active (Click to disable)" : "Disabled (Click to enable)"}
          >
            <span
              className={`inline-block h-3.5 w-3.5 transform rounded-full bg-white transition-transform duration-150 ease-out ${
                rule.enabled ? "translate-x-4.5" : "translate-x-0.5"
              }`}
            />
          </button>
          <span className="text-[11px] font-medium text-[#8B93A1] w-12 whitespace-nowrap">
            {rule.enabled ? "Enabled" : "Disabled"}
          </span>

          {/* Expand / Collapse Button */}
          <button
            type="button"
            onClick={toggleExpand}
            className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
            title={isExpanded ? "Collapse rule" : "Expand rule details"}
          >
            {isExpanded ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
          </button>

          {/* Delete Button */}
          {editable && (
            <button
              type="button"
              onClick={onDelete}
              className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-rose-500/10 hover:text-rose-400 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-rose-400 shrink-0"
              title="Delete this rule"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
        </div>
      </div>

      {/* 2. Expanded Body: Stage, Action, Priority & Phrases */}
      {isExpanded && (
        <div className="space-y-4">
          {editable && (
            <div className="grid gap-3.5 sm:grid-cols-3 bg-[#0B0D12] p-4 rounded-xl border border-[#242A35]">
              {/* Stage selection */}
              <div className="space-y-1.5">
                <label className="block text-[11px] font-semibold text-[#8B93A1] whitespace-nowrap">
                  Evaluation Stage (Stage)
                </label>
                <div className="relative">
                  <select
                    value={rule.stage}
                    onChange={(e) =>
                      onUpdate({ stage: e.target.value as PolicyRule["stage"] })
                    }
                    className="w-full appearance-none rounded-lg border border-[#242A35] bg-[#141820] pl-3 pr-8 py-2 text-xs font-medium text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                  >
                    <option value="PRE">Gate 1: PRE (Pre-Retrieval)</option>
                    <option value="POST">Gate 2: POST (Post-Generation)</option>
                  </select>
                  <ChevronDown className="pointer-events-none absolute right-2.5 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
                </div>
                <p className="text-[10px] text-[#8B93A1] leading-relaxed">
                  {isPre
                    ? "Intercepts immediately upon receiving message, saving tokens"
                    : "Inspects and filters AI generated response before sending"}
                </p>
              </div>

              {/* Action selection */}
              <div className="space-y-1.5">
                <label className="block text-[11px] font-semibold text-[#8B93A1] whitespace-nowrap">
                  Action Applied (Action)
                </label>
                <div className="relative">
                  <select
                    value={rule.action}
                    onChange={(e) =>
                      onUpdate({ action: e.target.value as PolicyRule["action"] })
                    }
                    className="w-full appearance-none rounded-lg border border-[#242A35] bg-[#141820] pl-3 pr-8 py-2 text-xs font-semibold text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                  >
                    <option value="FORCE_HANDOFF">FORCE_HANDOFF (Transfer to human)</option>
                    <option value="BLOCK">BLOCK (Halt response)</option>
                    <option value="REDACT">REDACT (Filter & mask info)</option>
                  </select>
                  <ChevronDown className="pointer-events-none absolute right-2.5 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
                </div>
                <p className="text-[10px] text-[#8B93A1] leading-relaxed">
                  {isHandoff
                    ? "Automatically transfers conversation to human support specialist"
                    : isBlock
                    ? "Halts generation and delivers safe refusal fallback message"
                    : "Replaces confidential keywords with [REDACTED]"}
                </p>
              </div>

              {/* Priority selection */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between text-[11px] font-semibold text-[#8B93A1]">
                  <span className="whitespace-nowrap">Execution Priority</span>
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
                  <span>Low (0)</span>
                  <span>Default (50)</span>
                  <span>High (100)</span>
                </div>
              </div>
            </div>
          )}

          {/* 3. Phrases & Keyword Tags with unified Inline Container */}
          <TagChipInput
            tags={rule.phrases}
            editable={editable}
            onAddTag={onAddPhrase}
            onRemoveTag={onRemovePhrase}
            label="Trigger Keywords & Phrases"
            placeholder="Type keyword and hit Enter or paste list (,)..."
            hint="Case-insensitive matching • Paste comma or newline-separated list"
          />
        </div>
      )}
    </div>
  );
}
