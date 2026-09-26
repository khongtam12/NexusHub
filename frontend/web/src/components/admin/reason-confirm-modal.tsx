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

/**
 * Modal xác nhận dùng chung cho các thao tác chỉ cần một lý do — khoá/mở khoá, buộc đăng
 * xuất (F3, docs/admin-frontend-plan.md). Đổi vai trò hệ thống KHÔNG dùng cái này vì cần
 * thêm trường chọn vai trò mới, xem change-system-role-modal.tsx.
 *
 * `reason` là @NotBlank ở backend (ba DTO ghi đều vậy) — validate bắt buộc ở đây không phải
 * tiện ích, nếu lọt qua thì backend trả về "Invalid key" không giải thích được gì cho người
 * dùng (docs/admin-frontend-plan.md, ghi chú mục 4).
 */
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
        // Lỗi validate — antd tự hiển thị dưới field, không cần xử lý thêm.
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
