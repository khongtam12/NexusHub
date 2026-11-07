"use client";

import { useState } from "react";
import {
  ArrowRightLeft,
  ChevronDown,
  ChevronUp,
  CircleSlash2,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import type { PolicyRule } from "@/services/fin-ai-test-lab.service";
import { TagChipInput } from "../../components/shared/tag-chip-input";
import {
  POLICY_ACTIONS,
  patchForPolicyAction,
  policyDisplayName,
  type PolicyAction,
} from "./policy-constants";

interface PolicyRuleCardProps {
  rule: PolicyRule;
  index: number;
  editable: boolean;
  onUpdate: (patch: Partial<PolicyRule>) => void;
  onDelete: () => void;
  onAddPhrase: (phrase: string) => void;
  onRemovePhrase: (index: number) => void;
  highlighted?: boolean;
  expanded?: boolean;
}

const ACTION_ICONS = {
  FORCE_HANDOFF: ArrowRightLeft,
  BLOCK: CircleSlash2,
  REDACT: ShieldCheck,
} satisfies Record<PolicyAction, typeof ArrowRightLeft>;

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
}: PolicyRuleCardProps) {
  const [internalExpanded, setInternalExpanded] = useState(true);
  const isExpanded = highlighted || controlledExpanded || (controlledExpanded === undefined && internalExpanded);
  const definition = POLICY_ACTIONS[rule.action];
  const ActionIcon = ACTION_ICONS[rule.action];

  return (
    <article
      className={`rounded-xl border p-4 transition-colors ${
        highlighted
          ? "border-amber-400 bg-amber-500/[0.04] ring-2 ring-amber-400/40"
          : rule.enabled
            ? "border-[#242A35] bg-[#141820] hover:border-[#343D4C]"
            : "border-dashed border-[#242A35] bg-[#0B0D12] opacity-65"
      }`}
    >
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex min-w-0 flex-1 items-start gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
            <ActionIcon className="h-4 w-4" />
          </span>
          <div className="min-w-0 flex-1">
            {editable ? (
              <input
                value={rule.name ?? ""}
                onChange={(event) => onUpdate({ name: event.target.value })}
                placeholder={`Policy name, for example “Legal requests”`}
                aria-label={`Policy ${index + 1} name`}
                className="h-8 w-full max-w-xl rounded-md border border-transparent bg-transparent px-1 text-sm font-semibold text-[#F5F6F8] outline-none placeholder:text-[#687181] hover:border-[#242A35] focus:border-[#DCE6F2]"
              />
            ) : (
              <h3 className="truncate text-sm font-semibold text-[#F5F6F8]">
                {policyDisplayName(rule)}
              </h3>
            )}
            <p className="mt-1 text-xs text-[#8B93A1]">
              When a phrase matches, <span className="text-[#DCE6F2]">{definition.label.toLowerCase()}</span>.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={!editable}
            onClick={() => onUpdate({ enabled: !rule.enabled })}
            aria-pressed={rule.enabled}
            className={`rounded-full border px-2.5 py-1 text-[11px] font-medium transition-colors disabled:cursor-not-allowed ${
              rule.enabled
                ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                : "border-[#343D4C] bg-[#0B0D12] text-[#8B93A1]"
            }`}
          >
            {rule.enabled ? "Active" : "Paused"}
          </button>
          <button
            type="button"
            onClick={() => setInternalExpanded((value) => !value)}
            className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8]"
            aria-label={isExpanded ? "Collapse policy" : "Expand policy"}
          >
            {isExpanded ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
          </button>
          {editable && (
            <button
              type="button"
              onClick={onDelete}
              className="rounded-lg p-1.5 text-[#8B93A1] hover:bg-rose-500/10 hover:text-rose-400"
              aria-label="Delete policy"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
        </div>
      </header>

      {isExpanded && (
        <div className="mt-4 space-y-4 border-t border-[#242A35] pt-4">
          <div className="grid gap-4 lg:grid-cols-[minmax(240px,0.8fr)_minmax(0,1.2fr)]">
            <div className="space-y-2">
              <label className="block text-xs font-semibold text-[#DCE6F2]">What should happen?</label>
              {editable ? (
                <div className="space-y-2">
                  {(Object.keys(POLICY_ACTIONS) as PolicyAction[]).map((action) => {
                    const item = POLICY_ACTIONS[action];
                    const Icon = ACTION_ICONS[action];
                    const selected = rule.action === action;
                    return (
                      <button
                        key={action}
                        type="button"
                        onClick={() => onUpdate(patchForPolicyAction(action))}
                        className={`flex w-full items-start gap-2.5 rounded-lg border p-3 text-left transition-colors ${
                          selected
                            ? "border-[#8798FF] bg-[#8798FF]/10"
                            : "border-[#242A35] bg-[#0B0D12] hover:border-[#343D4C]"
                        }`}
                      >
                        <Icon className={`mt-0.5 h-4 w-4 shrink-0 ${selected ? "text-[#AEB9FF]" : "text-[#8B93A1]"}`} />
                        <span>
                          <span className="block text-xs font-semibold text-[#F5F6F8]">{item.label}</span>
                          <span className="mt-0.5 block text-[11px] leading-4 text-[#8B93A1]">{item.description}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
              ) : (
                <div className="rounded-lg border border-[#242A35] bg-[#0B0D12] p-3">
                  <p className="text-xs font-semibold text-[#F5F6F8]">{definition.label}</p>
                  <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">{definition.result}</p>
                </div>
              )}
            </div>

            <div className="space-y-3">
              <TagChipInput
                tags={rule.phrases}
                editable={editable}
                onAddTag={onAddPhrase}
                onRemoveTag={onRemovePhrase}
                label="Apply when the message contains"
                placeholder="Type a word or phrase, then press Enter"
                hint="Matching ignores uppercase and lowercase. Add the phrases customers normally use."
              />
              <div>
                <label className="mb-1.5 block text-xs font-semibold text-[#DCE6F2]">Internal note</label>
                <textarea
                  disabled={!editable}
                  value={rule.description ?? ""}
                  onChange={(event) => onUpdate({ description: event.target.value })}
                  placeholder="Explain when your team expects this policy to be used."
                  rows={2}
                  className="w-full resize-none rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2] disabled:opacity-70"
                />
              </div>
            </div>
          </div>

          <p className="rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 py-2 text-[11px] leading-4 text-[#8B93A1]">
            <span className="font-semibold text-[#DCE6F2]">Result:</span> {definition.result}
          </p>
        </div>
      )}
    </article>
  );
}
