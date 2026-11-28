"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Alert, Form, Input, Modal, Select } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  ticketService,
  type Ticket,
  type TicketFieldValue,
  type TicketPriority,
  type TicketType,
} from "@/services/ticket.service";
import { TICKET_LIMITS, TICKET_PRIORITY_LABELS } from "../utils/ticket-labels";
import { cleanFieldValues, TicketFieldInput } from "./ticket-field-input";
import { dispatchTicketUpdated } from "../events";

const PRIORITY_OPTIONS = (["LOW", "NORMAL", "HIGH", "URGENT"] as TicketPriority[]).map((value) => ({
  value,
  label: TICKET_PRIORITY_LABELS[value],
}));

interface CreateTicketModalProps {
  open: boolean;
  conversationId: string;
  suggestedTitle?: string | null;
  onClose: () => void;
  onCreated: (ticket: Ticket) => void;
}

export function CreateTicketModal(props: CreateTicketModalProps) {
  if (!props.open) return null;
  return <CreateTicketDialog key={props.conversationId} {...props} />;
}

interface FormValues {
  typeId: string;
  title: string;
  description?: string;
  priority: TicketPriority;
  fieldValues?: Record<string, TicketFieldValue | null>;
}

function CreateTicketDialog({ conversationId, suggestedTitle, onClose, onCreated }: CreateTicketModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [types, setTypes] = useState<TicketType[]>([]);
  const [loadingTypes, setLoadingTypes] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const typeId = Form.useWatch("typeId", form);
  const selectedType = types.find((type) => type.id === typeId);

  useEffect(() => {
    let cancelled = false;
    ticketService
      .listTypes(true)
      .then((list) => {
        if (cancelled) return;
        setTypes(list);
        if (list.length === 1) form.setFieldValue("typeId", list[0].id);
      })
      .catch(() => {
        if (!cancelled) toast.error("Failed to load ticket types");
      })
      .finally(() => {
        if (!cancelled) setLoadingTypes(false);
      });
    return () => {
      cancelled = true;
    };
  }, [form]);

  const handleSubmit = async (values: FormValues) => {
    try {
      setSubmitting(true);
      const ticket = await ticketService.createTicket(conversationId, {
        typeId: values.typeId,
        title: values.title.trim(),
        description: values.description?.trim() || null,
        priority: values.priority,
        fieldValues: cleanFieldValues(values.fieldValues ?? {}),
      });
      toast.success(`Created ticket #${ticket.number}`);
      dispatchTicketUpdated(ticket);
      onCreated(ticket);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to create ticket");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const noTypes = !loadingTypes && types.length === 0;

  return (
    <Modal
      title="Convert to ticket"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText="Create ticket"
      cancelText="Cancel"
      okButtonProps={{
        disabled: noTypes,
        className: "!bg-indigo-600 hover:!bg-indigo-500 !border-none !text-white",
      }}
      confirmLoading={submitting}
      width={560}
      mask={{ closable: false }}
    >
      {noTypes ? (
        <Alert
          type="warning"
          showIcon
          message="No active ticket types available."
          description={
            <span>
              An admin needs to create a ticket type in{" "}
              <Link href="/dashboard/settings?tab=tickets" className="text-sky-400">
                Settings › Tickets
              </Link>
              .
            </span>
          }
        />
      ) : (
        <Form
          form={form}
          layout="vertical"
          requiredMark={false}
          className="pt-2"
          onFinish={handleSubmit}
          initialValues={{
            title: (suggestedTitle ?? "").trim().slice(0, TICKET_LIMITS.title),
            priority: "NORMAL",
            fieldValues: {},
          }}
        >
          <div className="flex gap-3">
            <Form.Item
              name="typeId"
              label="Ticket type"
              className="flex-1"
              rules={[{ required: true, message: "Select a ticket type" }]}
            >
              <Select
                loading={loadingTypes}
                placeholder="Select type"
                options={types.map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
              />
            </Form.Item>
            <Form.Item name="priority" label="Priority" className="w-[150px]">
              <Select options={PRIORITY_OPTIONS} />
            </Form.Item>
          </div>
          {selectedType?.description && <p className="-mt-3 mb-3 text-xs text-slate-400">{selectedType.description}</p>}

          <Form.Item
            name="title"
            label="Title"
            rules={[
              { required: true, whitespace: true, message: "Enter a title" },
              { max: TICKET_LIMITS.title, message: `Maximum ${TICKET_LIMITS.title} characters` },
            ]}
          >
            <Input maxLength={TICKET_LIMITS.title} showCount />
          </Form.Item>

          <Form.Item
            name="description"
            label="Description"
            rules={[{ max: TICKET_LIMITS.description, message: `Maximum ${TICKET_LIMITS.description} characters` }]}
          >
            <Input.TextArea rows={3} maxLength={TICKET_LIMITS.description} placeholder="Summarize the customer's request" />
          </Form.Item>

          {selectedType?.fields.map((field) => (
            <Form.Item
              key={`${selectedType.id}-${field.key}`}
              name={["fieldValues", field.key]}
              label={field.label}
              rules={
                field.required
                  ? [
                      {
                        required: true,
                        ...(field.type === "TEXT" ? { whitespace: true } : {}),
                        message: `Enter ${field.label}`,
                      },
                    ]
                  : undefined
              }
            >
              <TicketFieldInput field={field} />
            </Form.Item>
          ))}
        </Form>
      )}
    </Modal>
  );
}
