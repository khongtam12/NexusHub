"use client";

import { useState, useEffect } from "react";
import { InboxDropdown } from "./inbox-dropdown";

interface InviteTeammateModalProps {
  open: boolean;
  onClose: () => void;
}

export function InviteTeammateModal({ open, onClose }: InviteTeammateModalProps) {
  const [emailInput, setEmailInput] = useState("");
  const [primaryInboxes, setPrimaryInboxes] = useState<string[]>([]);
  const [secondaryInboxes, setSecondaryInboxes] = useState<string[]>([]);
  const [isSubmitting, setIsSubmitting] = useState(false);

  // Lock body scroll when modal is open
  useEffect(() => {
    document.body.style.overflow = open ? "hidden" : "";
    return () => { document.body.style.overflow = ""; };
  }, [open]);

  const handleContinue = async () => {
    if (!emailInput.trim()) return;
    setIsSubmitting(true);
    await new Promise((r) => setTimeout(r, 800));
    setIsSubmitting(false);
    onClose();
  };

  if (!open) return null;

  return (
    <>
      {/* Backdrop */}
      <div
        className="fixed inset-0 z-[100] bg-black/60 backdrop-blur-sm"
        onClick={onClose}
      />

      {/* Slide-over Panel */}
      <div
        className="fixed inset-y-0 right-0 z-[110] flex w-full max-w-[640px] flex-col bg-[#0d0e12]"
        style={{ borderLeft: "1px solid rgba(255,255,255,0.06)" }}
      >
        {/* Header */}
        <div className="flex h-14 shrink-0 items-center justify-between border-b border-white/5 px-6">
          <div className="flex items-center gap-2 text-[14px] font-medium">
            <button
              type="button"
              onClick={onClose}
              className="text-slate-400 hover:text-white transition"
            >
              All teammates
            </button>
            <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4 text-slate-600">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
            </svg>
            <span className="text-white">Invite teammates</span>
          </div>

          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={onClose}
              className="rounded-xl border border-white/10 bg-white/5 px-4 py-1.5 text-sm font-medium text-slate-300 hover:bg-white/10 hover:text-white transition"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleContinue}
              disabled={isSubmitting || !emailInput.trim()}
              className={[
                "rounded-xl px-4 py-1.5 text-sm font-semibold transition",
                isSubmitting || !emailInput.trim()
                  ? "cursor-not-allowed bg-slate-800 text-slate-500"
                  : "bg-white text-black hover:bg-slate-100",
              ].join(" ")}
            >
              {isSubmitting ? "Sending..." : "Continue and set permissions"}
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex-1 space-y-8 overflow-y-auto px-8 py-8">
          {/* Email section */}
          <div className="space-y-3">
            <div>
              <h3 className="text-[15px] font-bold text-white">Invite new teammates</h3>
              <p className="mt-1 text-xs leading-relaxed text-slate-400">
                You can invite multiple teammates by separating them with a comma, space or newline.
              </p>
            </div>
            <textarea
              id="teammate-email-input"
              value={emailInput}
              onChange={(e) => setEmailInput(e.target.value)}
              placeholder="Enter your teammates' email addresses"
              rows={5}
              className="w-full resize-none rounded-xl border border-white/10 bg-[#12131a] px-4 py-3 text-sm text-white outline-none placeholder:text-slate-600 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
            />
          </div>

          {/* Inbox section */}
          <div className="space-y-5">
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-[15px] font-bold text-white">Configure their inboxes</h3>
                <span className="rounded-md bg-slate-700/60 px-2 py-0.5 text-[11px] font-semibold text-slate-400">
                  Optional
                </span>
              </div>
              <p className="mt-1 text-xs leading-relaxed text-slate-400">
                Choose which inboxes your teammates should be added to.
              </p>
            </div>

            <div className="space-y-4">
              <div className="space-y-2">
                <label className="block text-[11px] font-bold uppercase tracking-[0.15em] text-slate-500">
                  Primary
                </label>
                <InboxDropdown
                  id="primary-inbox"
                  selected={primaryInboxes}
                  onChange={setPrimaryInboxes}
                />
              </div>

              <div className="space-y-2">
                <label className="block text-[11px] font-bold uppercase tracking-[0.15em] text-slate-500">
                  Secondary
                </label>
                <InboxDropdown
                  id="secondary-inbox"
                  selected={secondaryInboxes}
                  onChange={setSecondaryInboxes}
                />
              </div>
            </div>
          </div>
        </div>
      </div>
    </>
  );
}
