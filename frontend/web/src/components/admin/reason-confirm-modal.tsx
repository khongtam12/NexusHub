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
      .catch(() => {
      });
  };

  return (
    <Modal
      open={open}
      title={title}
      onCancel={onCancel}
      onOk={handleOk}
      confirmLoading={loading}
      okText={confirmText}
      okButtonProps={{ danger }}
      cancelText="Huỷ"
      destroyOnHidden
      afterClose={() => form.resetFields()}
    >
      {description && <p className="mb-4 text-sm text-gray-500">{description}</p>}
      <Form form={form} layout="vertical">
        <Form.Item
          name="reason"
          label="Lý do"
          rules={[{ required: true, whitespace: true, message: "Nhập lý do thực hiện thao tác này" }]}
        >
          <Input.TextArea rows={3} placeholder="Ghi lại lý do — sẽ được lưu vào nhật ký quản trị" />
        </Form.Item>
      </Form>
    </Modal>
  );
}
