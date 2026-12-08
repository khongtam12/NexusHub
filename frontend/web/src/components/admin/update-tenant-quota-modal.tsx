"use client";

import { useEffect } from "react";
import { Form, Input, Modal, Select } from "antd";
import type {
  AdminTenantResponse,
  TenantMode,
  UpdateTenantQuotaRequest,
} from "@/services/admin-tenant.service";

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
        activeMode: tenant.activeMode,
        reason: "",
      });
    }
  }, [open, tenant, form]);

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields();
      await onConfirm({
        activeMode: values.activeMode,
        reason: values.reason.trim(),
      });
    } catch {
      // validation error
    }
  };

  return (
    <Modal
      open={open}
      onCancel={onCancel}
      footer={null}
      destroyOnHidden
      width={480}
      title={null}
      styles={{
        body: { padding: 0 },
      }}
    >
      <div className="p-6">
        <div className="mb-5">
          <h3 className="text-base font-semibold text-[#F5F6F8]">Change operating mode</h3>
          <p className="mt-1 text-xs text-[#9BA3B2]">
            Change how conversations are processed for the workspace{" "}
            <span className="font-medium text-[#E5E7EB]">{tenant.name}</span>. Usage limits
            (agents, channels, KB storage) are managed centrally by the subscription plan.
          </p>
        </div>

        <Form form={form} layout="vertical" requiredMark={false}>
          <Form.Item
            name="activeMode"
            label={<span className="text-xs font-medium text-[#D1D7E0]">Operating mode</span>}
            rules={[{ required: true, message: "Choose an operating mode" }]}
          >
            <Select<TenantMode>
              options={[
                { label: "RAG AI — Answer from the vector knowledge base", value: "RAG_MODE" },
                { label: "Webhook — Push events to an external system", value: "WEBHOOK_MODE" },
              ]}
            />
          </Form.Item>

          <Form.Item
            name="reason"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Reason for change <span className="text-rose-400">*</span>
              </span>
            }
            rules={[
              {
                validator: (_, value?: string) =>
                  value && value.trim().length > 0
                    ? Promise.resolve()
                    : Promise.reject(new Error("Enter a reason for the change")),
              },
            ]}
            className="!mb-0"
          >
            <Input.TextArea
              rows={3}
              placeholder="Example: Switch to Webhook Mode to integrate a custom CRM"
            />
          </Form.Item>

          <div className="mt-6 flex items-center justify-end gap-2.5 border-t border-white/[0.08] pt-4">
            <button
              type="button"
              onClick={onCancel}
              disabled={loading}
              className="rounded-lg border border-white/[0.1] bg-transparent px-4 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={() => void handleSubmit()}
              disabled={loading}
              className="rounded-lg bg-[#F5F6F8] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50"
            >
              {loading ? "Saving..." : "Save changes"}
            </button>
          </div>
        </Form>
      </div>
    </Modal>
  );
}
