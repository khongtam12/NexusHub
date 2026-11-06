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
  /** Tiêu đề gợi ý: tiêu đề email hoặc tin nhắn gần nhất. */
  suggestedTitle?: string | null;
  onClose: () => void;
  onCreated: (ticket: Ticket) => void;
}

/** Mount lại form mỗi lần mở để giá trị mặc định luôn theo hội thoại hiện tại. */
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
        if (!cancelled) toast.error("Không tải được danh sách loại ticket");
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
      toast.success(`Đã tạo ticket #${ticket.number}`);
      dispatchTicketUpdated(ticket);
      onCreated(ticket);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không tạo được ticket");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const noTypes = !loadingTypes && types.length === 0;

  return (
    <Modal
      title="Chuyển thành ticket"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText="Tạo ticket"
      cancelText="Huỷ"
      okButtonProps={{ disabled: noTypes }}
      confirmLoading={submitting}
      width={560}
      maskClosable={false}
    >
      {noTypes ? (
        <Alert
          type="warning"
          showIcon
          message="Chưa có loại ticket nào đang bật."
          description={
            <span>
              Người quản trị cần tạo loại ticket ở{" "}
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
              label="Loại ticket"
              className="flex-1"
              rules={[{ required: true, message: "Chọn loại ticket" }]}
            >
              <Select
                loading={loadingTypes}
                placeholder="Chọn loại"
                options={types.map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
              />
            </Form.Item>
            <Form.Item name="priority" label="Mức ưu tiên" className="w-[150px]">
              <Select options={PRIORITY_OPTIONS} />
            </Form.Item>
          </div>
          {selectedType?.description && <p className="-mt-3 mb-3 text-xs text-slate-400">{selectedType.description}</p>}

          <Form.Item
            name="title"
            label="Tiêu đề"
            rules={[
              { required: true, whitespace: true, message: "Nhập tiêu đề" },
              { max: TICKET_LIMITS.title, message: `Tiêu đề tối đa ${TICKET_LIMITS.title} ký tự` },
            ]}
          >
            <Input maxLength={TICKET_LIMITS.title} showCount />
          </Form.Item>

          <Form.Item
            name="description"
            label="Mô tả"
            rules={[{ max: TICKET_LIMITS.description, message: `Mô tả tối đa ${TICKET_LIMITS.description} ký tự` }]}
          >
            <Input.TextArea rows={3} maxLength={TICKET_LIMITS.description} placeholder="Tóm tắt yêu cầu của khách" />
          </Form.Item>

          {selectedType?.fields.map((field) => (
            <Form.Item
              key={`${selectedType.id}-${field.key}`}
              name={["fieldValues", field.key]}
              label={field.label}
              rules={field.required ? [{ required: true, message: `Nhập ${field.label}` }] : undefined}
            >
              <TicketFieldInput field={field} />
            </Form.Item>
          ))}
        </Form>
      )}
    </Modal>
  );
}
