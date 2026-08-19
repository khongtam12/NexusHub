"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Drawer, Popconfirm, Tabs } from "antd";
import { DeleteOutlined, EditOutlined } from "@ant-design/icons";
import {
  contactService,
  type ContactResponse,
  type IdentifyContactRequest,
  type UpdateContactRequest,
} from "@/services/contact.service";
import { toast } from "@/components/ui/toast";
import { ContactAvatar } from "./contact-avatar";
import { ContactStatusBadge } from "./contact-status-badge";
import { ContactTypeBadge } from "./contact-type-badge";
import { ContactEditModal } from "./contact-edit-modal";
import { IdentifyContactModal } from "./identify-contact-modal";
import { ContactChannelsTab } from "./contact-channels-tab";
import { ContactNotesTab } from "./contact-notes-tab";
import { ContactAttributesTab } from "./contact-attributes-tab";
import { ContactTagsTab } from "./contact-tags-tab";
import { ContactCompanyPicker } from "./contact-company-picker";

interface ContactDetailPanelProps {
  contactId: string;
  onClose: () => void;
  onChanged: () => void;
  onSwitchContact: (id: string) => void;
}

export function ContactDetailPanel({ contactId, onClose, onChanged, onSwitchContact }: ContactDetailPanelProps) {
  const [contact, setContact] = useState<ContactResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  const [showEditModal, setShowEditModal] = useState(false);
  const [showIdentifyModal, setShowIdentifyModal] = useState(false);
  const [isMutating, setIsMutating] = useState(false);
  const [isLinkingCompany, setIsLinkingCompany] = useState(false);

  const loadContact = useCallback(() => {
    setIsLoading(true);
    return contactService
      .getContactById(contactId)
      .then(setContact)
      .catch((err) => {
        console.error("Failed to load contact", err);
        toast.error("Không tải được thông tin contact");
      })
      .finally(() => setIsLoading(false));
  }, [contactId]);

  useEffect(() => {
    loadContact();
  }, [loadContact]);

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
      onChanged();
      onClose();
    } catch (err) {
      console.error("Failed to delete contact", err);
      toast.error("Không xoá được contact");
    } finally {
      setIsMutating(false);
    }
  };

  const handleLinkCompany = async (companyId: string | null) => {
    try {
      setIsLinkingCompany(true);
      const updated = await contactService.linkCompany(contactId, companyId);
      setContact(updated);
      toast.success(companyId ? "Đã gán company" : "Đã gỡ company");
      onChanged();
    } catch (err) {
      console.error("Failed to link company", err);
      toast.error("Không cập nhật được company");
    } finally {
      setIsLinkingCompany(false);
    }
  };

  return (
    <>
      <Drawer
        open
        onClose={onClose}
        size={440}
        styles={{ body: { padding: 0 }, header: { background: "#0e0f15" } }}
        title={
          isLoading || !contact ? null : (
            <div className="flex items-center gap-3">
              <ContactAvatar id={contact.id} name={contact.name} avatarUrl={contact.avatarUrl} size={40} />
              <div className="min-w-0">
                <div className="text-base font-bold text-white">{contact.name || "Unnamed contact"}</div>
                <div className="mt-1 flex items-center gap-1.5">
                  <ContactTypeBadge type={contact.type} />
                  <ContactStatusBadge status={contact.status} />
                </div>
              </div>
            </div>
          )
        }
      >
        {isLoading || !contact ? (
          <div className="flex h-full items-center justify-center text-sm text-slate-500">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Đang tải...</span>
            </div>
          </div>
        ) : (
          <div className="flex h-full flex-col">
            <div className="flex items-center gap-2 border-b border-white/5 px-5 py-3">
              <Button icon={<EditOutlined />} onClick={() => setShowEditModal(true)}>
                Edit
              </Button>
              {contact.type === "GUEST" && <Button onClick={() => setShowIdentifyModal(true)}>Identify</Button>}
              <Popconfirm
                title="Xoá contact này?"
                description="Toàn bộ channel và ghi chú của contact sẽ bị xoá theo. Hành động này không thể hoàn tác."
                onConfirm={handleDelete}
                okText="Xoá"
                cancelText="Huỷ"
                okButtonProps={{ danger: true }}
              >
                <Button danger icon={<DeleteOutlined />} className="ml-auto">
                  Delete
                </Button>
              </Popconfirm>
            </div>

            <div className="space-y-3 border-b border-white/5 p-5 text-sm">
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Email</span>
                <span className="text-slate-200">{contact.email || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Phone</span>
                <span className="text-slate-200">{contact.phone || "-"}</span>
              </div>
              <div className="flex items-center justify-between gap-3">
                <span className="shrink-0 text-slate-500">Company</span>
                <div className="w-[220px]">
                  <ContactCompanyPicker
                    value={contact.companyId ? { id: contact.companyId, name: contact.companyName || "" } : null}
                    onChange={handleLinkCompany}
                    disabled={isLinkingCompany}
                  />
                </div>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Last activity</span>
                <span className="text-slate-200">
                  {contact.lastActivityAt ? new Date(contact.lastActivityAt).toLocaleString("vi-VN") : "—"}
                </span>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto px-5 py-4">
              <Tabs
                defaultActiveKey="attributes"
                items={[
                  {
                    key: "attributes",
                    label: "Attributes",
                    children: (
                      <ContactAttributesTab
                        contactId={contact.id}
                        values={contact.customAttributes || {}}
                        onSaved={loadContact}
                      />
                    ),
                  },
                  {
                    key: "tags",
                    label: "Tags",
                    children: (
                      <ContactTagsTab contactId={contact.id} onChanged={loadContact} />
                    ),
                  },
                  { key: "channels", label: "Channels", children: <ContactChannelsTab contactId={contact.id} /> },
                  { key: "notes", label: "Notes", children: <ContactNotesTab contactId={contact.id} /> },
                ]}
              />
            </div>
          </div>
        )}
      </Drawer>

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
    </>
  );
}
