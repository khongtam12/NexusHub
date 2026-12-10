"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Button, Drawer, Popconfirm, Tabs } from "antd";
import { ArrowLeftOutlined, DeleteOutlined, EditOutlined } from "@ant-design/icons";
import {
  contactService,
  type ContactResponse,
  type IdentifyContactRequest,
  type UpdateContactRequest,
} from "@/services/contact.service";
import { toast } from "@/components/ui/toast";
import { Avatar } from "@/components/ui/avatar";
import { useWorkspaceSettings } from "@/hooks/use-workspace-settings";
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
  const timezone = useWorkspaceTimezone();
  const { enableCompanies } = useWorkspaceSettings();
  const router = useRouter();
  const searchParams = useSearchParams();
  const conversationId = searchParams.get("conversationId");
  const fromInbox = searchParams.get("from") === "inbox" || Boolean(conversationId);

  const handleBackToInbox = useCallback(() => {
    if (conversationId) {
      router.push(`/dashboard/inbox?conversationId=${conversationId}`);
    } else {
      router.push("/dashboard/inbox");
    }
  }, [conversationId, router]);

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
        toast.error("Failed to load contact");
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
      toast.success("Contact updated");
      onChanged();
    } catch (err) {
      console.error("Failed to update contact", err);
      toast.error("Failed to update contact");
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
        toast.warning("This contact was merged into another contact due to a duplicate email");
        onSwitchContact(result.id);
      } else {
        setContact(result);
        toast.success("Contact identified");
      }
    } catch (err) {
      console.error("Failed to identify contact", err);
      toast.error("Failed to identify contact");
    } finally {
      setIsMutating(false);
    }
  };

  const handleDelete = async () => {
    try {
      setIsMutating(true);
      await contactService.deleteContact(contactId);
      toast.success("Contact deleted");
      onChanged();
      onClose();
    } catch (err) {
      console.error("Failed to delete contact", err);
      toast.error("Failed to delete contact");
    } finally {
      setIsMutating(false);
    }
  };

  const handleLinkCompany = async (companyId: string | null) => {
    try {
      setIsLinkingCompany(true);
      const updated = await contactService.linkCompany(contactId, companyId);
      setContact(updated);
      toast.success(companyId ? "Company linked" : "Company unlinked");
      onChanged();
    } catch (err) {
      console.error("Failed to link company", err);
      toast.error("Failed to update company");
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
          isLoading || !contact ? null : (() => {
            const displayName =
              contact.name?.trim() || contact.email?.trim() || contact.phone?.trim() || "Unnamed contact";
            return (
              <div className="flex items-center gap-3 min-w-0 max-w-[340px]">
                <Avatar seed={contact.id} name={displayName} src={contact.avatarUrl} size={40} className="shrink-0" />
                <div className="min-w-0 flex-1">
                  <div className="text-base font-bold text-white truncate" title={displayName}>
                    {displayName}
                  </div>
                  {contact.email && displayName !== contact.email.trim() && (
                    <div className="text-xs text-slate-400 truncate" title={contact.email}>
                      &lt;{contact.email}&gt;
                    </div>
                  )}
                  <div className="mt-1 flex items-center gap-1.5 flex-wrap">
                    <ContactTypeBadge type={contact.type} />
                    <ContactStatusBadge status={contact.status} />
                  </div>
                </div>
              </div>
            );
          })()
        }
      >
        {isLoading || !contact ? (
          <div className="flex h-full items-center justify-center text-sm text-slate-500">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Loading...</span>
            </div>
          </div>
        ) : (
          <div className="flex h-full flex-col">
            <div className="flex items-center gap-2 border-b border-white/5 px-5 py-3">
              {fromInbox && (
                <Button
                  icon={<ArrowLeftOutlined />}
                  onClick={handleBackToInbox}
                  className="bg-sky-500/10 border-sky-500/30 text-sky-400 hover:text-sky-300 hover:border-sky-400 font-medium"
                >
                  Back to Inbox
                </Button>
              )}
              <Button icon={<EditOutlined />} onClick={() => setShowEditModal(true)}>
                Edit
              </Button>
              {contact.type === "GUEST" && <Button onClick={() => setShowIdentifyModal(true)}>Identify</Button>}
              <Popconfirm
                title="Delete this contact?"
                description="All channels and notes for this contact will be deleted as well. This action cannot be undone."
                onConfirm={handleDelete}
                okText="Delete"
                cancelText="Cancel"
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
              {enableCompanies && (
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
              )}
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Last activity</span>
                <span className="text-slate-200">
                  {formatWorkspaceTimestamp(contact.lastActivityAt, timezone)}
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
