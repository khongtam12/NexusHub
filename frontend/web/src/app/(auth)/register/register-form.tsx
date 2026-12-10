"use client";

import { useState, useEffect, useRef } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import {
  AlertCircle,
  ArrowLeft,
  Building2,
  Check,
  CheckCircle2,
  Eye,
  EyeOff,
  Loader2,
  Mail,
  UserCheck,
} from "lucide-react";

import { NexusHubMark } from "@/components/shell/marketing-shell";
import { authService } from "@/services/auth.service";
import { apiClient, ApiError } from "@/services/api";
import { COMPANY_SIZE_OPTIONS } from "@/services/workspace.service";

const STEP_LABELS: Record<1 | 2 | 3 | 4 | 5, string> = {
  1: "Work email",
  2: "Account details",
  3: "Workspace name",
  4: "Team size",
  5: "Verify email",
};

const SUPPORTED_CHANNELS = [
  "Web Chat Widget",
  "Email & Auto-Reply",
  "Facebook Messenger",
  "Telegram Bot",
];

const inputBaseClass =
  "nexushub-light-input w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10";

export function RegisterForm() {
  const router = useRouter();
  const searchParams = useSearchParams();

  const inviteToken = searchParams.get("inviteToken") ?? "";
  const prefillEmail = searchParams.get("email") ?? "";

  // Onboarding steps:
  // 1: Work Email -> 2: Set up Account -> 3: Set up Workspace -> 4: Personalize -> 5: Verify Email & OTP
  const [step, setStep] = useState<1 | 2 | 3 | 4 | 5>(1);

  const [email, setEmail] = useState(prefillEmail);
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [companyName, setCompanyName] = useState("");
  const [companySize, setCompanySize] = useState(COMPANY_SIZE_OPTIONS[0].label);

  const [otpValues, setOtpValues] = useState<string[]>(Array(6).fill(""));
  const inputRefs = useRef<(HTMLInputElement | null)[]>([]);
  const verifyingOtp = useRef(false);

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [resendTimer, setResendTimer] = useState(60);

  const emailLocked = !!prefillEmail;

  useEffect(() => {
    if (step !== 5 || resendTimer === 0) {
      return;
    }

    const interval = setInterval(
      () => setResendTimer((prev) => prev - 1),
      1000,
    );
    return () => clearInterval(interval);
  }, [step, resendTimer]);

  const canResend = step === 5 && resendTimer === 0;
  const selectedOption =
    COMPANY_SIZE_OPTIONS.find((opt) => opt.label === companySize) ||
    COMPANY_SIZE_OPTIONS[0];

  const inviteHref = inviteToken
    ? `/accept-invite?${new URLSearchParams({ token: inviteToken, email })}`
    : null;
  const signInHref = inviteHref
    ? `/login?redirect=${encodeURIComponent(inviteHref)}`
    : "/login";

  const handleNextStep1 = (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.includes("@")) {
      setError("Please enter a valid work email address.");
      return;
    }
    setError("");
    setStep(2);
  };

  const handleNextStep2 = (e: React.FormEvent) => {
    e.preventDefault();
    if (!firstName.trim() || !lastName.trim() || password.length < 6) {
      setError(
        "Please enter your first name, last name, and a password of at least 6 characters.",
      );
      return;
    }
    setError("");
    setStep(3);
  };

  const handleNextStep3 = (e: React.FormEvent) => {
    e.preventDefault();
    if (!companyName.trim()) {
      setError("Please enter a workspace or company name.");
      return;
    }
    setError("");
    setStep(4);
  };

  const handleFinalRegister = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setLoading(true);
    setError("");

    try {
      await apiClient.post("/auth/register", {
        email,
        password,
        firstName,
        lastName,
        companyName,
        companySizeBand: selectedOption.value,
        expectedAgents: selectedOption.expectedAgents,
      });

      setStep(5);
      setResendTimer(60);
    } catch (err: unknown) {
      const msg =
        err instanceof ApiError
          ? err.message
          : err instanceof Error
            ? err.message
            : "Registration failed. Please try again.";
      setError(msg);
    } finally {
      setLoading(false);
    }
  };

  const handleResendOtp = async () => {
    if (!canResend || loading) return;
    setLoading(true);
    setError("");
    try {
      await apiClient.post("/auth/resend-otp", { email });
      setResendTimer(60);
    } catch (err: unknown) {
      const msg =
        err instanceof ApiError
          ? err.message
          : err instanceof Error
            ? err.message
            : "Could not resend verification code. Please try again.";
      setError(msg);
    } finally {
      setLoading(false);
    }
  };

  const handleOtpChange = (index: number, value: string) => {
    if (loading || verifyingOtp.current || !/^\d*$/.test(value)) return;
    const newOtp = [...otpValues];
    newOtp[index] = value.slice(-1);
    if (newOtp[index] === otpValues[index]) return;
    setOtpValues(newOtp);

    const code = newOtp.join("");
    if (code.length === 6) {
      void handleVerifyOtp(code);
    } else if (value && index < 5) {
      inputRefs.current[index + 1]?.focus();
    }
  };

  const handleOtpPaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const code = e.clipboardData.getData("text").replace(/\s/g, "");
    if (!/^\d{6}$/.test(code)) return;
    e.preventDefault();
    if (loading || verifyingOtp.current) return;
    setOtpValues(code.split(""));
    void handleVerifyOtp(code);
  };

  const handleKeyDown = (
    index: number,
    e: React.KeyboardEvent<HTMLInputElement>,
  ) => {
    if (e.key === "Backspace" && !otpValues[index] && index > 0) {
      inputRefs.current[index - 1]?.focus();
    }
  };

  const handleVerifyOtp = async (code = otpValues.join("")) => {
    if (!/^\d{6}$/.test(code) || loading || verifyingOtp.current) return;

    verifyingOtp.current = true;
    setLoading(true);
    setError("");

    try {
      await apiClient.post("/auth/verify-otp", {
        email,
        otpCode: code,
      });
    } catch (err: unknown) {
      let msg = "We couldn’t verify your email. Please try again.";
      if (err instanceof ApiError) {
        if (err.code === "INVALID_OTP") {
          msg = "This code is invalid, expired, or already used. Check your latest email. If you already verified your email, sign in instead.";
        } else if (err.code === "TOO_MANY_ATTEMPTS") {
          msg = "Too many incorrect codes. Please wait 15 minutes before trying again.";
        } else if (err.status === 429) {
          msg = err.retryAfterSeconds
            ? `Please wait ${err.retryAfterSeconds} seconds before trying again.`
            : "Please wait a moment before trying again.";
        }
      }
      setError(msg);
      verifyingOtp.current = false;
      setLoading(false);
      return;
    }

    // verify-otp already issued the session cookies; hydrate the UI without a second login.
    const user = await authService
      .getCurrentUser({ allowCachedOnError: false })
      .catch(() => null);
    router.replace(user ? (inviteHref ?? "/dashboard") : signInHref);
  };

  const fullNamePreview = [firstName.trim(), lastName.trim()]
    .filter(Boolean)
    .join(" ");

  return (
    <div className="flex min-h-screen flex-col justify-between bg-[#FAF9F6] px-5 py-6 font-sans antialiased text-stone-900 sm:px-10">
      <div className="mx-auto w-full max-w-5xl">
        <header className="flex items-center justify-between">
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

          <div className="flex items-center gap-2 text-xs text-stone-500">
            <span className="hidden sm:inline">Already registered?</span>
            <Link
              href={signInHref}
              className="rounded-full border border-stone-300 bg-white px-4 py-2 text-xs font-semibold text-stone-900 shadow-xs transition hover:border-stone-400 hover:bg-stone-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-stone-900"
            >
              Sign in
            </Link>
          </div>
        </header>

        {/* Progress bar */}
        <div className="mx-auto mt-6 max-w-5xl">
          <div className="mb-2 flex items-center justify-between text-xs">
            <span className="font-semibold text-stone-700">
              Step {step} of 5 &middot; {STEP_LABELS[step]}
            </span>
            <span className="text-stone-400">
              {Math.round((step / 5) * 100)}%
            </span>
          </div>
          <div className="h-1 w-full overflow-hidden rounded-full bg-stone-200">
            <div
              className="h-full rounded-full bg-[#0B0D12] transition-all duration-300 ease-out"
              style={{ width: `${(step / 5) * 100}%` }}
            />
          </div>
        </div>
      </div>

      <main className="mx-auto my-auto grid w-full max-w-5xl items-center gap-8 py-8 lg:grid-cols-[440px_1fr] lg:gap-12">
        <div className="w-full rounded-2xl border border-stone-200/90 bg-white p-7 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_32px_rgba(15,23,42,0.04)] sm:p-9">
            {inviteToken && (
              <div className="mb-5 flex items-start gap-2.5 rounded-xl border border-sky-200 bg-sky-50 p-3.5 text-xs leading-5 font-medium text-sky-800">
                <Mail
                  className="mt-0.5 h-4 w-4 shrink-0 text-sky-600"
                  aria-hidden="true"
                />
                <span>
                  You were invited to join a workspace. Complete registration to
                  accept.
                </span>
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

            {/* Step 1: Work Email */}
            {step === 1 && (
              <form onSubmit={handleNextStep1} className="space-y-5">
                <div>
                  <h1 className="text-[26px] font-semibold leading-tight tracking-tight text-slate-950">
                    Create your NexusHub workspace
                  </h1>
                  <p className="mt-1.5 text-sm text-slate-500">
                    Starts with a 14-day Essential plan trial. No credit card
                    needed.
                  </p>
                </div>

                <div>
                  <label
                    htmlFor="register-email"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    Work email
                  </label>
                  <input
                    id="register-email"
                    name="email"
                    type="email"
                    inputMode="email"
                    autoComplete="email"
                    value={email}
                    onChange={(e) => !emailLocked && setEmail(e.target.value)}
                    placeholder="name@company.com"
                    readOnly={emailLocked}
                    className={
                      emailLocked
                        ? "w-full cursor-not-allowed rounded-xl border border-sky-200 bg-sky-50 px-3.5 py-2.5 text-sm text-sky-900 outline-none"
                        : inputBaseClass
                    }
                    required
                  />
                  {emailLocked && (
                    <span className="mt-1.5 block text-xs text-sky-700">
                      Email is locked to match your workspace invitation.
                    </span>
                  )}
                </div>

                <button
                  type="submit"
                  className="w-full cursor-pointer rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-950"
                >
                  Continue
                </button>

                <p className="pt-1 text-center text-xs text-slate-500">
                  Prefer Google Sign-In?{" "}
                  <Link
                    href={signInHref}
                    className="font-semibold text-slate-900 underline-offset-2 hover:underline"
                  >
                    Sign in with Google
                  </Link>
                </p>
              </form>
            )}

            {/* Step 2: Set Up Account */}
            {step === 2 && (
              <form onSubmit={handleNextStep2} className="space-y-5">
                <div>
                  <button
                    type="button"
                    onClick={() => {
                      setError("");
                      setStep(1);
                    }}
                    className="mb-3 inline-flex cursor-pointer items-center gap-1 text-xs font-medium text-slate-500 transition hover:text-slate-900"
                  >
                    <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                    Back
                  </button>
                  <h1 className="text-[26px] font-semibold leading-tight tracking-tight text-slate-950">
                    Set up your account
                  </h1>
                  <p className="mt-1.5 text-sm text-slate-500">
                    Create your login details for{" "}
                    <span className="font-medium text-slate-800">{email}</span>.
                  </p>
                </div>

                <div className="space-y-4">
                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <div>
                      <label
                        htmlFor="first-name"
                        className="mb-1.5 block text-[13px] font-medium text-slate-700"
                      >
                        First name
                      </label>
                      <input
                        id="first-name"
                        name="given-name"
                        type="text"
                        autoComplete="given-name"
                        value={firstName}
                        onChange={(e) => setFirstName(e.target.value)}
                        placeholder="An"
                        className={inputBaseClass}
                        required
                      />
                    </div>
                    <div>
                      <label
                        htmlFor="last-name"
                        className="mb-1.5 block text-[13px] font-medium text-slate-700"
                      >
                        Last name
                      </label>
                      <input
                        id="last-name"
                        name="family-name"
                        type="text"
                        autoComplete="family-name"
                        value={lastName}
                        onChange={(e) => setLastName(e.target.value)}
                        placeholder="Nguyen"
                        className={inputBaseClass}
                        required
                      />
                    </div>
                  </div>

                  <div>
                    <label
                      htmlFor="register-password"
                      className="mb-1.5 block text-[13px] font-medium text-slate-700"
                    >
                      Password
                    </label>
                    <div className="relative">
                      <input
                        id="register-password"
                        name="new-password"
                        type={showPassword ? "text" : "password"}
                        autoComplete="new-password"
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        placeholder="Create a password"
                        className={`${inputBaseClass} pr-11`}
                        required
                      />
                      <button
                        type="button"
                        onClick={() => setShowPassword(!showPassword)}
                        aria-label={
                          showPassword ? "Hide password" : "Show password"
                        }
                        aria-pressed={showPassword}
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
                      At least 6 characters.
                    </p>
                  </div>
                </div>

                <button
                  type="submit"
                  className="w-full cursor-pointer rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black"
                >
                  Continue
                </button>
              </form>
            )}

            {/* Step 3: Set Up Workspace */}
            {step === 3 && (
              <form onSubmit={handleNextStep3} className="space-y-5">
                <div>
                  <button
                    type="button"
                    onClick={() => {
                      setError("");
                      setStep(2);
                    }}
                    className="mb-3 inline-flex cursor-pointer items-center gap-1 text-xs font-medium text-slate-500 transition hover:text-slate-900"
                  >
                    <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                    Back
                  </button>
                  <h1 className="text-[26px] font-semibold leading-tight tracking-tight text-slate-950">
                    Name your workspace
                  </h1>
                  <p className="mt-1.5 text-sm text-slate-500">
                    Shown on your Help Center and customer chat surfaces. You
                    can change this later in settings.
                  </p>
                </div>

                <div>
                  <label
                    htmlFor="company-name"
                    className="mb-1.5 block text-[13px] font-medium text-slate-700"
                  >
                    Company or workspace name
                  </label>
                  <input
                    id="company-name"
                    name="organization"
                    type="text"
                    autoComplete="organization"
                    value={companyName}
                    onChange={(e) => setCompanyName(e.target.value)}
                    placeholder="Acme Support"
                    className={inputBaseClass}
                    required
                  />
                </div>

                <button
                  type="submit"
                  className="w-full cursor-pointer rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black"
                >
                  Continue
                </button>
              </form>
            )}

            {/* Step 4: Personalize Setup */}
            {step === 4 && (
              <form onSubmit={handleFinalRegister} className="space-y-5">
                <div>
                  <button
                    type="button"
                    onClick={() => {
                      setError("");
                      setStep(3);
                    }}
                    className="mb-3 inline-flex cursor-pointer items-center gap-1 text-xs font-medium text-slate-500 transition hover:text-slate-900"
                  >
                    <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                    Back
                  </button>
                  <h1 className="text-[26px] font-semibold leading-tight tracking-tight text-slate-950">
                    Select company size
                  </h1>
                  <p className="mt-1.5 text-sm text-slate-500">
                    Helps tailor default workspace settings when your
                    environment is provisioned.
                  </p>
                </div>

                <div className="space-y-2">
                  <span className="block text-[13px] font-medium text-slate-700">
                    Team size
                  </span>
                  <div className="space-y-2">
                    {COMPANY_SIZE_OPTIONS.map((opt) => {
                      const active = companySize === opt.label;
                      return (
                        <label
                          key={opt.label}
                          className={`flex cursor-pointer items-center justify-between rounded-xl border px-3.5 py-2.5 text-sm font-medium transition ${
                            active
                              ? "border-slate-950 bg-slate-50 text-slate-950 ring-1 ring-slate-950"
                              : "border-slate-200 text-slate-700 hover:border-slate-300 hover:bg-slate-50/60"
                          }`}
                        >
                          <div className="flex items-center gap-3">
                            <input
                              type="radio"
                              name="companySize"
                              value={opt.label}
                              checked={active}
                              onChange={() => setCompanySize(opt.label)}
                              className="h-4 w-4 accent-[#0B0D12]"
                            />
                            <span>{opt.label}</span>
                          </div>
                          {active && (
                            <Check
                              className="h-4 w-4 text-slate-900"
                              aria-hidden="true"
                            />
                          )}
                        </label>
                      );
                    })}
                  </div>
                  <p className="pt-1 text-xs text-slate-500">
                    Used for initial setup defaults only. Actual teammate limits
                    follow your subscription plan.
                  </p>
                </div>

                <button
                  type="submit"
                  disabled={loading}
                  className="flex w-full cursor-pointer items-center justify-center gap-2 rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black disabled:cursor-wait disabled:opacity-70"
                >
                  {loading && (
                    <Loader2
                      className="h-4 w-4 animate-spin"
                      aria-hidden="true"
                    />
                  )}
                  <span>
                    {loading ? "Creating workspace..." : "Start 14-day trial"}
                  </span>
                </button>
              </form>
            )}

            {/* Step 5: Verify Email & OTP */}
            {step === 5 && (
              <div className="space-y-5">
                <div>
                  <h1 className="text-[26px] font-semibold leading-tight tracking-tight text-slate-950">
                    Verify your email
                  </h1>
                  <p className="mt-1.5 text-sm text-slate-500">
                    We sent a 6-digit verification code to{" "}
                    <span className="font-semibold text-slate-900">
                      {email}
                    </span>
                    .
                  </p>
                  <p className="mt-1.5 text-xs text-slate-400">
                    Already registered with this email? No new code is sent.{" "}
                    <Link
                      href="/login"
                      className="font-medium text-slate-700 underline underline-offset-2"
                    >
                      Sign in instead
                    </Link>
                  </p>
                </div>

                <div className="grid grid-cols-2 gap-2.5 text-xs font-medium">
                  <a
                    href="https://mail.google.com"
                    target="_blank"
                    rel="noreferrer"
                    className="flex items-center justify-center gap-2 rounded-xl border border-slate-200 bg-white py-2.5 text-slate-700 transition hover:border-slate-300 hover:bg-slate-50"
                  >
                    <Mail
                      className="h-3.5 w-3.5 text-slate-500"
                      aria-hidden="true"
                    />
                    Open Gmail
                  </a>
                  <a
                    href="https://outlook.live.com"
                    target="_blank"
                    rel="noreferrer"
                    className="flex items-center justify-center gap-2 rounded-xl border border-slate-200 bg-white py-2.5 text-slate-700 transition hover:border-slate-300 hover:bg-slate-50"
                  >
                    <Mail
                      className="h-3.5 w-3.5 text-slate-500"
                      aria-hidden="true"
                    />
                    Open Outlook
                  </a>
                </div>

                <div>
                  <label className="mb-2 block text-[13px] font-medium text-slate-700">
                    6-digit verification code
                  </label>
                  <div className="flex justify-between gap-2">
                    {otpValues.map((digit, idx) => (
                      <input
                        key={idx}
                        ref={(el) => {
                          inputRefs.current[idx] = el;
                        }}
                        type="text"
                        inputMode="numeric"
                        autoComplete={idx === 0 ? "one-time-code" : "off"}
                        aria-label={`Verification digit ${idx + 1}`}
                        maxLength={1}
                        value={digit}
                        readOnly={loading}
                        onChange={(e) => handleOtpChange(idx, e.target.value)}
                        onPaste={handleOtpPaste}
                        onKeyDown={(e) => handleKeyDown(idx, e)}
                        className="h-12 w-full rounded-xl border border-slate-300 bg-white text-center font-mono text-lg font-semibold text-slate-950 outline-none transition focus:border-slate-950 focus:ring-2 focus:ring-slate-900/10"
                      />
                    ))}
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() => handleVerifyOtp()}
                  disabled={otpValues.join("").length !== 6 || loading}
                  className="flex w-full cursor-pointer items-center justify-center gap-2 rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black disabled:cursor-not-allowed disabled:bg-slate-200 disabled:text-slate-500"
                >
                  {loading && (
                    <Loader2
                      className="h-4 w-4 animate-spin"
                      aria-hidden="true"
                    />
                  )}
                  <span>{loading ? "Verifying..." : "Verify & finish"}</span>
                </button>

                <div className="text-center text-xs text-slate-500">
                  Didn&apos;t receive the code?{" "}
                  {canResend ? (
                    <button
                      type="button"
                      onClick={handleResendOtp}
                      disabled={loading}
                      className="cursor-pointer font-semibold text-slate-950 underline underline-offset-2 disabled:opacity-50"
                    >
                      Resend code
                    </button>
                  ) : (
                    <span>
                      Resend available in{" "}
                      <b className="text-slate-700">{resendTimer}s</b>
                    </span>
                  )}
                </div>
              </div>
            )}
        </div>

        {/* Right Column: Soft Warm Support Workspace Preview */}
        <aside className="hidden flex-col justify-between rounded-2xl border border-stone-200/80 bg-[#F4F1EA] p-7 text-stone-800 lg:flex xl:p-8">
          <div className="flex items-center justify-between text-xs text-stone-500">
            <span className="font-medium text-stone-700">
              Workspace setup
            </span>
            <span className="rounded-full border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-[11px] font-medium text-emerald-700">
              Essential &middot; 14-day free trial
            </span>
          </div>

          <div className="my-8">
            {step === 1 && (
              <div>
                <h2 className="text-2xl font-semibold leading-snug tracking-tight text-stone-900">
                  Support customers in one calm workspace.
                </h2>
                <p className="mt-3 text-sm leading-6 text-stone-600">
                  Start with a 14-day free trial to connect your team&apos;s channels, add help articles, and preview Fin AI replies with no credit card required.
                </p>

                <div className="mt-6 rounded-xl border border-stone-200/90 bg-white p-5">
                  <p className="text-xs font-semibold text-stone-700">
                    Channels ready to connect
                  </p>
                  <div className="mt-3 grid grid-cols-2 gap-2.5">
                    {SUPPORTED_CHANNELS.map((channel) => (
                      <div
                        key={channel}
                        className="flex items-center gap-2 rounded-lg border border-stone-200/80 bg-[#FAF9F6] px-3 py-2 text-xs text-stone-700"
                      >
                        <CheckCircle2
                          className="h-3.5 w-3.5 shrink-0 text-emerald-600"
                          aria-hidden="true"
                        />
                        <span>{channel}</span>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            )}

            {(step === 2 || step === 3 || step === 4) && (
              <div className="rounded-xl border border-stone-200/90 bg-white p-6">
                <div className="flex items-center justify-between border-b border-stone-100 pb-4">
                  <div className="flex items-center gap-3">
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg border border-stone-200 bg-[#FAF9F6] text-stone-700">
                      <Building2 className="h-4 w-4" aria-hidden="true" />
                    </div>
                    <div>
                      <p className="text-sm font-semibold text-stone-900">
                        {companyName.trim() || "Your support workspace"}
                      </p>
                      <p className="text-xs text-stone-500">
                        Essential plan &middot; 14-day free trial
                      </p>
                    </div>
                  </div>
                  <span className="rounded-full border border-stone-200 bg-[#FAF9F6] px-2.5 py-1 text-[11px] font-medium text-stone-600">
                    Step {step} / 5
                  </span>
                </div>

                <dl className="mt-4 space-y-2.5 text-xs">
                  <div className="flex items-center justify-between rounded-lg border border-stone-100 bg-[#FAF9F6] px-3.5 py-2.5">
                    <dt className="text-stone-500">Account name</dt>
                    <dd className="font-medium text-stone-900">
                      {fullNamePreview || "Pending name"}
                    </dd>
                  </div>
                  <div className="flex items-center justify-between rounded-lg border border-stone-100 bg-[#FAF9F6] px-3.5 py-2.5">
                    <dt className="text-stone-500">Sign-in email</dt>
                    <dd className="font-medium text-stone-800">{email || "—"}</dd>
                  </div>
                  <div className="flex items-center justify-between rounded-lg border border-stone-100 bg-[#FAF9F6] px-3.5 py-2.5">
                    <dt className="text-stone-500">Team size</dt>
                    <dd className="font-medium text-stone-900">
                      {selectedOption.label}
                    </dd>
                  </div>
                </dl>

                <div className="mt-5 border-t border-stone-100 pt-4">
                  <p className="text-xs font-medium text-stone-700">
                    Setup progress
                  </p>
                  <ul className="mt-2.5 space-y-2 text-xs text-stone-500">
                    <li className="flex items-center gap-2">
                      <CheckCircle2
                        className="h-3.5 w-3.5 text-emerald-600"
                        aria-hidden="true"
                      />
                      <span className="text-stone-700">Work email confirmed ({email})</span>
                    </li>
                    <li className="flex items-center gap-2">
                      <CheckCircle2
                        className={`h-3.5 w-3.5 ${step >= 3 ? "text-emerald-600" : "text-stone-300"}`}
                        aria-hidden="true"
                      />
                      <span className={step >= 3 ? "text-stone-700" : ""}>
                        Login details prepared
                      </span>
                    </li>
                    <li className="flex items-center gap-2">
                      <CheckCircle2
                        className={`h-3.5 w-3.5 ${step >= 4 ? "text-emerald-600" : "text-stone-300"}`}
                        aria-hidden="true"
                      />
                      <span className={step >= 4 ? "text-stone-700" : ""}>
                        Verify 6-digit email code next
                      </span>
                    </li>
                  </ul>
                </div>
              </div>
            )}

            {step === 5 && (
              <div className="rounded-xl border border-stone-200/90 bg-white p-6">
                <div className="flex items-center gap-3 border-b border-stone-100 pb-4">
                  <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-emerald-50 text-emerald-600">
                    <UserCheck className="h-5 w-5" aria-hidden="true" />
                  </div>
                  <div>
                    <p className="text-sm font-semibold text-stone-900">
                      Almost ready
                    </p>
                    <p className="text-xs text-stone-500">
                      Confirm your 6-digit email code
                    </p>
                  </div>
                </div>

                <div className="mt-4 space-y-3 text-xs leading-5 text-stone-600">
                  <div className="rounded-lg border border-stone-100 bg-[#FAF9F6] p-3.5">
                    <p className="font-medium text-stone-900">1. Check your inbox</p>
                    <p className="mt-1 text-stone-600">
                      We sent a 6-digit code to{" "}
                      <span className="font-medium text-stone-900">{email}</span>. Delivery
                      usually takes under a minute.
                    </p>
                  </div>
                  <div className="rounded-lg border border-stone-100 bg-[#FAF9F6] p-3.5">
                    <p className="font-medium text-stone-900">2. Automatic sign-in</p>
                    <p className="mt-1 text-stone-600">
                      Once verified, you will go straight into{" "}
                      <span className="font-medium text-stone-900">
                        {companyName.trim() || "your workspace"}
                      </span>
                      .
                    </p>
                  </div>
                </div>
              </div>
            )}
          </div>

          <div className="flex items-center justify-between border-t border-stone-200/80 pt-4 text-xs text-stone-500">
            <span>Guided 5-step workspace setup</span>
            <span>No credit card required</span>
          </div>
        </aside>
      </main>

      <footer className="mx-auto flex w-full max-w-5xl items-center justify-between text-xs text-stone-400">
        <span>&copy; {new Date().getFullYear()} NexusHub</span>
        <Link href="/forgot-password" className="hover:text-stone-600">
          Trouble signing in?
        </Link>
      </footer>
    </div>
  );
}
