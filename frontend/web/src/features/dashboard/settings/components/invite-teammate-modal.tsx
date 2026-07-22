"use client";

import { useState, useEffect, useRef } from "react";

interface InviteTeammateModalProps {
  open: boolean;
  onClose: () => void;
}

const INBOX_OPTIONS = [
  { id: "inbox-1", label: "Support" },
  { id: "inbox-2", label: "Sales" },
  { id: "inbox-3", label: "Engineering" },
  { id: "inbox-4", label: "Billing" },
];

function InboxDropdown({
  id,
  selected,
  onChange,
}: {
  id: string;
  selected: string[];
  onChange: (val: string[]) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", handler);
    return () => document.removeEventListener("mousedown", handler);
  }, []);

  const toggle = (optId: string) => {
    onChange(
      selected.includes(optId)
        ? selected.filter((s) => s !== optId)
        : [...selected, optId]
    );
  };

  const label =
    selected.length === 0
      ? "Select inboxes"
      : selected
          .map((s) => INBOX_OPTIONS.find((o) => o.id === s)?.label)
          .filter(Boolean)
          .join(", ");

  return (
    <div ref={ref} className="relative inline-block">
      <button
        type="button"
        id={id}
        onClick={() => setOpen((o) => !o)}
        className="flex items-center gap-2 rounded-xl border border-white/10 bg-[#1a1c24] px-4 py-2 text-sm text-slate-200 hover:bg-white/5 transition"
      >
        <span className="max-w-[160px] truncate">{label}</span>
        <svg
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          className={["h-4 w-4 text-slate-500 transition-transform duration-150", open ? "rotate-180" : ""].join(" ")}
        >
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute left-0 top-full z-50 mt-1.5 w-48 rounded-xl border border-white/10 bg-[#16181f] py-1.5 shadow-[0_20px_50px_rgba(0,0,0,0.6)]">
          {INBOX_OPTIONS.map((opt) => {
            const isChecked = selected.includes(opt.id);
            return (
              <button
                key={opt.id}
                type="button"
                onClick={() => toggle(opt.id)}
                className="flex w-full items-center gap-3 px-4 py-2 text-left text-sm text-slate-300 hover:bg-white/5 transition"
              >
                <span
                  className={[
                    "flex h-4 w-4 shrink-0 items-center justify-center rounded border transition",
                    isChecked
                      ? "border-orange-500 bg-orange-500 text-white"
                      : "border-slate-700 bg-transparent",
                  ].join(" ")}
                >
                  {isChecked && (
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={3.5} className="h-2.5 w-2.5">
                      <polyline points="20 6 9 17 4 12" />
                    </svg>
                  )}
                </span>
                {opt.label}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

export function InviteTeammateModal({ open, onClose }: InviteTeammateModalProps) {
  const [emailInput, setEmailInput] = useState("");
  const [primaryInboxes, setPrimaryInboxes] = useState<string[]>([]);
  const [secondaryInboxes, setSecondaryInboxes] = useState<string[]>([]);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleContinue = async () => {
    const trimmed = emailInput.trim();
    if (!trimmed) return;

    setIsSubmitting(true);
    await new Promise((r) => setTimeout(r, 800));
    setIsSubmitting(false);
    onClose();
  };

  // Lock body scroll when modal is open
  useEffect(() => {
    if (open) {
      document.body.style.overflow = "hidden";
    } else {
      document.body.style.overflow = "";
    }
    return () => {
      document.body.style.overflow = "";
    };
  }, [open]);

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
        className="fixed inset-y-0 right-0 z-[110] w-full max-w-[640px] bg-[#0d0e12] shadow-[−20px_0_60px_rgba(0,0,0,0.6)] flex flex-col"
        style={{ borderLeft: "1px solid rgba(255,255,255,0.06)" }}
      >
        {/* Panel Header */}
        <div className="flex h-14 items-center justify-between border-b border-white/5 px-6">
          {/* Breadcrumb */}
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

          {/* Action Buttons */}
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
                  ? "bg-slate-800 text-slate-500 cursor-not-allowed"
                  : "bg-white text-black hover:bg-slate-100",
              ].join(" ")}
            >
              {isSubmitting ? "Sending..." : "Continue and set permissions"}
            </button>
          </div>
        </div>

        {/* Panel Body */}
        <div className="flex-1 overflow-y-auto px-8 py-8 space-y-8">
          {/* Section: Invite emails */}
          <div className="space-y-3">
            <div>
              <h3 className="text-[15px] font-bold text-white">Invite new teammates</h3>
              <p className="mt-1 text-xs text-slate-400 leading-relaxed">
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

          {/* Section: Configure inboxes */}
          <div className="space-y-5">
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-[15px] font-bold text-white">Configure their inboxes</h3>
                <span className="rounded-md bg-slate-700/60 px-2 py-0.5 text-[11px] font-semibold text-slate-400">
                  Optional
                </span>
              </div>
              <p className="mt-1 text-xs text-slate-400 leading-relaxed">
                Choose which inboxes your teammates should be added to.
              </p>
            </div>

            <div className="space-y-4">
              {/* Primary */}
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

              {/* Secondary */}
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
