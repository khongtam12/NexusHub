"use client";

import { useState } from "react";
import { Form, Input, Modal } from "antd";
import type { Rule } from "antd/es/form";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { contactService, type CreateContactRequest } from "@/services/contact.service";
import { useWorkspaceSettings } from "@/hooks/use-workspace-settings";
import { ContactCompanyPicker } from "./contact-company-picker";

interface CreateContactModalProps {
  onClose: () => void;
  onCreated: () => void;
}

interface FormValues {
  name?: string;
  email?: string;
  phone?: string;
}

const PHONE_PATTERN = /^[0-9+][0-9\s-]{6,19}$/;

export function CreateContactModal({ onClose, onCreated }: CreateContactModalProps) {
  const { enableCompanies } = useWorkspaceSettings();
  const [form] = Form.useForm<FormValues>();
  const [company, setCompany] = useState<{ id: string; name: string } | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  /** A contact must have at least one of the two (matches the real rule in
   * ContactService.createContact) - validated client-side first for clearer UX
   * instead of waiting for a 400 from the backend. */
  const requireOneOf = (otherField: "email" | "phone"): Rule => ({
    validator: async (_, value?: string) => {
      const other = form.getFieldValue(otherField) as string | undefined;
      if (!value?.trim() && !other?.trim()) {
        return Promise.reject(new Error("Enter at least an email or phone number"));
      }
      return Promise.resolve();
    },
  });

  const handleFinish = async (values: FormValues) => {
    const payload: CreateContactRequest = {
      name: values.name?.trim() || undefined,
      email: values.email?.trim() || undefined,
      phone: values.phone?.trim() || undefined,
      companyId: enableCompanies ? company?.id : undefined,
    };
    try {
      setIsSubmitting(true);
      await contactService.createContact(payload);
      toast.success("Contact created");
      onCreated();
      onClose();
    } catch (err) {
      // api.ts normalizes EVERY error to ApiError { status, message, data } (not
      // AxiosError.response.status) - 409/400 are normal form validation (not a
      // bug), so we skip console.error to avoid the Next.js dev overlay covering
      // the screen for an error already surfaced clearly via toast/field error.
      if (err instanceof ApiError && err.status === 409) {
        toast.error("This email already belongs to another contact — cannot create a duplicate");
        form.setFields([{ name: "email", errors: ["This email is already used by another contact"] }]);
        return;
      }
      if (err instanceof ApiError && err.status === 400) {
        toast.error(err.message || "Enter at least an email or phone number");
        return;
      }
      console.error("Failed to create contact", err);
      toast.error("Failed to create contact");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title="Create new contact"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Create"
      cancelText="Cancel"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={handleFinish}>
        <Form.Item name="name" label="Name" rules={[{ max: 120, message: "Name must be at most 120 characters" }]}>
          <Input placeholder="e.g. John Doe" />
        </Form.Item>
        <Form.Item
          name="email"
          label="Email"
          dependencies={["phone"]}
          rules={[{ type: "email", message: "Invalid email" }, requireOneOf("phone")]}
        >
          <Input placeholder="name@example.com" />
        </Form.Item>
        <Form.Item
          name="phone"
          label="Phone"
          dependencies={["email"]}
          rules={[{ pattern: PHONE_PATTERN, message: "Invalid phone number" }, requireOneOf("email")]}
        >
          <Input placeholder="+84901234567" />
        </Form.Item>
        {enableCompanies && (
          <Form.Item label="Company (optional)">
            <ContactCompanyPicker
              value={company}
              onChange={(id, name) => setCompany(id ? { id, name: name ?? "" } : null)}
            />
          </Form.Item>
        )}
        <p className="text-xs text-slate-500">Enter at least an email or phone number.</p>
      </Form>
    </Modal>
  );
}
