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
  { label: "Hỗ trợ vận hành (SUPPORT_ADMIN)", value: "SUPPORT_ADMIN" },
  { label: "Quản trị cấp cao (SUPER_ADMIN)", value: "SUPER_ADMIN" },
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
      .then((values) =>
        onConfirm({ systemRole: values.systemRole, reason: values.reason.trim() }),
      )
      .catch(() => {});
  };

  return (
    <Modal
      open={open}
      title={<span className="text-sm font-semibold text-[#F5F6F8]">Đổi vai trò hệ thống</span>}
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
            className="inline-flex h-8.5 items-center justify-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white disabled:opacity-50 cursor-pointer"
          >
            {loading ? "Đang lưu..." : "Đổi vai trò"}
          </button>
        </div>
      }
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
          label="Lý do thay đổi"
          rules={[{ required: true, whitespace: true, message: "Nhập lý do đổi vai trò" }]}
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
