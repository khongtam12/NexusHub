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
  if (field.type === "BOOLEAN") return value ? "Có" : "Không";
  if (field.type === "DATE" && typeof value === "string") {
    const [y, m, d] = value.split("-");
    return d && m && y ? `${d}/${m}/${y}` : value;
  }
  if (field.type === "NUMBER" && typeof value === "number") return value.toLocaleString("vi-VN");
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
      toast.success(`Đã xoá ticket #${ticket.number}`);
    } catch (err) {
      showError(err, "Không xoá được ticket");
    } finally {
      setSavingKey(null);
    }
  };

  const update = (key: string, payload: UpdateTicketPayload) =>
    ticket ? applyUpdate(key, () => ticketService.updateTicket(ticket.id, payload), "Không cập nhật được ticket") : Promise.resolve(false);

  if (loading) return <div className="text-[11px] text-slate-500">Đang tải ticket...</div>;

  if (!ticket) {
    return (
      <CrmAntdProvider>
        <div className="space-y-2 text-[11px]">
          <p className="text-slate-500">Hội thoại chưa là ticket. Chuyển thành ticket để theo dõi yêu cầu cần nhiều bước xử lý.</p>
          {canEdit && (
            <Button size="small" onClick={() => setCreating(true)}>
              🎟️ Chuyển thành ticket
            </Button>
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
    );
  }

  const missing = ticketType
    ? ticketType.fields.filter((field) => ticket.missingRequiredFields.includes(field.key))
    : [];

  return (
    <CrmAntdProvider>
      <div className="space-y-2.5 text-[11px]" data-ticket-id={ticket.id}>
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <div className="text-slate-400">
              {ticket.typeIcon || "🎟️"} {ticket.typeName ?? "Ticket"} <span className="text-slate-500">#{ticket.number}</span>
            </div>
            <div className="break-words font-semibold text-slate-100">{ticket.title}</div>
          </div>
          {ticket.source === "FIN_AI" && <span title="Phiếu do Fin tạo sau khi khách xác nhận">Fin AI</span>}
          {ticket.source === "EMAIL_AUTO" && (
            <span className="shrink-0 rounded border border-white/10 px-1.5 py-px text-[10px] text-slate-400" title="Tạo tự động từ email">
              Email
            </span>
          )}
        </div>

        {missing.length > 0 && (
          <div className="rounded border border-amber-500/30 bg-amber-500/10 px-2 py-1.5 text-amber-200">
            Thiếu thông tin: {missing.map((field) => field.label).join(", ")}
            {canEdit && !editing && (
              <button type="button" className="ml-1 underline" onClick={() => setEditing(true)}>
                Bổ sung
              </button>
            )}
          </div>
        )}

        <div className="grid grid-cols-[72px_1fr] items-center gap-x-2 gap-y-1.5">
          <span className="text-slate-500">Trạng thái</span>
          <Select
            size="small"
            value={ticket.status}
            options={STATUS_OPTIONS}
            disabled={!canEdit}
            loading={savingKey === "status"}
            onChange={(status: TicketStatus) => update("status", { status })}
            aria-label="Trạng thái ticket"
          />
          <span className="text-slate-500">Ưu tiên</span>
          <Select
            size="small"
            value={ticket.priority}
            options={PRIORITY_OPTIONS}
            disabled={!canEdit}
            loading={savingKey === "priority"}
            onChange={(priority: TicketPriority) => update("priority", { priority })}
            aria-label="Mức ưu tiên ticket"
          />
          <span className="text-slate-500">Loại</span>
          <Select
            size="small"
            value={ticket.typeId}
            disabled={!canChangeType}
            loading={savingKey === "type"}
            options={types
              .filter((type) => type.active || type.id === ticket.typeId)
              .map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
            onChange={(typeId: string) =>
              applyUpdate("type", () => ticketService.changeTicketType(ticket.id, typeId), "Không đổi được loại ticket")
            }
            aria-label="Loại ticket"
            title={canChangeType ? undefined : "Bạn không có quyền đổi loại ticket"}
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
          <div className="space-y-1.5">
            {ticket.description && <p className="whitespace-pre-wrap break-words text-slate-300">{ticket.description}</p>}
            {(ticketType?.fields ?? []).map((field) => (
              <div key={field.key} className="flex justify-between gap-2">
                <span className="text-slate-500">
                  {field.label}
                  {field.required && <span className="text-red-400"> *</span>}
                </span>
                <span className="break-words text-right text-slate-200">{formatValue(field, ticket.fieldValues[field.key])}</span>
              </div>
            ))}
            {canEdit && (
              <Button size="small" type="link" className="px-0" onClick={() => setEditing(true)}>
                Sửa thông tin ticket
              </Button>
            )}
          </div>
        )}

        {canDelete && !editing && (
          <div className="border-t border-white/5 pt-2">
            <Popconfirm
              title={`Xoá ticket #${ticket.number}?`}
              description="Hội thoại vẫn giữ nguyên. Ticket đã xoá không khôi phục được."
              okText="Xoá"
              cancelText="Huỷ"
              okButtonProps={{ danger: true }}
              onConfirm={remove}
            >
              <Button size="small" type="link" danger className="px-0" loading={savingKey === "delete"}>
                Xoá ticket
              </Button>
            </Popconfirm>
          </div>
        )}
      </div>
    </CrmAntdProvider>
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
        label="Tiêu đề"
        className="mb-2"
        rules={[
          { required: true, whitespace: true, message: "Nhập tiêu đề" },
          { max: TICKET_LIMITS.title, message: `Tối đa ${TICKET_LIMITS.title} ký tự` },
        ]}
      >
        <Input maxLength={TICKET_LIMITS.title} />
      </Form.Item>
      <Form.Item name="description" label="Mô tả" className="mb-2">
        <Input.TextArea rows={3} maxLength={TICKET_LIMITS.description} />
      </Form.Item>
      {fields.map((field) => (
        <Form.Item
          key={field.key}
          name={["fieldValues", field.key]}
          label={field.label}
          className="mb-2"
          rules={field.required ? [{ required: true, message: `Nhập ${field.label}` }] : undefined}
        >
          <TicketFieldInput field={field} size="small" />
        </Form.Item>
      ))}
      <div className="flex justify-end gap-1.5">
        <Button size="small" onClick={onCancel}>
          Huỷ
        </Button>
        <Button size="small" type="primary" htmlType="submit" loading={saving}>
          Lưu
        </Button>
      </div>
    </Form>
  );
}
