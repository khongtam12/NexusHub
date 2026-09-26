"use client";

import { useState } from "react";
import { Alert, Button, Form, Input, Typography } from "antd";
import { ApiError } from "@/services/api";
import { authService } from "@/services/auth.service";
import { generatePassword } from "@/lib/password";

const { Text } = Typography;

interface FormValues {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

interface ChangePasswordFormProps {
  /** Called after the server accepted the change. Every session is already revoked at that point. */
  onChanged: () => void;
  onCancel?: () => void;
}

// Keyed by the numeric code identity-service returns in the response body (ErrorCode); the backend
// messages are Vietnamese, so this UI maps the codes it knows to English.
const ERROR_BY_CODE: Record<number, string> = {
  1012: "Current password is incorrect.",
  1004: "New password must be at least 8 characters.",
  1022: "New password must be different from the current password.",
};

function toEnglishError(err: unknown): string {
  if (err instanceof ApiError) {
    const code = (err.data as { status?: number } | undefined)?.status;
    if (code !== undefined && ERROR_BY_CODE[code]) return ERROR_BY_CODE[code];
  }
  return "Could not change your password. Please try again.";
}

/**
 * Shared by the admin area (modal) and the customer settings page. English only, by decision.
 * The form never stores the passwords anywhere except its own state, and a generated password is
 * shown so it can be copied before it is saved (there is no password reset flow to recover it).
 */
export function ChangePasswordForm({ onChanged, onCancel }: ChangePasswordFormProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [generated, setGenerated] = useState("");

  const fillGeneratedPassword = () => {
    const password = generatePassword();
    form.setFieldsValue({ newPassword: password, confirmPassword: password });
    setGenerated(password);
  };

  const handleFinish = async (values: FormValues) => {
    setSubmitting(true);
    setError("");
    try {
      await authService.changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      onChanged();
    } catch (err) {
      setError(toEnglishError(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Form<FormValues> form={form} layout="vertical" onFinish={handleFinish} autoComplete="off" disabled={submitting}>
      <Alert
        type="info"
        showIcon
        className="!mb-4"
        message="You will be signed out on all devices after changing your password."
      />
      {error && <Alert type="error" showIcon message={error} className="!mb-4" />}

      <Form.Item
        name="currentPassword"
        label="Current password"
        rules={[{ required: true, message: "Enter your current password" }]}
      >
        <Input.Password autoComplete="current-password" />
      </Form.Item>

      <Form.Item
        name="newPassword"
        label="New password"
        extra="At least 8 characters."
        rules={[
          { required: true, message: "Enter a new password" },
          { min: 8, message: "New password must be at least 8 characters" },
        ]}
      >
        <Input.Password autoComplete="new-password" onChange={() => setGenerated("")} />
      </Form.Item>

      <Form.Item
        name="confirmPassword"
        label="Confirm new password"
        dependencies={["newPassword"]}
        rules={[
          { required: true, message: "Confirm your new password" },
          ({ getFieldValue }) => ({
            validator(_, value) {
              return !value || getFieldValue("newPassword") === value
                ? Promise.resolve()
                : Promise.reject(new Error("The two passwords do not match"));
            },
          }),
        ]}
      >
        <Input.Password autoComplete="new-password" />
      </Form.Item>

      <div className="mb-4 flex flex-col gap-2">
        <Button onClick={fillGeneratedPassword} className="self-start">
          Generate a random password
        </Button>
        {generated && (
          <Text copyable={{ text: generated }}>
            Generated password: <Text code>{generated}</Text> Copy it now, it is not shown again after you save.
          </Text>
        )}
      </div>

      <div className="flex justify-end gap-2">
        {onCancel && <Button onClick={onCancel}>Cancel</Button>}
        <Button type="primary" htmlType="submit" loading={submitting}>
          Change password
        </Button>
      </div>
    </Form>
  );
}
