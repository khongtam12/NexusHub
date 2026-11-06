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
  /** Có giá trị khi sửa, null khi tạo mới. */
  ticketType: TicketType | null;
  onClose: () => void;
  onSaved: (type: TicketType) => void;
}

/** Mount lại form mỗi lần mở để state luôn lấy từ loại đang sửa. */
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
      toast.success(ticketType ? "Đã cập nhật loại ticket" : "Đã tạo loại ticket");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không lưu được loại ticket");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title={ticketType ? "Sửa loại ticket" : "Tạo loại ticket"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={ticketType ? "Lưu" : "Tạo"}
      cancelText="Huỷ"
      confirmLoading={submitting}
      width={720}
      maskClosable={false}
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
            rules={[{ max: TICKET_LIMITS.typeIcon, message: "Icon quá dài" }]}
          >
            <Input maxLength={TICKET_LIMITS.typeIcon} className="text-center" aria-label="Icon" />
          </Form.Item>
          <Form.Item
            name="name"
            label="Tên"
            className="flex-1"
            rules={[
              { required: true, whitespace: true, message: "Nhập tên loại ticket" },
              { max: TICKET_LIMITS.typeName, message: `Tên tối đa ${TICKET_LIMITS.typeName} ký tự` },
            ]}
          >
            <Input placeholder="VD: Hoàn tiền" maxLength={TICKET_LIMITS.typeName} showCount />
          </Form.Item>
        </div>

        <div className="-mt-3 mb-4 flex flex-wrap gap-1" role="group" aria-label="Icon gợi ý">
          {TICKET_ICON_PRESETS.map((preset) => (
            <button
              key={preset}
              type="button"
              onClick={() => form.setFieldValue("icon", preset)}
              className={`h-8 w-8 rounded-md text-base hover:bg-slate-700 ${icon === preset ? "bg-slate-700 ring-1 ring-sky-500" : ""}`}
              aria-label={`Chọn icon ${preset}`}
            >
              {preset}
            </button>
          ))}
        </div>

        <Form.Item
          name="description"
          label="Mô tả"
          rules={[{ max: TICKET_LIMITS.typeDescription, message: `Mô tả tối đa ${TICKET_LIMITS.typeDescription} ký tự` }]}
        >
          <Input.TextArea
            rows={2}
            maxLength={TICKET_LIMITS.typeDescription}
            showCount
            placeholder="Khi nào dùng loại ticket này"
          />
        </Form.Item>

        <Form.Item label="Trường tuỳ chỉnh" extra="Agent điền khi tạo ticket; trường bắt buộc phải điền mới tạo được ticket.">
          <TicketFieldsEditor />
        </Form.Item>

        <Form.Item
          name="active"
          label="Bật"
          valuePropName="checked"
          extra="Loại bị tắt không chọn được khi tạo ticket mới; ticket cũ vẫn giữ loại này."
        >
          <Switch />
        </Form.Item>

        {ticketType && ticketType.fields.length > 0 && (
          <Alert
            type="info"
            showIcon
            message="Xoá trường không làm mất giá trị đã nhập ở ticket cũ; giá trị chỉ không còn hiển thị."
          />
        )}
      </Form>
    </Modal>
  );
}
