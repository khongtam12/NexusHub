"use client";

import { useState } from "react";
import type { ContactResponse, IdentifyContactRequest } from "@/services/contact.service";

interface IdentifyContactModalProps {
  contact: ContactResponse;
  isSubmitting: boolean;
  onSubmit: (payload: IdentifyContactRequest) => void;
  onClose: () => void;
}

export function IdentifyContactModal({ contact, isSubmitting, onSubmit, onClose }: IdentifyContactModalProps) {
  const [name, setName] = useState(contact.name || "");
  const [email, setEmail] = useState(contact.email || "");
  const [phone, setPhone] = useState(contact.phone || "");

  const canSubmit = email.trim().length > 0 || phone.trim().length > 0;

  const handleSubmit = () => {
    if (!canSubmit) return;
    onSubmit({
      name: name.trim() || undefined,
      email: email.trim() || undefined,
      phone: phone.trim() || undefined,
    });
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md space-y-4 rounded-2xl border border-slate-800 bg-[#14151b] p-6 text-white shadow-2xl">
        <div>
          <h3 className="text-base font-bold">Identify contact</h3>
          <p className="mt-1 text-xs leading-relaxed text-slate-400">
            Enter an email or phone number to upgrade this contact from Guest to Identified. If the email already
            belongs to another contact, the two contacts will be merged automatically.
          </p>
        </div>

        <div className="space-y-3">
          <label className="block">
            <span className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-500">Name</span>
            <input
              type="text"
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="w-full rounded-xl border border-white/8 bg-white/5 px-3.5 py-2 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
            />
          </label>
          <label className="block">
            <span className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-500">Email</span>
            <input
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="w-full rounded-xl border border-white/8 bg-white/5 px-3.5 py-2 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
            />
          </label>
          <label className="block">
            <span className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-500">Phone</span>
            <input
              type="text"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              className="w-full rounded-xl border border-white/8 bg-white/5 px-3.5 py-2 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
            />
          </label>
          {!canSubmit && <p className="text-xs text-amber-400">Enter at least an email or phone number.</p>}
        </div>

        <div className="flex justify-end gap-2.5 pt-2">
          <button
            type="button"
            disabled={isSubmitting}
            onClick={onClose}
            className="rounded-xl bg-slate-800 px-4 py-2 text-xs text-slate-300 transition hover:bg-slate-700"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={isSubmitting || !canSubmit}
            onClick={handleSubmit}
            className="rounded-xl bg-sky-600 px-5 py-2 text-xs font-bold text-white shadow-lg transition hover:bg-sky-700 disabled:opacity-50"
          >
            {isSubmitting ? "Processing..." : "Identify"}
          </button>
        </div>
      </div>
    </div>
  );
}
