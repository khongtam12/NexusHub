"use client";

import { useEffect, useState } from "react";
import { contactService, type ContactResponse, type IdentifyContactRequest, type UpdateContactRequest } from "@/services/contact.service";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { ContactAvatar } from "./contact-avatar";
import { ContactStatusBadge } from "./contact-status-badge";
import { ContactTypeBadge } from "./contact-type-badge";
import { ContactEditModal } from "./contact-edit-modal";
import { IdentifyContactModal } from "./identify-contact-modal";
import { ContactChannelsTab } from "./contact-channels-tab";
import { ContactNotesTab } from "./contact-notes-tab";

type DetailTab = "channels" | "notes";

interface ContactDetailPanelProps {
  contactId: string;
  onClose: () => void;
  onChanged: () => void;
  onSwitchContact: (id: string) => void;
}

export function ContactDetailPanel({ contactId, onClose, onChanged, onSwitchContact }: ContactDetailPanelProps) {
  const [contact, setContact] = useState<ContactResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [activeTab, setActiveTab] = useState<DetailTab>("channels");

  const [showEditModal, setShowEditModal] = useState(false);
  const [showIdentifyModal, setShowIdentifyModal] = useState(false);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const [isMutating, setIsMutating] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    setActiveTab("channels");
    contactService
      .getContactById(contactId)
      .then((data) => {
        if (!cancelled) setContact(data);
      })
      .catch((err) => {
        console.error("Failed to load contact", err);
        if (!cancelled) toast.error("Không tải được thông tin contact");
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contactId]);

  const handleEditSubmit = async (payload: UpdateContactRequest) => {
    try {
      setIsMutating(true);
      const updated = await contactService.updateContact(contactId, payload);
      setContact(updated);
      setShowEditModal(false);
      toast.success("Đã cập nhật contact");
      onChanged();
    } catch (err) {
      console.error("Failed to update contact", err);
      toast.error("Không cập nhật được contact");
    } finally {
      setIsMutating(false);
    }
  };

  const handleIdentifySubmit = async (payload: IdentifyContactRequest) => {
    try {
      setIsMutating(true);
      const result = await contactService.identifyContact(contactId, payload);
      setShowIdentifyModal(false);
      onChanged();
      if (result.id !== contactId) {
        toast.warning("Contact này đã bị gộp vào một contact khác do trùng email");
        onSwitchContact(result.id);
      } else {
        setContact(result);
        toast.success("Đã xác thực contact");
      }
    } catch (err) {
      console.error("Failed to identify contact", err);
      toast.error("Không thực hiện được identify");
    } finally {
      setIsMutating(false);
    }
  };

  const handleDelete = async () => {
    try {
      setIsMutating(true);
      await contactService.deleteContact(contactId);
      toast.success("Đã xoá contact");
      setShowDeleteConfirm(false);
      onChanged();
      onClose();
    } catch (err) {
      console.error("Failed to delete contact", err);
      toast.error("Không xoá được contact");
    } finally {
      setIsMutating(false);
    }
  };

  return (
    <>
      <div className="fixed inset-0 z-40 bg-black/50" onClick={onClose} />
      <div className="fixed right-0 top-0 z-50 flex h-full w-full max-w-[440px] flex-col overflow-hidden border-l border-white/8 bg-[#0e0f15] shadow-2xl">
        {isLoading || !contact ? (
          <div className="flex flex-1 items-center justify-center text-sm text-slate-500">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Đang tải...</span>
            </div>
          </div>
        ) : (
          <>
            <div className="flex items-start justify-between border-b border-white/5 p-5">
              <div className="flex items-center gap-3">
                <ContactAvatar id={contact.id} name={contact.name} avatarUrl={contact.avatarUrl} size={48} />
                <div className="min-w-0">
                  <div className="text-base font-bold text-white">{contact.name || "Unnamed contact"}</div>
                  <div className="mt-1 flex items-center gap-1.5">
                    <ContactTypeBadge type={contact.type} />
                    <ContactStatusBadge status={contact.status} />
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={onClose}
                className="rounded-lg p-1.5 text-slate-500 transition hover:bg-white/5 hover:text-white"
              >
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-5 w-5">
                  <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
                </svg>
              </button>
            </div>

            <div className="flex items-center gap-2 border-b border-white/5 px-5 py-3">
              <button
                type="button"
                onClick={() => setShowEditModal(true)}
                className="rounded-xl border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-semibold text-slate-200 transition hover:bg-white/10"
              >
                Edit
              </button>
              {contact.type === "GUEST" && (
                <button
                  type="button"
                  onClick={() => setShowIdentifyModal(true)}
                  className="rounded-xl border border-sky-500/30 bg-sky-500/10 px-3 py-1.5 text-xs font-semibold text-sky-300 transition hover:bg-sky-500/20"
                >
                  Identify
                </button>
              )}
              <button
                type="button"
                onClick={() => setShowDeleteConfirm(true)}
                className="ml-auto rounded-xl border border-rose-500/30 bg-rose-500/10 px-3 py-1.5 text-xs font-semibold text-rose-300 transition hover:bg-rose-500/20"
              >
                Delete
              </button>
            </div>

            <div className="space-y-2 border-b border-white/5 p-5 text-sm">
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Email</span>
                <span className="text-slate-200">{contact.email || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Phone</span>
                <span className="text-slate-200">{contact.phone || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Company</span>
                <span className="text-slate-200">{contact.company || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Last activity</span>
                <span className="text-slate-200">
                  {contact.lastActivityAt ? new Date(contact.lastActivityAt).toLocaleString("vi-VN") : "—"}
                </span>
              </div>
            </div>

            <div className="flex border-b border-white/5 px-5">
              {(["channels", "notes"] as DetailTab[]).map((tab) => (
                <button
                  key={tab}
                  type="button"
                  onClick={() => setActiveTab(tab)}
                  className={`relative px-3 pb-3 pt-3 text-sm font-medium capitalize transition ${
                    activeTab === tab ? "text-orange-400" : "text-slate-400 hover:text-white"
                  }`}
                >
                  {tab}
                  {activeTab === tab && <span className="absolute bottom-0 left-0 right-0 h-[2px] rounded-full bg-orange-500" />}
                </button>
              ))}
            </div>

            <div className="flex-1 overflow-y-auto p-5">
              {activeTab === "channels" ? (
                <ContactChannelsTab contactId={contact.id} />
              ) : (
                <ContactNotesTab contactId={contact.id} />
              )}
            </div>
          </>
        )}
      </div>

      {contact && showEditModal && (
        <ContactEditModal
          contact={contact}
          isSubmitting={isMutating}
          onSubmit={handleEditSubmit}
          onClose={() => setShowEditModal(false)}
        />
      )}

      {contact && showIdentifyModal && (
        <IdentifyContactModal
          contact={contact}
          isSubmitting={isMutating}
          onSubmit={handleIdentifySubmit}
          onClose={() => setShowIdentifyModal(false)}
        />
      )}

      <ConfirmModal
        isOpen={showDeleteConfirm}
        title="Xoá contact này?"
        description="Toàn bộ channel và ghi chú của contact sẽ bị xoá theo. Hành động này không thể hoàn tác."
        confirmText="Xoá contact"
        variant="danger"
        isLoading={isMutating}
        onConfirm={handleDelete}
        onClose={() => setShowDeleteConfirm(false)}
      />
    </>
  );
}
