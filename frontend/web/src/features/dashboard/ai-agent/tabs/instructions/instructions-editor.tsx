"use client";

import React, { useState } from "react";
import { FileText, FlaskConical, Save, Send, Sparkles } from "lucide-react";
import { toast } from "sonner";
import { STARTER_PROMPT_TEMPLATE } from "./instructions-constants";
import { ConfirmationModal } from "../../components/shared/confirmation-modal";

interface InstructionsEditorProps {
  instructions: string;
  note: string;
  editable: boolean;
  saving: boolean;
  publishing: boolean;
  isDraft: boolean;
  dirty: boolean;
  canPublish: boolean;
  publishBlockedReason?: string;
  onChangeInstructions: (val: string) => void;
  onChangeNote: (val: string) => void;
  onSave: () => void;
  onTest: () => void;
  onPublish: () => void;
}

export function InstructionsEditor({
  instructions,
  note,
  editable,
  saving,
  publishing,
  isDraft,
  dirty,
  canPublish,
  publishBlockedReason,
  onChangeInstructions,
  onChangeNote,
  onSave,
  onTest,
  onPublish,
}: InstructionsEditorProps) {
  const [templateConfirmationOpen, setTemplateConfirmationOpen] = useState(false);

  const applyStarterTemplate = () => {
    onChangeInstructions(STARTER_PROMPT_TEMPLATE);
    setTemplateConfirmationOpen(false);
    toast.success("Applied starter prompt template.");
  };

  const requestStarterTemplate = () => {
    if (instructions.trim() && instructions.trim() !== STARTER_PROMPT_TEMPLATE) {
      setTemplateConfirmationOpen(true);
      return;
    }
    applyStarterTemplate();
  };

  return (
    <>
    <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-5">
      {/* Header */}
      <div className="flex flex-col gap-3.5 border-b border-[#242A35] pb-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
            <FileText className="h-4.5 w-4.5" />
          </span>
          <div>
            <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
              2. How your AI should help customers
            </h2>
            <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
              Add business-specific response habits. Platform safety, knowledge grounding, and published policies are already enforced separately.
            </p>
          </div>
        </div>

        {editable && (
          <button
            type="button"
            onClick={requestStarterTemplate}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-1.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer self-start sm:self-auto focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            title="Use a practical customer-support starting point"
          >
            <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2]" />
            <span>Use starter guidance</span>
          </button>
        )}
      </div>

      {/* Main Prompt Textarea */}
      <div>
        <textarea
          value={instructions}
          disabled={!editable}
          onChange={(e) => onChangeInstructions(e.target.value)}
          rows={16}
          placeholder="For example: answer directly, explain technical topics with a short example, ask one follow-up question when order details are missing, and involve a teammate for account-specific decisions."
          className="w-full resize-y rounded-lg border border-[#242A35] bg-[#0B0D12] p-4 text-sm leading-6 text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
        />
      </div>

      {/* Audit Note & Footer Actions */}
      <div className="pt-4.5 border-t border-[#242A35] space-y-4">
        <div>
          <label className="block text-xs font-semibold text-[#8B93A1] mb-1.5">
            What changed in this draft?
          </label>
          <input
            type="text"
            disabled={!editable}
            value={note}
            onChange={(e) => onChangeNote(e.target.value)}
            placeholder="For example: Made replies shorter and added an order-verification step."
            className="w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-4 py-2.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
          />
        </div>

        {editable && (
          <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
            <div className="max-w-md text-xs leading-5 text-[#8B93A1]">
              {isDraft && !canPublish
                ? (publishBlockedReason ?? "Save the draft and fix any instruction errors before publishing.")
                : "You can publish now. Previewing important behavior in Sandbox is recommended but optional."}
            </div>

            <div className="flex items-center gap-2.5">
              <button
                type="button"
                disabled={saving || !dirty}
                onClick={onSave}
                title={!dirty ? "This draft is already saved" : undefined}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-4 py-2 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                <Save className="h-3.5 w-3.5" />
                <span>{saving ? "Saving…" : "Save Draft"}</span>
              </button>

              {isDraft && !dirty && (
                <button
                  type="button"
                  onClick={onTest}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[#343D4C] bg-[#141820] px-4 py-2 text-xs font-semibold text-[#F5F6F8] hover:bg-[#191E28]"
                >
                  <FlaskConical className="h-3.5 w-3.5" />
                  <span>Preview in Sandbox</span>
                </button>
              )}

              {isDraft && (
                <button
                  type="button"
                  disabled={publishing || !canPublish}
                  onClick={onPublish}
                  title={publishBlockedReason}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
                >
                  <Send className="h-3.5 w-3.5" />
                  <span>{publishing ? "Publishing…" : "Publish changes"}</span>
                </button>
              )}
            </div>
          </div>
        )}
      </div>
    </section>
    <ConfirmationModal
      open={templateConfirmationOpen}
      type="warning"
      title="Replace the current instructions?"
      description="The starter guidance will replace the text currently in this draft. You can still edit it before saving."
      confirmText="Use starter guidance"
      cancelText="Keep current text"
      onCancel={() => setTemplateConfirmationOpen(false)}
      onConfirm={applyStarterTemplate}
    />
    </>
  );
}
