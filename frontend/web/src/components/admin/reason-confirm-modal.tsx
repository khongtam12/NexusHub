"use client";

import type { ReactNode } from "react";
import { Form, Input, Modal } from "antd";

interface ReasonFormValues {
  reason: string;
}

interface ReasonConfirmModalProps {
  open: boolean;
  title: string;
  description?: ReactNode;
  confirmText?: string;
  danger?: boolean;
  loading: boolean;
  onCancel: () => void;
  onConfirm: (reason: string) => void;
}

export function ReasonConfirmModal({
  open,
  title,
  description,
  confirmText = "Xác nhận",
  danger,
  loading,
  onCancel,
  onConfirm,
}: ReasonConfirmModalProps) {
  const [form] = Form.useForm<ReasonFormValues>();

  const handleOk = () => {
    form
      .validateFields()
      .then((values) => onConfirm(values.reason.trim()))
      .catch(() => {});
  };

  return (
    <Modal
      open={open}
      title={<span className="text-sm font-semibold text-[#F5F6F8]">{title}</span>}
      onCancel={onCancel}
      destroyOnHidden
      afterClose={() => form.resetFields()}
      footer={
        <div className="flex items-center justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onCancel}
            disabled={loading}
            className="inline-flex h-8.5 items-center justify-center rounded-lg border border-white/[0.12] bg-transparent px-4 text-xs font-medium text-[#C8CFD9] transition-colors hover:bg-white/[0.05] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
          >
            Huỷ
          </button>
          <button
            type="button"
            onClick={handleOk}
            disabled={loading}
            className={`inline-flex h-8.5 items-center justify-center rounded-lg px-4 text-xs font-semibold transition-colors disabled:opacity-50 cursor-pointer ${
              danger
                ? "border border-rose-500/40 bg-rose-500/15 text-rose-200 hover:bg-rose-500/25"
                : "bg-[#F5F6F8] text-[#0B0D12] hover:bg-white"
            }`}
          >
            {loading ? "Đang xử lý..." : confirmText}
          </button>
        </div>
      }
    >
      {description && (
        <div className="mb-4 rounded-lg border border-white/[0.07] bg-white/[0.02] p-3 text-xs leading-relaxed text-[#9BA3B2]">
          {description}
        </div>
      )}
      <Form form={form} layout="vertical">
        <Form.Item
          name="reason"
          label="Lý do thực hiện"
          rules={[{ required: true, whitespace: true, message: "Nhập lý do thực hiện thao tác này" }]}
          className="!mb-0"
        >
          <Input.TextArea
            rows={3}
            placeholder="Ghi lại lý do — sẽ được lưu vào nhật ký quản trị"
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}
