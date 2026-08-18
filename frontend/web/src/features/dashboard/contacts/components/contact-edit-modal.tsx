"use client";

import { useState } from "react";
import type { ContactResponse, UpdateContactRequest } from "@/services/contact.service";

interface ContactEditModalProps {
  contact: ContactResponse;
  isSubmitting: boolean;
  onSubmit: (payload: UpdateContactRequest) => void;
  onClose: () => void;
}

function FormField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string;
  onChange: (val: string) => void;
}) {
  return (
    <label className="block">
      <span className="mb-1.5 block text-xs font-semibold uppercase tracking-wider text-slate-500">{label}</span>
      <input
        type="text"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="w-full rounded-xl border border-white/8 bg-white/5 px-3.5 py-2 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
      />
    </label>
  );
}

export function ContactEditModal({ contact, isSubmitting, onSubmit, onClose }: ContactEditModalProps) {
  const [name, setName] = useState(contact.name || "");
  const [email, setEmail] = useState(contact.email || "");
  const [phone, setPhone] = useState(contact.phone || "");
  const [company, setCompany] = useState(contact.company || "");
  const [avatarUrl, setAvatarUrl] = useState(contact.avatarUrl || "");

  const handleSubmit = () => {
    onSubmit({
      name: name.trim(),
      email: email.trim(),
      phone: phone.trim(),
      company: company.trim(),
      avatarUrl: avatarUrl.trim(),
    });
  };

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md space-y-4 rounded-2xl border border-slate-800 bg-[#14151b] p-6 text-white shadow-2xl">
        <h3 className="text-base font-bold">Sửa thông tin contact</h3>

        <div className="space-y-3">
          <FormField label="Name" value={name} onChange={setName} />
          <FormField label="Email" value={email} onChange={setEmail} />
          <FormField label="Phone" value={phone} onChange={setPhone} />
          <FormField label="Company" value={company} onChange={setCompany} />
          <FormField label="Avatar URL" value={avatarUrl} onChange={setAvatarUrl} />
        </div>

        <div className="flex justify-end gap-2.5 pt-2">
          <button
            type="button"
            disabled={isSubmitting}
            onClick={onClose}
            className="rounded-xl bg-slate-800 px-4 py-2 text-xs text-slate-300 transition hover:bg-slate-700"
          >
            Hủy bỏ
          </button>
          <button
            type="button"
            disabled={isSubmitting}
            onClick={handleSubmit}
            className="rounded-xl bg-orange-500 px-5 py-2 text-xs font-bold text-white shadow-lg transition hover:bg-orange-600 disabled:opacity-50"
          >
            {isSubmitting ? "Đang lưu..." : "Lưu thay đổi"}
          </button>
        </div>
      </div>
    </div>
  );
}
