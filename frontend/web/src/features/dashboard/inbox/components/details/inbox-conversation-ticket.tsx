"use client";

import { useEffect, useState } from "react";
import { Button, Form, Input, Popconfirm, Select } from "antd";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
import {
  ticketService,
  type Ticket,
  type TicketFieldDefinition,
  type TicketFieldValue,
  type TicketPriority,
  type TicketStatus,
  type TicketType,
  type UpdateTicketPayload,
} from "@/services/ticket.service";
import {
  TICKET_LIMITS,
  TICKET_PRIORITY_LABELS,
  TICKET_STATUS_LABELS,
} from "@/features/dashboard/tickets/utils/ticket-labels";
import { CreateTicketModal } from "@/features/dashboard/tickets/components/create-ticket-modal";
import { cleanFieldValues, TicketFieldInput } from "@/features/dashboard/tickets/components/ticket-field-input";
import {
  dispatchTicketDeleted,
  dispatchTicketUpdated,
  TICKET_UPDATED_EVENT,
  type TicketUpdatedDetail,
} from "@/features/dashboard/tickets/events";

const STATUS_OPTIONS = (Object.keys(TICKET_STATUS_LABELS) as TicketStatus[]).map((value) => ({
  value,
  label: TICKET_STATUS_LABELS[value],
}));
const PRIORITY_OPTIONS = (["LOW", "NORMAL", "HIGH", "URGENT"] as TicketPriority[]).map((value) => ({
  value,
  label: TICKET_PRIORITY_LABELS[value],
}));

function showError(err: unknown, fallback: string) {
  if (err instanceof ApiError && err.status === 403) return;
  toast.error(err instanceof ApiError && err.message ? err.message : fallback);
}

function formatValue(field: TicketFieldDefinition, value: TicketFieldValue | undefined): string {
  if (value === undefined || value === null || value === "") return "—";
  if (field.type === "BOOLEAN") return value ? "Yes" : "No";
  if (field.type === "DATE" && typeof value === "string") {
    const [y, m, d] = value.split("-");
    return d && m && y ? `${d}/${m}/${y}` : value;
  }
  if (field.type === "NUMBER" && typeof value === "number") return value.toLocaleString("en-US");
  return String(value);
}

interface InboxConversationTicketProps {
  conversationId: string;
  suggestedTitle?: string | null;
}

export function InboxConversationTicket({ conversationId, suggestedTitle }: InboxConversationTicketProps) {
  const { can } = usePermissions();
  const canEdit = can(PERMISSIONS.inbox.replyConversations);
  const canChangeType = can(PERMISSIONS.inbox.changeTicketType);
  const canDelete = can(PERMISSIONS.inbox.deleteTickets);

  const [ticket, setTicket] = useState<Ticket | null>(null);
  const [types, setTypes] = useState<TicketType[]>([]);
  const [loading, setLoading] = useState(true);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState(false);
  const [savingKey, setSavingKey] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    Promise.all([ticketService.getConversationTicket(conversationId), ticketService.listTypes().catch(() => [])])
      .then(([current, list]) => {
        if (cancelled) return;
        setTicket(current);
        setTypes(list);
      })
      .catch((err) => console.error("Failed to load conversation ticket", err))
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    const handler = (event: Event) => {
      const detail = (event as CustomEvent<TicketUpdatedDetail>).detail;
      if (detail?.conversationId === conversationId) setTicket(detail.ticket);
    };
    window.addEventListener(TICKET_UPDATED_EVENT, handler);
    return () => {
      cancelled = true;
      window.removeEventListener(TICKET_UPDATED_EVENT, handler);
    };
  }, [conversationId]);

  const ticketType = ticket ? types.find((type) => type.id === ticket.typeId) : undefined;

  const applyUpdate = async (key: string, run: () => Promise<Ticket>, fallback: string) => {
    try {
      setSavingKey(key);
      const updated = await run();
      setTicket(updated);
      dispatchTicketUpdated(updated);
      return true;
    } catch (err) {
      showError(err, fallback);
      return false;
    } finally {
      setSavingKey(null);
    }
  };

  const remove = async () => {
    if (!ticket) return;
    try {
      setSavingKey("delete");
      await ticketService.deleteTicket(ticket.id);
      setTicket(null);
      setEditing(false);
      dispatchTicketDeleted(ticket.conversationId || conversationId);
      toast.success(`Deleted ticket #${ticket.number}`);
    } catch (err) {
      showError(err, "Failed to delete ticket");
    } finally {
      setSavingKey(null);
    }
  };

  const update = (key: string, payload: UpdateTicketPayload) =>
    ticket ? applyUpdate(key, () => ticketService.updateTicket(ticket.id, payload), "Failed to update ticket") : Promise.resolve(false);

  if (loading) return <div className="text-[11px] text-slate-500">Loading ticket...</div>;

  if (!ticket) {
    return (
      <div className="shrink-0">
        <CrmAntdProvider>
          <div className="text-[11px]">
            {canEdit ? (
              <button
                type="button"
                onClick={() => setCreating(true)}
                className="w-full flex items-center justify-center gap-1.5 rounded-md border border-white/[0.08] bg-white/[0.03] hover:bg-white/[0.07] hover:border-white/15 px-2.5 py-1.5 text-[11px] font-medium text-slate-200 transition cursor-pointer"
              >
                <span>+</span>
                <span>Convert to ticket</span>
              </button>
            ) : (
              <span className="text-slate-500">Not a ticket</span>
            )}
            <CreateTicketModal
              open={creating}
              conversationId={conversationId}
              suggestedTitle={suggestedTitle}
              onClose={() => setCreating(false)}
              onCreated={(created) => {
                setTicket(created);
                setCreating(false);
              }}
            />
          </div>
        </CrmAntdProvider>
      </div>
    );
  }

  const missing = ticketType
    ? ticketType.fields.filter((field) => ticket.missingRequiredFields.includes(field.key))
    : [];

  return (
    <div className="shrink-0">
      <CrmAntdProvider>
        <div className="space-y-2.5 text-[11px]" data-ticket-id={ticket.id}>
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <div className="text-slate-400">
                {ticket.typeIcon || "🎟️"} {ticket.typeName ?? "Ticket"} <span className="text-slate-500">#{ticket.number}</span>
              </div>
              <div className="break-words font-semibold text-slate-100 mt-0.5">{ticket.title}</div>
            </div>
            {ticket.source === "FIN_AI" && (
              <span
                className="shrink-0 whitespace-nowrap rounded-md border border-indigo-400/30 bg-indigo-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-indigo-300"
                title="Created by Fin AI after customer confirmation"
              >
                Fin AI
              </span>
            )}
            {ticket.source === "EMAIL_AUTO" && (
              <span
                className="shrink-0 whitespace-nowrap rounded-md border border-white/10 bg-white/[0.04] px-1.5 py-0.5 text-[10px] font-medium text-slate-300"
                title="Automatically created from email"
              >
                Email
              </span>
            )}
          </div>

          {missing.length > 0 && (
            <div className="rounded-lg border border-amber-500/30 bg-amber-500/10 px-2.5 py-1.5 text-amber-200">
              Missing required fields: {missing.map((field) => field.label).join(", ")}
              {canEdit && !editing && (
                <button type="button" className="ml-1.5 underline font-medium cursor-pointer" onClick={() => setEditing(true)}>
                  Fill in
                </button>
              )}
            </div>
          )}

          <div className="grid grid-cols-[68px_1fr] items-center gap-x-2 gap-y-2">
            <span className="text-slate-400">Status</span>
            <Select
              size="small"
              value={ticket.status}
              options={STATUS_OPTIONS}
              disabled={!canEdit}
              loading={savingKey === "status"}
              onChange={(status: TicketStatus) => update("status", { status })}
              aria-label="Ticket status"
            />
            <span className="text-slate-400">Priority</span>
            <Select
              size="small"
              value={ticket.priority}
              options={PRIORITY_OPTIONS}
              disabled={!canEdit}
              loading={savingKey === "priority"}
              onChange={(priority: TicketPriority) => update("priority", { priority })}
              aria-label="Ticket priority"
            />
            <span className="text-slate-400">Type</span>
            <Select
              size="small"
              value={ticket.typeId}
              disabled={!canChangeType}
              loading={savingKey === "type"}
              options={types
                .filter((type) => type.active || type.id === ticket.typeId)
                .map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
              onChange={(typeId: string) =>
                applyUpdate("type", () => ticketService.changeTicketType(ticket.id, typeId), "Failed to change ticket type")
              }
              aria-label="Ticket type"
              title={canChangeType ? undefined : "You don't have permission to change ticket type"}
            />
          </div>

          {editing ? (
            <TicketDetailsForm
              ticket={ticket}
              fields={ticketType?.fields ?? []}
              saving={savingKey === "details"}
              onCancel={() => setEditing(false)}
              onSave={async (payload) => {
                if (await update("details", payload)) setEditing(false);
              }}
            />
          ) : (
            <div className="space-y-2 pt-1 border-t border-white/[0.05]">
              {ticket.description && (
                <div className="space-y-0.5">
                  <div className="text-[10px] text-slate-400">Description</div>
                  <p className="whitespace-pre-wrap break-words text-slate-200 leading-relaxed">
                    {ticket.description}
                  </p>
                </div>
              )}
              {(ticketType?.fields ?? []).map((field) => (
                <div key={field.key} className="flex justify-between gap-2">
                  <span className="text-slate-400">
                    {field.label}
                    {field.required && <span className="text-rose-400"> *</span>}
                  </span>
                  <span className="break-words text-right text-slate-200">{formatValue(field, ticket.fieldValues[field.key])}</span>
                </div>
              ))}
              {canEdit && (
                <Button size="small" type="link" className="px-0" onClick={() => setEditing(true)}>
                  Edit ticket details
                </Button>
              )}
            </div>
          )}

          {canDelete && !editing && (
            <div className="border-t border-white/[0.06] pt-2">
              <Popconfirm
                title={`Delete ticket #${ticket.number}?`}
                description="The conversation will remain intact. Deleted tickets cannot be restored."
                okText="Delete"
                cancelText="Cancel"
                okButtonProps={{ danger: true }}
                onConfirm={remove}
              >
                <Button size="small" type="link" danger className="px-0" loading={savingKey === "delete"}>
                  Delete ticket
                </Button>
              </Popconfirm>
            </div>
          )}
        </div>
      </CrmAntdProvider>
    </div>
  );
}

interface DetailsFormValues {
  title: string;
  description?: string;
  fieldValues: Record<string, TicketFieldValue | null>;
}

function TicketDetailsForm({
  ticket,
  fields,
  saving,
  onCancel,
  onSave,
}: {
  ticket: Ticket;
  fields: TicketFieldDefinition[];
  saving: boolean;
  onCancel: () => void;
  onSave: (payload: UpdateTicketPayload) => void;
}) {
  const [form] = Form.useForm<DetailsFormValues>();
  return (
    <Form
      form={form}
      layout="vertical"
      size="small"
      requiredMark={false}
      initialValues={{ title: ticket.title, description: ticket.description ?? "", fieldValues: ticket.fieldValues }}
      onFinish={(values) =>
        onSave({
          title: values.title.trim(),
          description: values.description?.trim() ?? "",
          fieldValues: cleanFieldValues(values.fieldValues ?? {}),
        })
      }
      className="ticket-details-form"
    >
      <Form.Item
        name="title"
        label="Title"
        className="mb-2"
        rules={[
          { required: true, whitespace: true, message: "Enter a title" },
          { max: TICKET_LIMITS.title, message: `Max ${TICKET_LIMITS.title} characters` },
        ]}
      >
        <Input maxLength={TICKET_LIMITS.title} />
      </Form.Item>
      <Form.Item name="description" label="Description" className="mb-2">
        <Input.TextArea rows={3} maxLength={TICKET_LIMITS.description} />
      </Form.Item>
      {fields.map((field) => (
        <Form.Item
          key={field.key}
          name={["fieldValues", field.key]}
          label={field.label}
          className="mb-2"
          rules={field.required ? [{ required: true, message: `Enter ${field.label}` }] : undefined}
        >
          <TicketFieldInput field={field} size="small" />
        </Form.Item>
      ))}
      <div className="flex justify-end gap-1.5">
        <Button size="small" onClick={onCancel}>
          Cancel
        </Button>
        <Button size="small" type="primary" htmlType="submit" loading={saving}>
          Save
        </Button>
      </div>
    </Form>
  );
}
