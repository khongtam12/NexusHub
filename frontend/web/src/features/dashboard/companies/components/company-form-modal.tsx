"use client";

import { useEffect } from "react";
import { Form, Input, InputNumber, Modal } from "antd";
import type { CompanyResponse } from "@/services/company.service";

export interface CompanyFormValues {
  name: string;
  website?: string;
  industry?: string;
  size?: number;
}

interface CompanyFormModalProps {
  company?: CompanyResponse;
  isSubmitting: boolean;
  onSubmit: (values: CompanyFormValues) => void;
  onClose: () => void;
}

export function CompanyFormModal({ company, isSubmitting, onSubmit, onClose }: CompanyFormModalProps) {
  const [form] = Form.useForm<CompanyFormValues>();

  useEffect(() => {
    form.setFieldsValue({
      name: company?.name || "",
      website: company?.website || "",
      industry: company?.industry || "",
      size: company?.size,
    });
  }, [company, form]);

  const handleFinish = (values: CompanyFormValues) => {
    onSubmit({
      name: values.name.trim(),
      website: values.website?.trim() || undefined,
      industry: values.industry?.trim() || undefined,
      size: values.size ?? undefined,
    });
  };

  return (
    <Modal
      title={company ? "Edit company" : "New company"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText={company ? "Save changes" : "Create"}
      cancelText="Cancel"
      okButtonProps={{
        className: "!border-none !bg-orange-600 !font-semibold !text-white hover:!bg-orange-500",
      }}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={handleFinish}>
        <Form.Item name="name" label="Company name" rules={[{ required: true, message: "Please enter a company name" }]}>
          <Input placeholder="e.g. Acme Corp" />
        </Form.Item>
        <Form.Item name="website" label="Website">
          <Input placeholder="https://..." />
        </Form.Item>
        <Form.Item name="industry" label="Company industry">
          <Input placeholder="e.g. Software" />
        </Form.Item>
        <Form.Item name="size" label="Company size">
          <InputNumber className="w-full" min={0} placeholder="Number of employees" />
        </Form.Item>
      </Form>
    </Modal>
  );
}
