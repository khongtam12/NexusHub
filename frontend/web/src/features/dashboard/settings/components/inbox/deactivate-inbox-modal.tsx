"use client";

import React, { useState, useEffect } from "react";
import {
  conversationService,
  TeamInboxDetail,
  InboxDeactivationImpact,
} from "@/services/conversation.service";

interface DeactivateInboxModalProps {
  isOpen: boolean;
  inbox: TeamInboxDetail | null;
  onClose: () => void;
  onSuccess: () => void;
}

export const DeactivateInboxModal: React.FC<DeactivateInboxModalProps> = ({
  isOpen,
  inbox,
  onClose,
  onSuccess,
}) => {
  const [impact, setImpact] = useState<InboxDeactivationImpact | null>(null);
  const [isLoadingImpact, setIsLoadingImpact] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [transferOpenConvs, setTransferOpenConvs] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    if (isOpen && inbox) {
      setIsLoadingImpact(true);
      setErrorMessage(null);
      setTransferOpenConvs(true);
      conversationService
        .getDeactivationImpact(inbox.id)
        .then((res) => {
          setImpact(res);
        })
        .catch((err) => {
          console.error("Failed to load deactivation impact:", err);
          setErrorMessage(
            err.response?.data?.message ||
              "Couldn't check the impact data for this inbox."
          );
        })
        .finally(() => {
          setIsLoadingImpact(false);
        });
    } else {
      setImpact(null);
      setErrorMessage(null);
    }
  }, [isOpen, inbox]);

  if (!isOpen || !inbox) return null;

  const isDefault = Boolean(impact?.isDefault ?? (impact as any)?.default ?? inbox.isDefault ?? (inbox as any)?.default);
  const openCount = impact?.openConversationCount ?? 0;
  const mappedCount = impact?.mappedChannelCount ?? 0;
  const defaultName = impact?.defaultInboxName || "Default inbox";
  const canDeactivate = !isDefault && (openCount === 0 || transferOpenConvs);

  const handleConfirm = async () => {
    if (!canDeactivate || isSubmitting) return;

    try {
      setIsSubmitting(true);
      setErrorMessage(null);
      await conversationService.toggleInboxStatus(inbox.id, {
        isArchived: true,
        transferOpenConversations: openCount > 0 ? transferOpenConvs : false,
      });
      onSuccess();
      onClose();
    } catch (err: any) {
      console.error("Failed to deactivate inbox:", err);
      setErrorMessage(
        err.response?.data?.message ||
          "Couldn't deactivate the inbox. Please try again later."
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-fade-in select-none font-sans">
      <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#1e212b] p-6 shadow-2xl space-y-4 text-slate-100">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-3">
          <div className="space-y-0.5">
            <h3 className="text-sm md:text-base font-bold text-white">
              {isDefault ? "Can't deactivate" : "Deactivate inbox"}
            </h3>
            <p className="text-xs text-slate-400">
              Team: <span className="font-semibold text-slate-200">{inbox.name}</span>
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="text-slate-400 hover:text-white transition text-sm"
          >
            ✕
          </button>
        </div>

        {/* Content */}
        {isLoadingImpact ? (
          <div className="py-6 text-center text-xs text-slate-400">
            Checking impact...
          </div>
        ) : isDefault ? (
          /* Case 1: Default Inbox Protection */
          <div className="space-y-3">
            <div className="rounded-xl border border-amber-500/20 bg-amber-500/10 p-3.5 text-xs text-amber-200 leading-relaxed space-y-1.5">
              <p className="font-semibold text-amber-300">
                The default inbox is protected
              </p>
              <p className="text-slate-300">
                This is the main intake inbox and the fallback routing target for the whole system.
              </p>
              <p className="text-slate-400 text-[11px]">
                To deactivate it, first set another inbox as the <strong>Default</strong>.
              </p>
            </div>
          </div>
        ) : (
          /* Case 2: Regular Inbox */
          <div className="space-y-3 text-xs">
            <p className="text-slate-300 leading-relaxed">
              Are you sure you want to deactivate this inbox?
              {mappedCount > 0 && (
                <>
                  {" "}New messages from <strong className="text-white">{mappedCount} linked channels</strong> will be routed automatically to <strong className="text-slate-200">{defaultName}</strong>.
                </>
              )}
            </p>

            {/* Conversation Status & Option */}
            {openCount > 0 ? (
              <div className="rounded-xl border border-white/10 bg-[#161822] p-3.5 space-y-2.5">
                <div className="flex items-center justify-between text-xs">
                  <span className="text-slate-400">Open conversations:</span>
                  <span className="font-bold text-amber-400">{openCount} conversations</span>
                </div>

                <label className="flex items-start gap-2.5 cursor-pointer pt-2 border-t border-white/5">
                  <input
                    type="checkbox"
                    checked={transferOpenConvs}
                    onChange={(e) => setTransferOpenConvs(e.target.checked)}
                    className="mt-0.5 h-4 w-4 rounded border-white/20 bg-[#1e212b] text-indigo-600 focus:ring-0 focus:outline-none"
                  />
                  <div className="text-xs space-y-0.5">
                    <span className="font-semibold text-white">
                      Move all conversations to {defaultName}
                    </span>
                    <p className="text-[11px] text-slate-400 leading-relaxed">
                      Agents of the default inbox will keep handling these conversations.
                    </p>
                  </div>
                </label>

                {!transferOpenConvs && (
                  <p className="text-[11px] text-rose-400 pt-1 border-t border-white/5 leading-relaxed">
                    ⚠️ You need to resolve all {openCount} conversations before you can deactivate it.
                  </p>
                )}
              </div>
            ) : (
              <div className="rounded-xl border border-white/10 bg-[#161822] p-3 text-xs text-slate-400 flex items-center justify-between">
                <span>Open conversations:</span>
                <span className="text-emerald-400 font-semibold">0 (safe to deactivate)</span>
              </div>
            )}

            {/* Error Message */}
            {errorMessage && (
              <div className="rounded-lg bg-rose-500/10 border border-rose-500/20 p-2.5 text-xs text-rose-300">
                {errorMessage}
              </div>
            )}
          </div>
        )}

        {/* Footer */}
        <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-white/10">
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="rounded-full bg-[#2a2d3a] px-4 py-1.5 text-xs font-semibold text-slate-300 hover:bg-white/10 transition border border-white/10 disabled:opacity-50"
          >
            {isDefault ? "Close" : "Cancel"}
          </button>

          {!isDefault && (
            <button
              type="button"
              onClick={handleConfirm}
              disabled={!canDeactivate || isSubmitting}
              className="rounded-full bg-rose-600 hover:bg-rose-500 disabled:opacity-40 disabled:cursor-not-allowed px-4 py-1.5 text-xs font-bold text-white transition shadow"
            >
              {isSubmitting ? "Processing..." : "Deactivate"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
