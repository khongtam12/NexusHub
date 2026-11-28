"use client";

import { useEffect } from "react";
import { Form, Input, Modal, Switch } from "antd";
import type { ContactResponse, UpdateContactRequest } from "@/services/contact.service";

interface ContactEditModalProps {
  contact: ContactResponse;
  isSubmitting: boolean;
  onSubmit: (payload: UpdateContactRequest) => void;
  onClose: () => void;
}

export function ContactEditModal({ contact, isSubmitting, onSubmit, onClose }: ContactEditModalProps) {
  const [form] = Form.useForm<UpdateContactRequest>();

  useEffect(() => {
    form.setFieldsValue({
      name: contact.name || "",
      email: contact.email || "",
      phone: contact.phone || "",
      avatarUrl: contact.avatarUrl || "",
      emailSubscribed: contact.emailSubscribed,
    });
  }, [contact, form]);

  const handleFinish = (values: UpdateContactRequest) => {
    onSubmit({
      name: values.name?.trim(),
      email: values.email?.trim(),
      phone: values.phone?.trim(),
      avatarUrl: values.avatarUrl?.trim(),
      emailSubscribed: values.emailSubscribed,
    });
  };

  return (
    <Modal
      title="Edit contact"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Save changes"
      cancelText="Cancel"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={handleFinish}>
        <Form.Item name="name" label="Name" rules={[{ max: 120, message: "Name must be at most 120 characters" }]}>
          <Input maxLength={120} />
        </Form.Item>
        <Form.Item name="email" label="Email" rules={[{ type: "email", message: "Please enter a valid email address" }]}>
          <Input />
        </Form.Item>
        <Form.Item
          name="phone"
          label="Phone"
          rules={[{ pattern: /^[+\d\s().-]{7,20}$/, message: "Please enter a valid phone number" }]}
        >
          <Input maxLength={20} />
        </Form.Item>
        <Form.Item name="avatarUrl" label="Avatar URL" rules={[{ type: "url", message: "Please enter a valid URL" }]}>
          <Input />
        </Form.Item>
        <Form.Item name="emailSubscribed" label="Subscribed to email" valuePropName="checked">
          <Switch />
        </Form.Item>
      </Form>
    </Modal>
  );
}
