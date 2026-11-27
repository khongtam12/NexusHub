"use client";

import { useState, type FormEvent } from "react";
import { Modal } from "antd";
import { Check, Copy, Eye, EyeOff, RefreshCw } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { generatePassword } from "@/lib/password";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminUserResponse,
  type CreateAdminAccountRequest,
} from "@/services/admin.service";

interface CreateAdminAccountModalProps {
  onClose: (created: AdminUserResponse | null) => void;
  onViewDetail: (userId: string) => void;
}

const ROLE_CARDS: {
  value: CreateAdminAccountRequest["systemRole"];
  title: string;
  badge: string;
  description: string;
}[] = [
  {
    value: "SUPPORT_ADMIN",
    title: "Hỗ trợ vận hành",
    badge: "SUPPORT_ADMIN",
    description: "Xem dữ liệu người dùng, tenant, chẩn đoán kênh và buộc đăng xuất.",
  },
  {
    value: "SUPER_ADMIN",
    title: "Quản trị cấp cao",
    badge: "SUPER_ADMIN",
    description: "Toàn quyền hệ thống: quản lý gói, khoá tài khoản và cấp quyền admin.",
  },
];

export function CreateAdminAccountModal({
  onClose,
  onViewDetail,
}: CreateAdminAccountModalProps) {
  const [email, setEmail] = useState("");
  const [lastName, setLastName] = useState("");
  const [firstName, setFirstName] = useState("");
  const [systemRole, setSystemRole] =
    useState<CreateAdminAccountRequest["systemRole"]>("SUPPORT_ADMIN");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [reason, setReason] = useState("");

  const [submitting, setSubmitting] = useState(false);
  const [created, setCreated] = useState<AdminUserResponse | null>(null);
  const [issuedPassword, setIssuedPassword] = useState("");
  const [copiedField, setCopiedField] = useState<"pw" | "all" | null>(null);
  const [error, setError] = useState("");

  const close = () => onClose(created);

  const handleGeneratePassword = () => {
    const generated = generatePassword();
    setPassword(generated);
    setConfirmPassword(generated);
    setShowPassword(true);
    toast.success("Đã tạo mật khẩu ngẫu nhiên");
  };

  const copyText = async (text: string, field: "pw" | "all", label: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedField(field);
      toast.success(label);
      setTimeout(() => setCopiedField((prev) => (prev === field ? null : prev)), 1800);
    } catch {
      toast.error("Không sao chép được, vui lòng chọn và sao chép thủ công");
    }
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError("Vui lòng nhập địa chỉ email hợp lệ.");
      return;
    }
    if (password.length < 8) {
      setError("Mật khẩu phải có ít nhất 8 ký tự.");
      return;
    }
    if (password !== confirmPassword) {
      setError("Mật khẩu nhập lại không khớp.");
      return;
    }
    if (!reason.trim()) {
      setError("Vui lòng nhập lý do tạo tài khoản để lưu vào nhật ký quản trị.");
      return;
    }

    setSubmitting(true);
    setError("");
    try {
      const account = await adminService.createAdminAccount({
        email: trimmedEmail,
        password,
        firstName: firstName.trim() || undefined,
        lastName: lastName.trim() || undefined,
        systemRole,
        reason: reason.trim(),
      });
      setIssuedPassword(password);
      setPassword("");
      setConfirmPassword("");
      setCreated(account);
    } catch (err) {
      setError(
        err instanceof ApiError ? err.message : "Không tạo được tài khoản, vui lòng thử lại.",
      );
    } finally {
      setSubmitting(false);
    }
  };

  const inputClass =
    "h-9.5 w-full rounded-lg border border-white/[0.1] bg-[#141720] px-3 text-xs text-[#F5F6F8] placeholder:text-[#6E7685] outline-none transition-colors focus:border-white/[0.24] focus:bg-[#171B26] selection:bg-sky-500/35 selection:text-white";

  if (created) {
    const credentialsSummary = `Trang đăng nhập: ${typeof window !== "undefined" ? window.location.origin : ""}/admin/login\nEmail: ${created.email}\nVai trò: ${created.systemRole}\nMật khẩu tạm thời: ${issuedPassword}`;

    return (
      <Modal
        open
        title={<span className="text-sm font-semibold text-[#F5F6F8]">Đã tạo tài khoản vận hành</span>}
        onCancel={close}
        mask={{ closable: false }}
        footer={
          <div className="flex items-center justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => {
                const id = created.id;
                close();
                onViewDetail(id);
              }}
              className="inline-flex h-8.5 items-center justify-center rounded-lg border border-white/[0.12] bg-transparent px-3.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:bg-white/[0.05] hover:text-white cursor-pointer"
            >
              Xem hồ sơ tài khoản
            </button>
            <button
              type="button"
              onClick={close}
              className="inline-flex h-8.5 items-center justify-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
            >
              Đóng
            </button>
          </div>
        }
      >
        <div className="space-y-3.5 pt-2 text-xs">
          <div className="rounded-lg border border-white/[0.08] bg-white/[0.02] p-3 text-[#C8CFD9]">
            Tài khoản <strong className="text-[#F5F6F8]">{created.email}</strong> đã được tạo với
            vai trò <strong className="text-[#F5F6F8]">{created.systemRole}</strong>.
          </div>

          <div className="rounded-lg border border-white/[0.08] bg-[#141720] p-3.5 space-y-2">
            <div className="flex items-center justify-between text-[11px] text-[#8B93A1]">
              <span>Mật khẩu tạm thời (chỉ hiển thị một lần)</span>
              <button
                type="button"
                onClick={() => void copyText(issuedPassword, "pw", "Đã sao chép mật khẩu")}
                className="inline-flex items-center gap-1 text-[#C8CFD9] hover:text-white cursor-pointer"
              >
                {copiedField === "pw" ? (
                  <Check className="h-3.5 w-3.5 text-emerald-400" />
                ) : (
                  <Copy className="h-3.5 w-3.5" />
                )}
                <span>Sao chép</span>
              </button>
            </div>
            <div className="select-all rounded border border-white/[0.07] bg-[#0E1016] px-3 py-2 font-mono text-sm font-medium text-[#F5F6F8]">
              {issuedPassword}
            </div>
          </div>

          <button
            type="button"
            onClick={() =>
              void copyText(credentialsSummary, "all", "Đã sao chép thông tin đăng nhập")
            }
            className="flex h-8.5 w-full items-center justify-center gap-1.5 rounded-lg border border-white/[0.12] bg-white/[0.03] px-3 text-xs font-medium text-[#E2E7F0] transition-colors hover:bg-white/[0.07] hover:text-white cursor-pointer"
          >
            {copiedField === "all" ? (
              <Check className="h-3.5 w-3.5 text-emerald-400" />
            ) : (
              <Copy className="h-3.5 w-3.5" />
            )}
            <span>Sao chép toàn bộ thông tin bàn giao</span>
          </button>
        </div>
      </Modal>
    );
  }

  return (
    <Modal
      open
      title={
        <div>
          <div className="text-sm font-semibold text-[#F5F6F8]">Tạo tài khoản vận hành</div>
          <div className="mt-0.5 text-[11px] font-normal text-[#8B93A1]">
            Cấp quyền truy cập cổng quản trị hệ thống NexusHub
          </div>
        </div>
      }
      onCancel={close}
      mask={{ closable: false }}
      destroyOnHidden
      width={500}
      footer={null}
    >
      <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4 pt-2" noValidate>
        {error && (
          <div className="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200">
            {error}
          </div>
        )}

        {/* Email & Name */}
        <div className="space-y-3">
          <div>
            <label className="mb-1 block text-xs font-medium text-[#C8CFD9]">
              Email <span className="text-rose-400">*</span>
            </label>
            <input
              type="email"
              required
              autoFocus
              autoComplete="off"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="ten@congty.com"
              className={inputClass}
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="mb-1 block text-xs font-medium text-[#C8CFD9]">Họ</label>
              <input
                type="text"
                autoComplete="off"
                value={lastName}
                onChange={(e) => setLastName(e.target.value)}
                placeholder="Nguyễn"
                className={inputClass}
              />
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-[#C8CFD9]">Tên</label>
              <input
                type="text"
                autoComplete="off"
                value={firstName}
                onChange={(e) => setFirstName(e.target.value)}
                placeholder="Văn A"
                className={inputClass}
              />
            </div>
          </div>
        </div>

        {/* Role Selection Cards */}
        <div>
          <label className="mb-1.5 block text-xs font-medium text-[#C8CFD9]">
            Vai trò hệ thống <span className="text-rose-400">*</span>
          </label>
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
            {ROLE_CARDS.map((role) => {
              const selected = systemRole === role.value;
              return (
                <button
                  key={role.value}
                  type="button"
                  onClick={() => setSystemRole(role.value)}
                  className={`flex flex-col justify-between rounded-lg border p-3 text-left transition-colors cursor-pointer ${
                    selected
                      ? "border-white/[0.26] bg-[#171B26]"
                      : "border-white/[0.08] bg-[#141720] hover:border-white/[0.15]"
                  }`}
                >
                  <div>
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-[#F5F6F8]">{role.title}</span>
                      <span
                        className={`h-2 w-2 rounded-full ${
                          selected ? "bg-[#F5F6F8]" : "bg-white/[0.15]"
                        }`}
                      />
                    </div>
                    <span className="mt-1 inline-block rounded border border-white/[0.08] bg-white/[0.03] px-1.5 py-0.5 font-mono text-[10px] text-[#9BA3B2]">
                      {role.badge}
                    </span>
                    <p className="mt-1.5 text-[11px] leading-relaxed text-[#8B93A1] m-0">
                      {role.description}
                    </p>
                  </div>
                </button>
              );
            })}
          </div>

          {systemRole === "SUPER_ADMIN" && (
            <div className="mt-2 rounded-lg border border-white/[0.08] bg-white/[0.02] px-3 py-2 text-[11px] text-[#9BA3B2]">
              Lưu ý: <strong className="text-[#E2E7F0]">SUPER_ADMIN</strong> có toàn quyền khoá tài
              khoản, chỉnh sửa gói dịch vụ và tạo thêm quản trị viên khác.
            </div>
          )}
        </div>

        {/* Password Section */}
        <div className="space-y-2.5 border-t border-white/[0.07] pt-3.5">
          <div className="flex items-center justify-between gap-2">
            <label className="text-xs font-medium text-[#C8CFD9]">
              Mật khẩu <span className="text-rose-400">*</span>
            </label>
            <button
              type="button"
              onClick={handleGeneratePassword}
              className="inline-flex items-center gap-1.5 rounded-md border border-white/[0.1] bg-white/[0.03] px-2.5 py-1 text-[11px] font-medium text-[#C8CFD9] transition-colors hover:bg-white/[0.07] hover:text-[#F5F6F8] cursor-pointer"
            >
              <RefreshCw className="h-3 w-3" />
              <span>Tạo ngẫu nhiên</span>
            </button>
          </div>

          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
            <div>
              <span className="mb-1 block text-[11px] text-[#8B93A1]">Mật khẩu (tối thiểu 8 ký tự)</span>
              <div className="relative">
                <input
                  type={showPassword ? "text" : "password"}
                  autoComplete="new-password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  className={`${inputClass} pr-8`}
                />
                <button
                  type="button"
                  tabIndex={-1}
                  onClick={() => setShowPassword((v) => !v)}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 text-[#6E7685] hover:text-[#D1D7E0] cursor-pointer"
                  aria-label="Hiện hoặc ẩn mật khẩu"
                >
                  {showPassword ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                </button>
              </div>
            </div>

            <div>
              <span className="mb-1 block text-[11px] text-[#8B93A1]">Nhập lại mật khẩu</span>
              <input
                type={showPassword ? "text" : "password"}
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="••••••••"
                className={inputClass}
              />
            </div>
          </div>
        </div>

        {/* Audit Reason */}
        <div>
          <label className="mb-1 block text-xs font-medium text-[#C8CFD9]">
            Lý do <span className="text-rose-400">*</span>
          </label>
          <textarea
            rows={2}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="Ghi lại lý do — sẽ được lưu vào nhật ký quản trị"
            className="w-full rounded-lg border border-white/[0.1] bg-[#141720] p-2.5 text-xs text-[#F5F6F8] placeholder:text-[#6E7685] outline-none transition-colors focus:border-white/[0.24] focus:bg-[#171B26]"
          />
        </div>

        {/* Footer Buttons */}
        <div className="flex items-center justify-end gap-2 border-t border-white/[0.07] pt-3.5">
          <button
            type="button"
            onClick={close}
            disabled={submitting}
            className="inline-flex h-8.5 items-center justify-center rounded-lg border border-white/[0.12] bg-transparent px-4 text-xs font-medium text-[#C8CFD9] transition-colors hover:bg-white/[0.05] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
          >
            Huỷ
          </button>
          <button
            type="submit"
            disabled={submitting}
            className="inline-flex h-8.5 items-center justify-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white disabled:opacity-50 cursor-pointer"
          >
            {submitting ? "Đang tạo..." : "Tạo tài khoản"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
