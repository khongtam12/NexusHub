"use client";

import { Suspense, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  Eye,
  EyeOff,
  KeyRound,
  Loader2,
} from "lucide-react";

import { NexusHubMark } from "@/components/shell/marketing-shell";
import { authService } from "@/services/auth.service";
import { ApiError } from "@/services/api";

const RESEND_COOLDOWN_SECONDS = 60;
const MIN_PASSWORD_LENGTH = 8;

type Step = "email" | "reset";

function errorMessage(err: unknown, fallback: string): string {
  if (err instanceof ApiError || err instanceof Error) {
    return err.message || fallback;
  }
  return fallback;
}

const inputBaseClass =
  "nexushub-light-input w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10";

function primaryButtonClass(enabled: boolean): string {
  return [
    "mt-2 flex w-full items-center justify-center gap-2 rounded-full px-5 py-3.5 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-950",
    enabled
      ? "cursor-pointer bg-[#0B0D12] text-white shadow-xs hover:bg-[#1C222E] active:bg-black"
      : "cursor-not-allowed bg-slate-200 text-slate-500",
  ].join(" ");
}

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
    const interval = setInterval(
      () => setResendTimer((prev) => Math.max(prev - 1, 0)),
      1000,
    );
    return () => clearInterval(interval);
  }, [step, resendTimer]);

  const emailValid = email.includes("@");
  const passwordsMatch = newPassword === confirmPassword;
  const resetValid =
    /^\d{6}$/.test(otpCode) &&
    newPassword.length >= MIN_PASSWORD_LENGTH &&
    passwordsMatch;

  const sendCode = async () => {
    setLoading(true);
    setError("");
    setInfo("");
    try {
      await authService.requestPasswordReset(email.trim());
      setStep("reset");
      setResendTimer(RESEND_COOLDOWN_SECONDS);
      setInfo(
        `If ${email.trim()} has an account, a 6-digit code is on its way. It expires in 10 minutes.`,
      );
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
      await authService.resetPassword({
        email: email.trim(),
        otpCode,
        newPassword,
      });
      router.replace("/login?reason=password-reset");
    } catch (err: unknown) {
      setError(
        errorMessage(err, "Could not reset the password. Please try again."),
      );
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
    <div className="flex min-h-screen flex-col justify-between bg-[#FAF9F6] px-5 py-6 font-sans antialiased text-stone-900 sm:px-10">
      <header className="mx-auto flex w-full max-w-5xl items-center justify-between">
        <div className="flex items-center gap-4">
          <Link
            href="/"
            className="inline-flex items-center gap-2.5 rounded-lg text-stone-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-stone-900"
          >
            <NexusHubMark />
            <span>
              <span className="block text-sm font-semibold tracking-tight text-stone-950">
                NexusHub
              </span>
              <span className="block text-[11px] text-stone-500">
                Customer support workspace
              </span>
            </span>
          </Link>
          <Link
            href="/"
            className="hidden items-center gap-1.5 rounded-md border-l border-stone-200 pl-4 text-xs font-medium text-stone-500 transition hover:text-stone-900 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-stone-900 sm:inline-flex"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            Back to home
          </Link>
        </div>

        <Link
          href="/login"
          className="rounded-full border border-stone-300 bg-white px-4 py-2 text-xs font-semibold text-stone-900 shadow-xs transition hover:border-stone-400 hover:bg-stone-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-stone-900"
        >
          Sign in
        </Link>
      </header>

      <main className="my-auto flex w-full justify-center py-8">
        <div className="w-full max-w-[420px] rounded-2xl border border-stone-200/90 bg-white p-7 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_32px_rgba(15,23,42,0.04)] sm:p-9">
            <div className="mb-6">
              <div className="mb-3 inline-flex items-center gap-1.5 rounded-md bg-slate-100 px-2.5 py-1 text-[11px] font-medium text-slate-600">
                <KeyRound
                  className="h-3 w-3 text-slate-500"
                  aria-hidden="true"
                />
                <span>
                  {step === "email"
                    ? "Step 1 of 2 · Account lookup"
                    : "Step 2 of 2 · Verify & reset"}
                </span>
              </div>
              <h1 className="text-[26px] font-semibold tracking-tight text-slate-950">
                Reset your password
              </h1>
              <p className="mt-1.5 text-sm text-slate-500">
                {step === "email"
                  ? "Enter the work email you sign in with. We will send you a 6-digit code."
                  : "Enter the 6-digit code from your email and choose a new password."}
              </p>
            </div>

            {info && !error && (
              <div
                role="status"
                className="mb-5 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 p-3.5 text-xs leading-5 font-medium text-emerald-800"
              >
                <CheckCircle2
                  className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600"
                  aria-hidden="true"
                />
                <span>{info}</span>
              </div>
            )}

            {error && (
              <div
                role="alert"
                className="mb-5 flex items-start gap-2.5 rounded-xl border border-red-200 bg-red-50 p-3.5 text-xs leading-5 font-medium text-red-700"
              >
                <AlertCircle
                  className="mt-0.5 h-4 w-4 shrink-0 text-red-600"
                  aria-hidden="true"
                />
                <span>{error}</span>
              </div>
            )}

            {step === "email" ? (
              <form onSubmit={handleEmailSubmit} className="space-y-4">
                <div>
                  <label
                    htmlFor="email"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    Work email
                  </label>
                  <input
                    id="email"
                    name="email"
                    type="email"
                    inputMode="email"
                    autoComplete="email"
                    required
                    autoFocus
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="name@company.com"
                    className={inputBaseClass}
                    disabled={loading}
                  />
                </div>

                <button
                  type="submit"
                  disabled={!emailValid || loading}
                  className={primaryButtonClass(emailValid && !loading)}
                >
                  {loading && (
                    <Loader2
                      className="h-4 w-4 animate-spin"
                      aria-hidden="true"
                    />
                  )}
                  <span>{loading ? "Sending..." : "Send code"}</span>
                </button>
              </form>
            ) : (
              <form onSubmit={handleResetSubmit} className="space-y-4">
                <div>
                  <label
                    htmlFor="otp"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    6-digit verification code
                  </label>
                  <input
                    id="otp"
                    name="otpCode"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    autoFocus
                    maxLength={6}
                    value={otpCode}
                    onChange={(e) =>
                      setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6))
                    }
                    placeholder="000000"
                    className={`${inputBaseClass} text-center font-mono text-base font-semibold tracking-[0.45em]`}
                    disabled={loading}
                  />
                  <div className="mt-2 flex items-center justify-between text-xs">
                    <button
                      type="button"
                      onClick={switchEmail}
                      className="cursor-pointer font-medium text-slate-600 hover:text-slate-900 hover:underline disabled:opacity-50"
                      disabled={loading}
                    >
                      Use another email
                    </button>
                    <button
                      type="button"
                      onClick={handleResend}
                      disabled={resendTimer > 0 || loading}
                      className={
                        resendTimer > 0
                          ? "cursor-not-allowed text-slate-400"
                          : "cursor-pointer font-medium text-slate-700 hover:text-slate-950 hover:underline"
                      }
                    >
                      {resendTimer > 0
                        ? `Resend code in ${resendTimer}s`
                        : "Resend code"}
                    </button>
                  </div>
                </div>

                <div>
                  <label
                    htmlFor="new-pass"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    New password
                  </label>
                  <div className="relative">
                    <input
                      id="new-pass"
                      name="newPassword"
                      type={showPassword ? "text" : "password"}
                      autoComplete="new-password"
                      value={newPassword}
                      onChange={(e) => setNewPassword(e.target.value)}
                      placeholder={`At least ${MIN_PASSWORD_LENGTH} characters`}
                      className={`${inputBaseClass} pr-11`}
                      disabled={loading}
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword(!showPassword)}
                      aria-label={
                        showPassword ? "Hide password" : "Show password"
                      }
                      aria-pressed={showPassword}
                      disabled={loading}
                      className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-slate-400 transition hover:text-slate-700"
                    >
                      {showPassword ? (
                        <EyeOff className="h-4 w-4" aria-hidden="true" />
                      ) : (
                        <Eye className="h-4 w-4" aria-hidden="true" />
                      )}
                    </button>
                  </div>
                  <p className="mt-1.5 text-xs text-slate-500">
                    Minimum {MIN_PASSWORD_LENGTH} characters.
                  </p>
                </div>

                <div>
                  <label
                    htmlFor="confirm-pass"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    Confirm new password
                  </label>
                  <input
                    id="confirm-pass"
                    name="confirmPassword"
                    type={showPassword ? "text" : "password"}
                    autoComplete="new-password"
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    placeholder="Repeat the new password"
                    aria-invalid={Boolean(confirmPassword && !passwordsMatch)}
                    className={[
                      inputBaseClass,
                      confirmPassword && !passwordsMatch
                        ? "border-red-500 focus:border-red-600 focus:ring-red-500/15"
                        : "",
                    ].join(" ")}
                    disabled={loading}
                  />
                  {confirmPassword && !passwordsMatch && (
                    <p
                      role="alert"
                      className="mt-1.5 text-xs font-medium text-red-600"
                    >
                      Passwords do not match.
                    </p>
                  )}
                </div>

                <button
                  type="submit"
                  disabled={!resetValid || loading}
                  className={primaryButtonClass(resetValid && !loading)}
                >
                  {loading && (
                    <Loader2
                      className="h-4 w-4 animate-spin"
                      aria-hidden="true"
                    />
                  )}
                  <span>{loading ? "Resetting..." : "Reset password"}</span>
                </button>
              </form>
            )}

            <p className="mt-6 text-center text-xs text-slate-500">
              Remembered your password?{" "}
              <Link
                href="/login"
                className="font-semibold text-slate-900 underline-offset-2 hover:underline"
              >
                Back to sign in
              </Link>
            </p>
          </div>
      </main>

      <footer className="mx-auto flex w-full max-w-5xl items-center justify-between text-xs text-stone-400">
        <span>&copy; {new Date().getFullYear()} NexusHub</span>
        <span>Verification codes expire after 10 minutes.</span>
      </footer>
    </div>
  );
}

export function ForgotPasswordPage() {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center bg-[#FAF9F6] text-sm font-medium text-stone-600">
          Loading password reset...
        </div>
      }
    >
      <ForgotPasswordForm />
    </Suspense>
  );
}
