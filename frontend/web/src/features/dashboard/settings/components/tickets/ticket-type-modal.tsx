"use client";

import { useState } from "react";
import { Alert, Form, Input, Modal, Switch } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  ticketService,
  type TicketFieldDefinition,
  type TicketType,
  type TicketTypePayload,
} from "@/services/ticket.service";
import {
  DEFAULT_TICKET_ICON,
  TICKET_ICON_PRESETS,
  TICKET_LIMITS,
} from "@/features/dashboard/tickets/utils/ticket-labels";
import { TicketFieldsEditor } from "./ticket-fields-editor";

interface TicketTypeModalProps {
  open: boolean;
  ticketType: TicketType | null;
  onClose: () => void;
  onSaved: (type: TicketType) => void;
}

export function TicketTypeModal(props: TicketTypeModalProps) {
  if (!props.open) return null;
  return <TicketTypeDialog key={props.ticketType?.id ?? "new"} {...props} />;
}

interface FormValues {
  name: string;
  icon: string;
  description: string;
  active: boolean;
  fields: TicketFieldDefinition[];
}

function toPayload(values: FormValues): TicketTypePayload {
  return {
    name: values.name.trim(),
    icon: values.icon?.trim() || null,
    description: values.description?.trim() || null,
    active: values.active,
    fields: (values.fields ?? []).map((field) => ({
      key: field.key ?? "",
      label: field.label.trim(),
      type: field.type,
      required: Boolean(field.required),
      options: field.type === "SELECT" ? Array.from(new Set((field.options ?? []).map((o) => o.trim()).filter(Boolean))) : [],
    })),
  };
}

function TicketTypeDialog({ ticketType, onClose, onSaved }: TicketTypeModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const icon = Form.useWatch("icon", form);

  const handleSubmit = async (values: FormValues) => {
    try {
      setSubmitting(true);
      const payload = toPayload(values);
      const saved = ticketType
        ? await ticketService.updateType(ticketType.id, payload)
        : await ticketService.createType(payload);
      toast.success(ticketType ? "Ticket type updated" : "Ticket type created");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to save ticket type");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title={ticketType ? "Edit ticket type" : "New ticket type"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={ticketType ? "Save" : "Create"}
      cancelText="Cancel"
      confirmLoading={submitting}
      okButtonProps={{ className: "!bg-indigo-600 hover:!bg-indigo-500 !border-none !text-white" }}
      width={720}
      mask={{ closable: false }}
    >
      <Form
        form={form}
        layout="vertical"
        requiredMark={false}
        className="pt-2"
        onFinish={handleSubmit}
        initialValues={{
          name: ticketType?.name ?? "",
          icon: ticketType ? ticketType.icon ?? "" : DEFAULT_TICKET_ICON,
          description: ticketType?.description ?? "",
          active: ticketType?.active ?? true,
          fields: ticketType?.fields ?? [],
        }}
      >
        <div className="flex gap-3">
          <Form.Item
            name="icon"
            label="Icon"
            className="w-[110px]"
            rules={[{ max: TICKET_LIMITS.typeIcon, message: "Icon is too long" }]}
          >
            <Input maxLength={TICKET_LIMITS.typeIcon} className="text-center" aria-label="Icon" />
          </Form.Item>
          <Form.Item
            name="name"
            label="Name"
            className="flex-1"
            rules={[
              { required: true, whitespace: true, message: "Enter a ticket type name" },
              { max: TICKET_LIMITS.typeName, message: `Maximum ${TICKET_LIMITS.typeName} characters` },
            ]}
          >
            <Input placeholder="e.g. Refund request" maxLength={TICKET_LIMITS.typeName} showCount />
          </Form.Item>
        </div>

        <div className="-mt-3 mb-4 flex flex-wrap gap-1" role="group" aria-label="Preset icons">
          {TICKET_ICON_PRESETS.map((preset) => (
            <button
              key={preset}
              type="button"
              onClick={() => form.setFieldValue("icon", preset)}
              className={`h-8 w-8 rounded-md text-base hover:bg-slate-700 cursor-pointer ${icon === preset ? "bg-slate-700 ring-1 ring-indigo-500" : ""}`}
              aria-label={`Select icon ${preset}`}
            >
              {preset}
            </button>
          ))}
        </div>

        <Form.Item
          name="description"
          label="Description"
          rules={[{ max: TICKET_LIMITS.typeDescription, message: `Maximum ${TICKET_LIMITS.typeDescription} characters` }]}
        >
          <Input.TextArea
            rows={2}
            maxLength={TICKET_LIMITS.typeDescription}
            showCount
            placeholder="When should agents use this ticket type?"
          />
        </Form.Item>

        <Form.Item label="Custom fields" extra="Agents fill these when creating a ticket; required fields must be completed.">
          <TicketFieldsEditor />
        </Form.Item>

        <Form.Item
          name="active"
          label="Active"
          valuePropName="checked"
          extra="Inactive types cannot be selected for new tickets; existing tickets keep their type."
        >
          <Switch />
        </Form.Item>

        {ticketType && ticketType.fields.length > 0 && (
          <Alert
            type="info"
            showIcon
            message="Removing a field does not delete values saved on existing tickets; they are simply hidden."
          />
        )}
      </Form>
    </Modal>
  );
}
