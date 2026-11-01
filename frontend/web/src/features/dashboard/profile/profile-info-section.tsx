"use client";

import { useRef, useState } from "react";
import { Alert, Button, Form, Input } from "antd";
import { Avatar } from "@/components/ui/avatar";
import { ApiError } from "@/services/api";
import { authService, type User } from "@/services/auth.service";
import { storageService } from "@/services/storage.service";

const MAX_AVATAR_BYTES = 2 * 1024 * 1024;

const ERROR_BY_CODE: Record<number, string> = {
  1025: "First name is required and must be at most 120 characters.",
  1026: "Last name must be at most 120 characters.",
  1027: "Avatar must be an http(s) URL of at most 500 characters.",
};

interface FormValues {
  firstName: string;
  lastName: string;
}

function toErrorMessage(err: unknown): string {
  if (err instanceof ApiError) {
    const code = (err.data as { status?: number } | undefined)?.status;
    if (code !== undefined && ERROR_BY_CODE[code]) return ERROR_BY_CODE[code];
  }
  return "Could not save your profile. Please try again.";
}

export function ProfileInfoSection({ user }: { user: User }) {
  const [form] = Form.useForm<FormValues>();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [avatarUrl, setAvatarUrl] = useState(user.avatarUrl ?? "");
  const [uploading, setUploading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);

  const firstName = Form.useWatch("firstName", form) ?? user.firstName ?? "";
  const lastName = Form.useWatch("lastName", form) ?? user.lastName ?? "";
  const previewName = [firstName, lastName].filter(Boolean).join(" ") || user.email;

  const handleFileChange = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;

    setError("");
    setSaved(false);
    if (!file.type.startsWith("image/")) {
      setError("Please choose an image file.");
      return;
    }
    if (file.size > MAX_AVATAR_BYTES) {
      setError("Image must be 2 MB or smaller.");
      return;
    }

    setUploading(true);
    try {
      const uploaded = await storageService.uploadViaPresignedUrl(file, `avatars/${user.id}`);
      setAvatarUrl(uploaded.url);
    } catch {
      setError("Could not upload the image. Please try again.");
    } finally {
      setUploading(false);
    }
  };

  const handleFinish = async (values: FormValues) => {
    setSaving(true);
    setError("");
    setSaved(false);
    try {
      await authService.updateProfile({
        firstName: values.firstName.trim(),
        lastName: (values.lastName ?? "").trim(),
        avatarUrl,
      });
      setSaved(true);
    } catch (err) {
      setError(toErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <h2 className="text-base font-semibold text-white">Personal details</h2>
      <p className="mt-1 text-sm text-slate-400">How teammates see you across the workspace.</p>

      <div className="mt-6 flex items-center gap-4">
        <Avatar src={avatarUrl} name={previewName} seed={user.id} size={64} className="border border-white/10" />
        <div className="flex flex-wrap gap-2">
          <input
            ref={fileInputRef}
            type="file"
            accept="image/*"
            className="hidden"
            onChange={handleFileChange}
          />
          <Button onClick={() => fileInputRef.current?.click()} loading={uploading}>
            Change photo
          </Button>
          {avatarUrl && (
            <Button
              type="text"
              disabled={uploading}
              onClick={() => {
                setAvatarUrl("");
                setSaved(false);
              }}
            >
              Remove
            </Button>
          )}
        </div>
      </div>

      <Form<FormValues>
        form={form}
        layout="vertical"
        className="mt-6"
        requiredMark={false}
        initialValues={{ firstName: user.firstName ?? "", lastName: user.lastName ?? "" }}
        onValuesChange={() => setSaved(false)}
        onFinish={handleFinish}
      >
        <div className="grid gap-x-4 sm:grid-cols-2">
          <Form.Item
            name="firstName"
            label="First name"
            rules={[
              { required: true, whitespace: true, message: "First name is required." },
              { max: 120, message: "At most 120 characters." },
            ]}
          >
            <Input autoComplete="given-name" />
          </Form.Item>
          <Form.Item name="lastName" label="Last name" rules={[{ max: 120, message: "At most 120 characters." }]}>
            <Input autoComplete="family-name" />
          </Form.Item>
        </div>
        <Form.Item label="Email" extra="Your sign-in email can't be changed here.">
          <Input value={user.email} disabled />
        </Form.Item>

        {error && <Alert type="error" showIcon message={error} className="mb-4" />}
        {saved && <Alert type="success" showIcon message="Profile saved." className="mb-4" />}

        <Button type="primary" htmlType="submit" loading={saving} disabled={uploading}>
          Save changes
        </Button>
      </Form>
    </section>
  );
}
