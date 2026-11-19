"use client";

import { useState } from "react";
import { Modal } from "antd";
import { ArrowRightLeft, CircleSlash2, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import type { PolicyRule } from "@/services/fin-ai-test-lab.service";
import { TagChipInput } from "../../components/shared/tag-chip-input";
import {
  POLICY_ACTIONS,
  patchForPolicyAction,
  policyDisplayName,
  type PolicyAction,
} from "./policy-constants";

interface PolicyRuleModalProps {
  open: boolean;
  mode: "add" | "edit";
  modalKey: string;
  initialRule: PolicyRule | null;
  editable: boolean;
  onCancel: () => void;
  onSave: (rule: PolicyRule) => void;
}

const ACTION_ICONS = {
  FORCE_HANDOFF: ArrowRightLeft,
  BLOCK: CircleSlash2,
  REDACT: ShieldCheck,
} satisfies Record<PolicyAction, typeof ArrowRightLeft>;

function PolicyRuleModalForm({
  mode,
  initialRule,
  editable,
  onCancel,
  onSave,
}: Omit<PolicyRuleModalProps, "open" | "modalKey"> & {
  initialRule: PolicyRule;
}) {
  const [draft, setDraft] = useState<PolicyRule>(() => ({
    ...initialRule,
    phrases: [...initialRule.phrases],
  }));

  const definition = POLICY_ACTIONS[draft.action];

  const handleAddPhrase = (phrase: string) => {
    const value = phrase.trim();
    if (!value || draft.phrases.includes(value)) return;
    setDraft((prev) => ({ ...prev, phrases: [...prev.phrases, value] }));
  };

  const handleRemovePhrase = (phraseIndex: number) => {
    setDraft((prev) => ({
      ...prev,
      phrases: prev.phrases.filter((_, index) => index !== phraseIndex),
    }));
  };

  const handleSubmit = () => {
    const missingNewName =
      draft.code.startsWith("policy-") && !draft.name?.trim();
    const hasPhrase = draft.phrases.some((phrase) => phrase.trim());
    if (missingNewName || !hasPhrase) {
      toast.error("Every policy needs a name and at least one trigger phrase.");
      return;
    }

    onSave({
      ...draft,
      name: draft.name?.trim() || policyDisplayName(draft),
      description: draft.description?.trim() || undefined,
      phrases: draft.phrases.map((phrase) => phrase.trim()).filter(Boolean),
    });
  };

  return (
    <div className="space-y-5 pt-2 font-sans text-[#B5BBC5]">
      {/* Policy Name + Status */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <label className="flex-1 space-y-1.5">
          <span className="block text-xs font-medium text-[#D1D7E0]">
            Policy name
          </span>
          <input
            type="text"
            disabled={!editable}
            value={draft.name ?? ""}
            onChange={(event) =>
              setDraft((prev) => ({ ...prev, name: event.target.value }))
            }
            placeholder={
              !initialRule.code.startsWith("policy-")
                ? policyDisplayName(initialRule)
                : "For example: Legal requests or Urgent refunds"
            }
            className="h-9.5 w-full rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs sm:text-sm text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2] disabled:opacity-70"
          />
        </label>

        <div className="space-y-1.5">
          <span className="block text-xs font-medium text-[#D1D7E0]">
            Status
          </span>
          <button
            type="button"
            disabled={!editable}
            onClick={() =>
              setDraft((prev) => ({ ...prev, enabled: !prev.enabled }))
            }
            aria-pressed={draft.enabled}
            className={`inline-flex h-9.5 items-center gap-2 rounded-lg border px-3.5 text-xs font-medium transition-colors cursor-pointer disabled:cursor-not-allowed ${
              draft.enabled
                ? "border-emerald-500/25 bg-emerald-500/10 text-emerald-300"
                : "border-white/[0.08] bg-[#0B0D12] text-[#8B93A1]"
            }`}
          >
            <span
              className={`h-1.5 w-1.5 rounded-full ${
                draft.enabled ? "bg-emerald-400" : "bg-[#8B93A1]"
              }`}
            />
            {draft.enabled ? "Active" : "Paused"}
          </button>
        </div>
      </div>

      {/* What should happen */}
      <div className="space-y-2">
        <span className="block text-xs font-medium text-[#D1D7E0]">
          What should Fin do?
        </span>
        {editable ? (
          <div className="grid gap-2">
            {(Object.keys(POLICY_ACTIONS) as PolicyAction[]).map((action) => {
              const item = POLICY_ACTIONS[action];
              const Icon = ACTION_ICONS[action];
              const isSelected = draft.action === action;
              return (
                <button
                  key={action}
                  type="button"
                  onClick={() =>
                    setDraft((prev) => ({
                      ...prev,
                      ...patchForPolicyAction(action),
                    }))
                  }
                  className={`flex w-full items-start gap-3 rounded-lg border p-3 text-left transition-colors cursor-pointer ${
                    isSelected
                      ? "border-white/[0.24] bg-[#191E28]"
                      : "border-white/[0.07] bg-[#0B0D12] hover:border-white/[0.14]"
                  }`}
                >
                  <span
                    className={`mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-md border ${
                      isSelected
                        ? "border-white/[0.15] bg-[#12151C] text-[#F5F6F8]"
                        : "border-white/[0.07] bg-[#12151C] text-[#8B93A1]"
                    }`}
                  >
                    <Icon className="h-3.5 w-3.5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <span className="block text-xs font-medium text-[#F5F6F8]">
                      {item.label}
                    </span>
                    <span className="mt-0.5 block text-[11px] leading-4 text-[#8B93A1]">
                      {item.description}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        ) : (
          <div className="rounded-lg border border-white/[0.07] bg-[#0B0D12] p-3">
            <p className="text-xs font-medium text-[#F5F6F8]">
              {definition.label}
            </p>
            <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">
              {definition.result}
            </p>
          </div>
        )}
      </div>

      {/* Phrases */}
      <TagChipInput
        tags={draft.phrases}
        editable={editable}
        onAddTag={handleAddPhrase}
        onRemoveTag={handleRemovePhrase}
        label={
          draft.action === "REDACT"
            ? "Sensitive words or patterns to protect"
            : "Customer phrases that trigger this policy"
        }
        placeholder="Type a word or phrase, then press Enter"
        hint={
          draft.action === "REDACT"
            ? "Matching ignores uppercase and lowercase. Fin holds replies containing these terms for review."
            : "Matching ignores uppercase and lowercase. Add words customers normally use."
        }
      />

      {/* Internal note */}
      <label className="block space-y-1.5">
        <span className="block text-xs font-medium text-[#D1D7E0]">
          Internal note{" "}
          <span className="font-normal text-[#8B93A1]">(optional)</span>
        </span>
        <textarea
          disabled={!editable}
          value={draft.description ?? ""}
          onChange={(event) =>
            setDraft((prev) => ({ ...prev, description: event.target.value }))
          }
          placeholder="Explain when your team expects this policy to be used."
          rows={2}
          className="w-full resize-none rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 py-2 text-xs leading-5 text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2] disabled:opacity-70"
        />
      </label>

      <p className="rounded-lg border border-white/[0.07] bg-[#0B0D12] px-3 py-2.5 text-[11px] leading-4 text-[#8B93A1]">
        <span className="font-medium text-[#D1D7E0]">Result:</span>{" "}
        {definition.result}
      </p>

      {/* Footer */}
      <div className="flex items-center justify-end gap-2.5 border-t border-white/[0.07] pt-4">
        <button
          type="button"
          onClick={onCancel}
          className="inline-flex h-9 items-center rounded-lg border border-white/[0.08] bg-transparent px-4 text-xs font-medium text-[#B5BBC5] transition-colors hover:border-white/[0.16] hover:text-[#F5F6F8] cursor-pointer"
        >
          {editable ? "Cancel" : "Close"}
        </button>
        {editable && (
          <button
            type="button"
            onClick={handleSubmit}
            className="inline-flex h-9 items-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
          >
            {mode === "add" ? "Add policy" : "Save changes"}
          </button>
        )}
      </div>
    </div>
  );
}

export function PolicyRuleModal({
  open,
  mode,
  modalKey,
  initialRule,
  editable,
  onCancel,
  onSave,
}: PolicyRuleModalProps) {
  const modalTitle = !editable
    ? "Policy details"
    : mode === "add"
      ? "Add policy"
      : "Edit policy";

  return (
    <Modal
      open={open}
      onCancel={onCancel}
      width={680}
      centered
      footer={null}
      title={
        <div className="text-base font-medium text-[#F5F6F8]">{modalTitle}</div>
      }
    >
      {open && initialRule && (
        <PolicyRuleModalForm
          key={modalKey}
          mode={mode}
          initialRule={initialRule}
          editable={editable}
          onCancel={onCancel}
          onSave={onSave}
        />
      )}
    </Modal>
  );
}
