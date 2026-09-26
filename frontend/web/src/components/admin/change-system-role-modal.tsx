"use client";

import { Form, Input, Modal, Select } from "antd";
import type { SystemRole } from "@/services/admin.service";

interface ChangeSystemRoleFormValues {
  systemRole: SystemRole;
  reason: string;
}

interface ChangeSystemRoleModalProps {
  open: boolean;
  currentRole: SystemRole;
  loading: boolean;
  onCancel: () => void;
  onConfirm: (values: ChangeSystemRoleFormValues) => void;
}

// Chỉ hai vai trò admin — backend từ chối mọi giá trị khác (ADMIN_ROLE_NOT_ADMIN), và đường
// USER -> admin / admin -> USER không tồn tại theo mô hình đã chốt (xem A1,
// docs/admin-security-findings.md).
const ROLE_OPTIONS: { label: string; value: SystemRole }[] = [
  { label: "SUPPORT_ADMIN", value: "SUPPORT_ADMIN" },
  { label: "SUPER_ADMIN", value: "SUPER_ADMIN" },
];

/**
 * Modal đổi vai trò hệ thống (F3). Nơi gọi (admin-user-detail-page) đã disable nút mở modal
 * này khi target đang là USER — trường hợp còn lại (hạ cấp SUPER_ADMIN cuối cùng...) vẫn
 * không tự đoán ở đây, để backend quyết định (docs/admin-frontend-plan.md, mục 5.1). Lỗi trả
 * về hiển thị nguyên văn ở nơi gọi.
 */
export function ChangeSystemRoleModal({
  open,
  currentRole,
  loading,
  onCancel,
  onConfirm,
}: ChangeSystemRoleModalProps) {
  const [form] = Form.useForm<ChangeSystemRoleFormValues>();

  const handleOk = () => {
    form
      .validateFields()
      .then((values) => onConfirm({ systemRole: values.systemRole, reason: values.reason.trim() }))
      .catch(() => {});
  };

  return (
    <Modal
      open={open}
      title="Đổi vai trò hệ thống"
      onCancel={onCancel}
      onOk={handleOk}
      confirmLoading={loading}
      okText="Đổi vai trò"
      cancelText="Huỷ"
      destroyOnHidden
      afterClose={() => form.resetFields()}
    >
      <Form form={form} layout="vertical" initialValues={{ systemRole: currentRole }}>
        <Form.Item
          name="systemRole"
          label="Vai trò mới"
          rules={[{ required: true, message: "Chọn vai trò mới" }]}
        >
          <Select options={ROLE_OPTIONS} />
        </Form.Item>
        <Form.Item
          name="reason"
          label="Lý do"
          rules={[{ required: true, whitespace: true, message: "Nhập lý do đổi vai trò" }]}
        >
          <Input.TextArea rows={3} placeholder="Ghi lại lý do — sẽ được lưu vào nhật ký quản trị" />
        </Form.Item>
      </Form>
    </Modal>
  );
}
