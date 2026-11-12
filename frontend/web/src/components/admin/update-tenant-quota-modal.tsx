"use client";

import { useEffect } from "react";
import { Form, Input, InputNumber, Modal, Select } from "antd";
import type { AdminTenantResponse, TenantMode, UpdateTenantQuotaRequest } from "@/services/admin-tenant.service";

interface UpdateTenantQuotaModalProps {
  open: boolean;
  tenant: AdminTenantResponse;
  loading: boolean;
  onCancel: () => void;
  onConfirm: (values: UpdateTenantQuotaRequest) => Promise<void>;
}

export function UpdateTenantQuotaModal({
  open,
  tenant,
  loading,
  onCancel,
  onConfirm,
}: UpdateTenantQuotaModalProps) {
  const [form] = Form.useForm<UpdateTenantQuotaRequest>();

  useEffect(() => {
    if (open) {
      form.setFieldsValue({
        maxAgents: tenant.maxAgents ?? undefined,
        maxChannels: tenant.maxChannels ?? undefined,
        maxKbSizeMb: tenant.maxKbSizeMb ?? undefined,
        activeMode: tenant.activeMode,
        reason: "",
      });
    }
  }, [open, tenant, form]);

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields();
      await onConfirm(values);
    } catch {
      // validation error
    }
  };

  return (
    <Modal
      open={open}
      title="Cập nhật Quota & Chế độ hoạt động"
      okText="Lưu thay đổi"
      cancelText="Hủy"
      confirmLoading={loading}
      onCancel={onCancel}
      onOk={handleSubmit}
      destroyOnClose
    >
      <Form form={form} layout="vertical" className="mt-4">
        <Form.Item
          name="activeMode"
          label="Chế độ hoạt động (Active Mode)"
          rules={[{ required: true, message: "Vui lòng chọn chế độ hoạt động" }]}
        >
          <Select<TenantMode>
            options={[
              { label: "RAG Mode (Tích hợp Vector AI Knowledge)", value: "RAG_MODE" },
              { label: "Webhook Mode (Đẩy sự kiện ra hệ thống ngoài)", value: "WEBHOOK_MODE" },
            ]}
          />
        </Form.Item>

        <div className="grid grid-cols-3 gap-3">
          <Form.Item
            name="maxAgents"
            label="Giới hạn Agent"
            rules={[{ required: true, message: "Tối thiểu 1" }]}
          >
            <InputNumber min={1} max={1000} className="w-full" placeholder="10" />
          </Form.Item>

          <Form.Item
            name="maxChannels"
            label="Giới hạn Kênh"
            rules={[{ required: true, message: "Tối thiểu 1" }]}
          >
            <InputNumber min={1} max={500} className="w-full" placeholder="5" />
          </Form.Item>

          <Form.Item
            name="maxKbSizeMb"
            label="KB tối đa (MB)"
            rules={[{ required: true, message: "Tối thiểu 1" }]}
          >
            <InputNumber min={1} max={50000} className="w-full" placeholder="500" />
          </Form.Item>
        </div>

        <Form.Item
          name="reason"
          label="Lý do điều chỉnh (bắt buộc ghi nhận kiểm toán)"
          rules={[{ required: true, message: "Vui lòng nhập lý do thay đổi quota" }]}
        >
          <Input.TextArea
            rows={3}
            placeholder="Ví dụ: Nâng cấp gói Enterprise theo hợp đồng số HD-2026-88"
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}

