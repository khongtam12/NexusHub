"use client";

import { useState } from "react";
import { Form, Input, Modal } from "antd";
import { Check, Copy, Info, RefreshCw } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { authService } from "@/services/auth.service";
import { generatePassword } from "@/lib/password";

interface FormValues {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

interface ChangePasswordModalProps {
  onClose: () => void;
}

const ERROR_BY_CODE: Record<number, string> = {
  1012: "Your current password is incorrect.",
  1004: "The new password must be at least 8 characters.",
  1022: "The new password must be different from your current password.",
};

function toVietnameseError(err: unknown): string {
  if (err instanceof ApiError) {
    const code = (err.data as { status?: number } | undefined)?.status;
    if (code !== undefined && ERROR_BY_CODE[code]) return ERROR_BY_CODE[code];
    return err.message;
  }
  return "Couldn't change the password. Please try again.";
}

export function ChangePasswordModal({ onClose }: ChangePasswordModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [generated, setGenerated] = useState("");
  const [copied, setCopied] = useState(false);

  const fillGeneratedPassword = () => {
    const password = generatePassword();
    form.setFieldsValue({ newPassword: password, confirmPassword: password });
    setGenerated(password);
    setCopied(false);
  };

  const handleCopyGenerated = () => {
    if (!generated) return;
    void navigator.clipboard.writeText(generated);
    setCopied(true);
    toast.success("New password copied");
    window.setTimeout(() => setCopied(false), 1500);
  };

  const handleFinish = async (values: FormValues) => {
    setSubmitting(true);
    setError("");
    try {
      await authService.changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      window.location.href = "/admin/login?reason=password-changed";
    } catch (err) {
      setError(toVietnameseError(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      open
      onCancel={onClose}
      footer={null}
      destroyOnHidden
      width={460}
      title={null}
      mask={{ closable: false }}
      styles={{ body: { padding: 0 } }}
    >
      <div className="p-6">
        <div className="mb-4">
          <h3 className="text-base font-semibold text-[#F5F6F8]">Change password</h3>
          <p className="mt-1 text-xs text-[#9BA3B2]">
            Update the sign-in password for your admin account.
          </p>
        </div>

        <div className="mb-4 flex items-start gap-2 rounded-lg border border-sky-500/25 bg-sky-500/[0.07] px-3 py-2.5 text-xs text-sky-200">
          <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-sky-400" />
          <span>You'll be signed out of every device right after changing your password.</span>
        </div>

        {error && (
          <div className="mb-4 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2.5 text-xs text-rose-200">
            {error}
          </div>
        )}

        <Form<FormValues>
          form={form}
          layout="vertical"
          requiredMark={false}
          onFinish={(v) => void handleFinish(v)}
          autoComplete="off"
          disabled={submitting}
        >
          <Form.Item
            name="currentPassword"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Current password <span className="text-rose-400">*</span>
              </span>
            }
            rules={[{ required: true, message: "Enter your current password" }]}
          >
            <Input.Password autoComplete="current-password" placeholder="Enter your current password" />
          </Form.Item>

          <Form.Item
            name="newPassword"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                New password <span className="text-rose-400">*</span>
              </span>
            }
            extra={<span className="text-[11px] text-[#6B7280]">At least 8 characters.</span>}
            rules={[
              { required: true, message: "Enter a new password" },
              { min: 8, message: "The new password must be at least 8 characters" },
            ]}
          >
            <Input.Password
              autoComplete="new-password"
              placeholder="Enter a new password"
              onChange={() => setGenerated("")}
            />
          </Form.Item>

          <Form.Item
            name="confirmPassword"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Confirm new password <span className="text-rose-400">*</span>
              </span>
            }
            dependencies={["newPassword"]}
            rules={[
              { required: true, message: "Re-enter the new password" },
              ({ getFieldValue }) => ({
                validator(_, value) {
                  return !value || getFieldValue("newPassword") === value
                    ? Promise.resolve()
                    : Promise.reject(new Error("The passwords don't match"));
                },
              }),
            ]}
          >
            <Input.Password autoComplete="new-password" placeholder="Re-enter the new password" />
          </Form.Item>

          <div className="mb-5 flex flex-col gap-2">
            <button
              type="button"
              onClick={fillGeneratedPassword}
              className="inline-flex w-fit items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] cursor-pointer"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Generate random password
            </button>

            {generated && (
              <div className="flex items-center justify-between gap-2 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 py-2 text-xs">
                <div className="min-w-0">
                  <span className="text-[#6B7280]">Generated password: </span>
                  <span className="font-mono text-[#F5F6F8]">{generated}</span>
                </div>
                <button
                  type="button"
                  onClick={handleCopyGenerated}
                  className="inline-flex shrink-0 items-center gap-1 rounded px-2 py-1 text-[11px] font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] cursor-pointer"
                >
                  {copied ? (
                    <>
                      <Check className="h-3 w-3 text-emerald-400" />
                      Copied
                    </>
                  ) : (
                    <>
                      <Copy className="h-3 w-3" />
                      Copy
                    </>
                  )}
                </button>
              </div>
            )}
          </div>

          <div className="flex items-center justify-end gap-2.5 border-t border-white/[0.08] pt-4">
            <button
              type="button"
              onClick={onClose}
              disabled={submitting}
              className="rounded-lg border border-white/[0.1] bg-transparent px-4 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50 cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rounded-lg bg-[#F5F6F8] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50 cursor-pointer"
            >
              {submitting ? "Updating..." : "Change password"}
            </button>
          </div>
        </Form>
      </div>
    </Modal>
  );
}
