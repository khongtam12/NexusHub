"use client";

import { useRef, useState } from "react";
import { Form, Input } from "antd";
import {
  UserOutlined,
  CameraOutlined,
  DeleteOutlined,
  MailOutlined,
  SaveOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
} from "@ant-design/icons";
import { Avatar } from "@/components/ui/avatar";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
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
  const { can } = usePermissions();
  const canEditProfile = can(PERMISSIONS.settings.profileOwn);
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
    if (!canEditProfile) return;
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
      setAvatarUrl(await storageService.uploadImageAsset(file, "avatar", `avatars/${user.id}`));
    } catch {
      setError("Could not upload the image. Please try again.");
    } finally {
      setUploading(false);
    }
  };

  const handleFinish = async (values: FormValues) => {
    if (!canEditProfile) return;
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
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-6 shadow-sm">
      <div>
        <div className="flex items-center gap-2">
          <UserOutlined className="text-xs text-white" />
          <h2 className="text-sm font-bold text-white tracking-tight">Personal details</h2>
          {!canEditProfile && (
            <span className="rounded-md border border-amber-500/25 bg-amber-500/10 px-2 py-0.5 text-[10px] font-semibold text-amber-300">
              Read-only
            </span>
          )}
        </div>
        <p className="text-xs text-slate-400 mt-0.5">
          {canEditProfile
            ? "How teammates and contacts see you across the workspace."
            : "Your workspace role does not allow editing profile details."}
        </p>
      </div>

      {/* Avatar Box */}
      <div className="flex flex-col sm:flex-row sm:items-center gap-5 p-4 rounded-xl border border-white/5 bg-[#0d0e12]">
        <div className="relative group shrink-0">
          <Avatar
            src={avatarUrl}
            name={previewName}
            seed={user.id}
            size={64}
            className="border border-white/10"
          />
          {canEditProfile && (
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              disabled={uploading}
              className="absolute inset-0 flex flex-col items-center justify-center rounded-full bg-black/60 opacity-0 group-hover:opacity-100 transition duration-200 cursor-pointer text-white"
              title="Click to change photo"
            >
              <CameraOutlined className="text-sm" />
              <span className="text-[9px] font-medium mt-0.5">Edit</span>
            </button>
          )}
        </div>

        <div className="space-y-1.5 flex-1 min-w-0">
          <div className="flex items-center gap-2">
            <h3 className="text-sm font-bold text-white truncate">{previewName}</h3>
            <span className="rounded-md bg-white/5 border border-white/5 px-2 py-0.5 text-[10px] font-medium text-slate-400">
              Active Member
            </span>
          </div>
          <p className="text-xs text-slate-400">JPG, PNG or GIF up to 2 MB. Square format recommended.</p>
          {canEditProfile && (
            <div className="flex items-center gap-2 pt-1">
              <input
                ref={fileInputRef}
                type="file"
                accept="image/png,image/jpeg,image/webp,image/gif"
                className="hidden"
                onChange={handleFileChange}
              />
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                disabled={uploading}
                className="flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-white/10 hover:text-white transition cursor-pointer disabled:opacity-50"
              >
                <CameraOutlined className="text-xs" />
                {uploading ? "Uploading..." : "Change photo"}
              </button>
              {avatarUrl && (
                <button
                  type="button"
                  disabled={uploading}
                  onClick={() => {
                    setAvatarUrl("");
                    setSaved(false);
                  }}
                  className="flex items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-medium text-slate-400 hover:text-rose-400 hover:bg-rose-500/10 transition cursor-pointer disabled:opacity-50"
                >
                  <DeleteOutlined className="text-xs" />
                  Remove
                </button>
              )}
            </div>
          )}
        </div>
      </div>

      <Form<FormValues>
        form={form}
        layout="vertical"
        requiredMark={false}
        initialValues={{ firstName: user.firstName ?? "", lastName: user.lastName ?? "" }}
        onValuesChange={() => setSaved(false)}
        onFinish={handleFinish}
        className="space-y-4"
      >
        <div className="grid gap-4 sm:grid-cols-2">
          <Form.Item
            name="firstName"
            label={<span className="text-xs font-semibold text-slate-300">First name</span>}
            rules={[
              { required: true, whitespace: true, message: "First name is required." },
              { max: 120, message: "At most 120 characters." },
            ]}
            className="mb-0"
          >
            <Input
              autoComplete="given-name"
              placeholder="First name"
              disabled={!canEditProfile}
              className="rounded-xl border-white/10 bg-[#0d0e12] py-2 text-xs text-white placeholder:text-slate-600 focus:border-indigo-500/60"
            />
          </Form.Item>
          <Form.Item
            name="lastName"
            label={<span className="text-xs font-semibold text-slate-300">Last name</span>}
            rules={[{ max: 120, message: "At most 120 characters." }]}
            className="mb-0"
          >
            <Input
              autoComplete="family-name"
              placeholder="Last name"
              disabled={!canEditProfile}
              className="rounded-xl border-white/10 bg-[#0d0e12] py-2 text-xs text-white placeholder:text-slate-600 focus:border-indigo-500/60"
            />
          </Form.Item>
        </div>

        <Form.Item
          label={<span className="text-xs font-semibold text-slate-300">Email address</span>}
          extra={<span className="text-[11px] text-slate-500">Your sign-in email address cannot be changed here.</span>}
          className="mb-0"
        >
          <Input
            value={user.email}
            disabled
            prefix={<MailOutlined className="text-slate-500 text-xs mr-1" />}
            className="rounded-xl border-white/5 bg-[#0d0e12]/60 py-2 text-xs text-slate-400 cursor-not-allowed"
          />
        </Form.Item>

        {error && (
          <div className="flex items-center gap-2.5 rounded-xl border border-rose-500/20 bg-rose-500/10 p-3 text-xs text-rose-300">
            <CloseCircleOutlined className="text-rose-400 text-sm shrink-0" />
            <span>{error}</span>
          </div>
        )}
        {saved && (
          <div className="flex items-center gap-2.5 rounded-xl border border-emerald-500/20 bg-emerald-500/10 p-3 text-xs text-emerald-300">
            <CheckCircleOutlined className="text-emerald-400 text-sm shrink-0" />
            <span>Profile saved successfully.</span>
          </div>
        )}

        {canEditProfile && (
          <div className="pt-2">
            <button
              type="submit"
              disabled={saving || uploading}
              className="flex items-center gap-2 rounded-xl bg-indigo-600 px-5 py-2.5 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 hover:bg-indigo-500 transition cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
            >
              {saving ? (
                <>
                  <div className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-white border-t-transparent" />
                  <span>Saving...</span>
                </>
              ) : (
                <>
                  <SaveOutlined className="text-xs" />
                  <span>Save changes</span>
                </>
              )}
            </button>
          </div>
        )}
      </Form>
    </section>
  );
}
