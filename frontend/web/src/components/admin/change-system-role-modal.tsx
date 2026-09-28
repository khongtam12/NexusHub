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

const ROLE_OPTIONS: { label: string; value: SystemRole }[] = [
  { label: "SUPPORT_ADMIN", value: "SUPPORT_ADMIN" },
  { label: "SUPER_ADMIN", value: "SUPER_ADMIN" },
];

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
