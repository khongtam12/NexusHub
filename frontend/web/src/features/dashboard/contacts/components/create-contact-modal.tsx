"use client";

import { useState } from "react";
import { Form, Input, Modal } from "antd";
import type { Rule } from "antd/es/form";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { contactService, type CreateContactRequest } from "@/services/contact.service";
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
  const [form] = Form.useForm<FormValues>();
  const [company, setCompany] = useState<{ id: string; name: string } | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  /** Contact can bat buoc co it nhat 1 trong 2 (khop rule that o ContactService.createContact,
   * validate truoc phia client de UX ro hon thay vi doi 400 tu backend). */
  const requireOneOf = (otherField: "email" | "phone"): Rule => ({
    validator: async (_, value?: string) => {
      const other = form.getFieldValue(otherField) as string | undefined;
      if (!value?.trim() && !other?.trim()) {
        return Promise.reject(new Error("Cần nhập ít nhất email hoặc số điện thoại"));
      }
      return Promise.resolve();
    },
  });

  const handleFinish = async (values: FormValues) => {
    const payload: CreateContactRequest = {
      name: values.name?.trim() || undefined,
      email: values.email?.trim() || undefined,
      phone: values.phone?.trim() || undefined,
      companyId: company?.id,
    };
    try {
      setIsSubmitting(true);
      await contactService.createContact(payload);
      toast.success("Đã tạo contact");
      onCreated();
      onClose();
    } catch (err) {
      // api.ts chuan hoa MOI loi ve ApiError { status, message, data } (khong
      // phai AxiosError.response.status) - 409/400 la validate binh thuong cua
      // form (khong phai bug), nen KHONG console.error de tranh Next.js dev
      // overlay chan man hinh voi loi da duoc xu ly ro rang bang toast/field error.
      if (err instanceof ApiError && err.status === 409) {
        toast.error("Email này đã thuộc về 1 contact khác — không thể tạo trùng");
        form.setFields([{ name: "email", errors: ["Email này đã được dùng bởi contact khác"] }]);
        return;
      }
      if (err instanceof ApiError && err.status === 400) {
        toast.error(err.message || "Cần nhập ít nhất email hoặc số điện thoại");
        return;
      }
      console.error("Failed to create contact", err);
      toast.error("Không tạo được contact");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title="Tạo contact mới"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Tạo"
      cancelText="Huỷ"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={handleFinish}>
        <Form.Item name="name" label="Tên" rules={[{ max: 120, message: "Tên tối đa 120 ký tự" }]}>
          <Input placeholder="VD: Nguyễn Văn A" />
        </Form.Item>
        <Form.Item
          name="email"
          label="Email"
          dependencies={["phone"]}
          rules={[{ type: "email", message: "Email không hợp lệ" }, requireOneOf("phone")]}
        >
          <Input placeholder="name@example.com" />
        </Form.Item>
        <Form.Item
          name="phone"
          label="Số điện thoại"
          dependencies={["email"]}
          rules={[{ pattern: PHONE_PATTERN, message: "Số điện thoại không hợp lệ" }, requireOneOf("email")]}
        >
          <Input placeholder="+84901234567" />
        </Form.Item>
        <Form.Item label="Company (tuỳ chọn)">
          <ContactCompanyPicker
            value={company}
            onChange={(id, name) => setCompany(id ? { id, name: name ?? "" } : null)}
          />
        </Form.Item>
        <p className="text-xs text-slate-500">Cần nhập ít nhất email hoặc số điện thoại.</p>
      </Form>
    </Modal>
  );
}
