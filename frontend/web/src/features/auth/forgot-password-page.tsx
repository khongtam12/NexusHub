"use client";

import { Suspense, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";

import { authService } from "@/services/auth.service";
import { ApiError } from "@/services/api";

/** Khớp thời gian chờ giữa hai lần xin mã ở PasswordResetService (backend). */
const RESEND_COOLDOWN_SECONDS = 60;
/** Khớp @Size(min = 8) của ResetPasswordRequest (backend). */
const MIN_PASSWORD_LENGTH = 8;

type Step = "email" | "reset";

function errorMessage(err: unknown, fallback: string): string {
  if (err instanceof ApiError || err instanceof Error) {
    return err.message || fallback;
  }
  return fallback;
}

const inputClass =
  "w-full rounded-lg border border-slate-350 bg-white px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800";

function primaryButtonClass(enabled: boolean): string {
  return [
    "mt-2 w-full cursor-pointer rounded-full py-4 text-[14px] font-semibold transition",
    enabled
      ? "bg-[#111111] text-white hover:bg-[#222222] active:bg-black"
      : "cursor-not-allowed bg-[#f2f2f2] text-[#a3a3a3]",
  ].join(" ");
}

/**
 * Quên mật khẩu, hai bước trên cùng một trang: nhập email để nhận mã, rồi nhập mã kèm mật khẩu mới.
 *
 * Bước một luôn chuyển sang bước hai dù email có tồn tại hay không — backend cố ý trả cùng một
 * phản hồi để đường này không bị dùng để dò email, nên giao diện cũng không được phân biệt.
 * Đặt lại xong không tự đăng nhập: backend đã thu hồi mọi phiên, người dùng đăng nhập lại bằng
 * mật khẩu mới.
 */
function ForgotPasswordForm() {
  const router = useRouter();
  const searchParams = useSearchParams();

  const [step, setStep] = useState<Step>("email");
  const [email, setEmail] = useState(searchParams.get("email") ?? "");
  const [otpCode, setOtpCode] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [info, setInfo] = useState("");
  const [resendTimer, setResendTimer] = useState(0);

  useEffect(() => {
    if (step !== "reset" || resendTimer === 0) {
      return;
    }
    const interval = setInterval(() => setResendTimer((prev) => Math.max(prev - 1, 0)), 1000);
    return () => clearInterval(interval);
  }, [step, resendTimer]);

  const emailValid = email.includes("@");
  const passwordsMatch = newPassword === confirmPassword;
  const resetValid =
    /^\d{6}$/.test(otpCode) && newPassword.length >= MIN_PASSWORD_LENGTH && passwordsMatch;

  const sendCode = async () => {
    setLoading(true);
    setError("");
    setInfo("");
    try {
      await authService.requestPasswordReset(email.trim());
      setStep("reset");
      setResendTimer(RESEND_COOLDOWN_SECONDS);
      setInfo(`If ${email.trim()} has an account, a 6-digit code is on its way. It expires in 10 minutes.`);
    } catch (err: unknown) {
      setError(errorMessage(err, "Could not send the code. Please try again."));
    } finally {
      setLoading(false);
    }
  };

  const handleEmailSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!emailValid || loading) return;
    await sendCode();
  };

  const handleResend = async () => {
    if (resendTimer > 0 || loading) return;
    setOtpCode("");
    await sendCode();
  };

  const handleResetSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!resetValid || loading) return;

    setLoading(true);
    setError("");
    try {
      await authService.resetPassword({ email: email.trim(), otpCode, newPassword });
      router.replace("/login?reason=password-reset");
    } catch (err: unknown) {
      setError(errorMessage(err, "Could not reset the password. Please try again."));
      setLoading(false);
    }
  };

  const switchEmail = () => {
    setStep("email");
    setOtpCode("");
    setNewPassword("");
    setConfirmPassword("");
    setError("");
    setInfo("");
    setResendTimer(0);
  };

  return (
    <div className="flex min-h-screen flex-col bg-white font-sans antialiased text-slate-800">
      <header className="flex w-full items-center justify-between px-6 py-5 md:px-[60px]">
        <div
          className="flex h-9 w-9 cursor-pointer items-center justify-center rounded-lg bg-black text-white"
          aria-label="Home"
          onClick={() => router.push("/")}
        >
          <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current">
            <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
          </svg>
        </div>
      </header>

      <main className="flex flex-1 flex-col items-center justify-center px-4 pb-20">
        <div className="w-full max-w-[430px]">
          <div className="relative rounded-[20px] border border-slate-100 bg-white p-8 px-9 shadow-[0_8px_40px_rgba(0,0,0,0.03)]">
            <h1
              className="mb-3 text-center font-serif text-[32px] font-normal tracking-tight text-[#111111]"
              style={{ fontFamily: "var(--app-font-serif)" }}
            >
              Reset your password
            </h1>
            <p className="mb-8 text-center text-[13px] text-slate-500">
              {step === "email"
                ? "Enter the email you sign in with. We will send you a 6-digit code."
                : "Enter the code from your email and choose a new password."}
            </p>

            {info && !error && (
              <div className="mb-5 rounded-xl bg-emerald-50 p-3.5 text-xs font-medium leading-5 text-emerald-700">
                {info}
              </div>
            )}

            {error && (
              <div className="mb-5 rounded-xl bg-red-50 p-3.5 text-xs font-medium leading-5 text-red-650">
                {error}
              </div>
            )}

            {step === "email" ? (
              <form onSubmit={handleEmailSubmit} className="space-y-5">
                <div>
                  <label htmlFor="email" className="mb-2 block text-[13px] font-semibold text-slate-500">
                    Your work email
                  </label>
                  <input
                    id="email"
                    type="email"
                    required
                    autoFocus
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="you@yourcompany.com"
                    className={inputClass}
                    disabled={loading}
                  />
                </div>

                <button type="submit" disabled={!emailValid || loading} className={primaryButtonClass(emailValid)}>
                  {loading ? "Sending..." : "Send code"}
                </button>
              </form>
            ) : (
              <form onSubmit={handleResetSubmit} className="space-y-5">
                <div>
                  <label htmlFor="otp" className="mb-2 block text-[13px] font-semibold text-slate-500">
                    6-digit code
                  </label>
                  <input
                    id="otp"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    autoFocus
                    maxLength={6}
                    value={otpCode}
                    onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
                    placeholder="123456"
                    className={`${inputClass} text-center tracking-[0.5em]`}
                    disabled={loading}
                  />
                  <div className="mt-2 flex items-center justify-between text-[12px]">
                    <button
                      type="button"
                      onClick={switchEmail}
                      className="text-slate-400 hover:text-slate-700"
                      disabled={loading}
                    >
                      Use another email
                    </button>
                    <button
                      type="button"
                      onClick={handleResend}
                      disabled={resendTimer > 0 || loading}
                      className={resendTimer > 0 ? "cursor-not-allowed text-slate-300" : "text-slate-500 hover:text-slate-800"}
                    >
                      {resendTimer > 0 ? `Resend code in ${resendTimer}s` : "Resend code"}
                    </button>
                  </div>
                </div>

                <div>
                  <label htmlFor="new-pass" className="mb-2 block text-[13px] font-semibold text-slate-500">
                    New password
                  </label>
                  <div className="relative">
                    <input
                      id="new-pass"
                      type={showPassword ? "text" : "password"}
                      autoComplete="new-password"
                      value={newPassword}
                      onChange={(e) => setNewPassword(e.target.value)}
                      placeholder={`At least ${MIN_PASSWORD_LENGTH} characters`}
                      className={`${inputClass} pr-16`}
                      disabled={loading}
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword(!showPassword)}
                      className="absolute right-3.5 top-1/2 -translate-y-1/2 text-[12px] text-slate-400 hover:text-slate-700"
                    >
                      {showPassword ? "Hide" : "Show"}
                    </button>
                  </div>
                </div>

                <div>
                  <label htmlFor="confirm-pass" className="mb-2 block text-[13px] font-semibold text-slate-500">
                    Confirm new password
                  </label>
                  <input
                    id="confirm-pass"
                    type={showPassword ? "text" : "password"}
                    autoComplete="new-password"
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    placeholder="Repeat the new password"
                    className={inputClass}
                    disabled={loading}
                  />
                  {confirmPassword && !passwordsMatch && (
                    <span className="mt-2 block text-[11px] text-red-500">Passwords do not match.</span>
                  )}
                </div>

                <button type="submit" disabled={!resetValid || loading} className={primaryButtonClass(resetValid)}>
                  {loading ? "Resetting..." : "Reset password"}
                </button>
              </form>
            )}

            <div className="mt-6 text-center">
              <a
                href="/login"
                onClick={(e) => {
                  e.preventDefault();
                  router.push("/login");
                }}
                className="text-xs text-slate-400 hover:text-slate-700 hover:underline"
              >
                Back to sign in
              </a>
            </div>
          </div>
        </div>
      </main>
    </div>
  );
}

export function ForgotPasswordPage() {
  return (
    <Suspense fallback={<div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center" }}>Đang tải...</div>}>
      <ForgotPasswordForm />
    </Suspense>
  );
}
