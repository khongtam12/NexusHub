"use client";

import { useEffect, useState } from "react";
import { Form, Input, Modal } from "antd";
import { contactService, type UpdateContactRequest } from "@/services/contact.service";
import { toast } from "@/components/ui/toast";
import { CrmAntdProvider } from "@/components/providers/antd-provider";

interface InboxContactEditModalProps {
  contactId: string;
  initialName?: string;
  initialEmail?: string;
  initialPhone?: string;
  open: boolean;
  onClose: () => void;
  onSuccess: (updated: { name?: string; email?: string; phone?: string }) => void;
}

export function InboxContactEditModal({
  contactId,
  initialName,
  initialEmail,
  initialPhone,
  open,
  onClose,
  onSuccess,
}: InboxContactEditModalProps) {
  const [form] = Form.useForm<UpdateContactRequest>();
  const [isSubmitting, setIsSubmitting] = useState(false);

  useEffect(() => {
    if (!open) return;

    form.setFieldsValue({
      name: initialName || "",
      email: initialEmail || "",
      phone: initialPhone || "",
    });

    // Also fetch latest contact data from server
    if (contactId) {
      contactService
        .getContactById(contactId)
        .then((res) => {
          if (res) {
            form.setFieldsValue({
              name: res.name || "",
              email: res.email || "",
              phone: res.phone || "",
            });
          }
        })
        .catch((err) => {
          console.error("Failed to load contact data for edit", err);
        });
    }
  }, [open, contactId, initialName, initialEmail, initialPhone, form]);

  const handleFinish = async (values: UpdateContactRequest) => {
    try {
      setIsSubmitting(true);
      const payload: UpdateContactRequest = {
        name: values.name?.trim() || undefined,
        email: values.email?.trim() || undefined,
        phone: values.phone?.trim() || undefined,
      };

      const updated = await contactService.updateContact(contactId, payload);
      toast.success("Customer information updated");
      onSuccess({
        name: updated.name,
        email: updated.email,
        phone: updated.phone,
      });
      onClose();
    } catch (err) {
      console.error("Failed to update contact", err);
      toast.error("Failed to update customer information");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <CrmAntdProvider>
      <Modal
        title="Edit customer details"
        open={open}
        onCancel={onClose}
        onOk={() => form.submit()}
        confirmLoading={isSubmitting}
        okText="Save changes"
        cancelText="Cancel"
        destroyOnHidden
      >
        <Form form={form} layout="vertical" onFinish={handleFinish} className="pt-2">
          <Form.Item name="name" label="Full name" rules={[{ required: true, message: "Please enter customer name" }]}>
            <Input placeholder="e.g. John Doe" autoFocus />
          </Form.Item>
          <Form.Item name="email" label="Email address">
            <Input placeholder="e.g. john@example.com" type="email" />
          </Form.Item>
          <Form.Item name="phone" label="Phone number">
            <Input placeholder="e.g. +84 912 345 678" />
          </Form.Item>
        </Form>
      </Modal>
    </CrmAntdProvider>
  );
}

