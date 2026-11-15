"use client";

import { useState, useEffect, useRef } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { authService } from "@/services/auth.service";
import { membershipService } from "@/services/membership.service";
import { apiClient, ApiError } from "@/services/api";
import { COMPANY_SIZE_OPTIONS } from "@/services/workspace.service";

// Thương hiệu đối tác tin dùng (Dành cho Cột Phải - Bước 1)
const TRUSTED_LOGOS = [
    "ANTHROPIC",
    "RIOT GAMES",
    "ATLASSIAN",
    "miro",
    "Vanta",
    "synthesia",
    "Polymarket",
    "RB2B",
    "clay",
];

export function RegisterForm() {
    const router = useRouter();
    const searchParams = useSearchParams();

    // Đọc params từ URL
    const inviteToken = searchParams.get("inviteToken") ?? "";
    const prefillEmail = searchParams.get("email") ?? "";

    // Quản lý các bước Onboarding phong cách Intercom:
    // 1: Work Email -> 2: Set up Account -> 3: Set up Workspace -> 4: Personalize -> 5: Verify Email & OTP
    const [step, setStep] = useState<1 | 2 | 3 | 4 | 5>(1);

    // Form inputs state
    const [email, setEmail] = useState(prefillEmail);
    const [firstName, setFirstName] = useState("");
    const [lastName, setLastName] = useState("");
    const [password, setPassword] = useState("");
    const [showPassword, setShowPassword] = useState(false);
    const [companyName, setCompanyName] = useState("");
    const [companySize, setCompanySize] = useState(COMPANY_SIZE_OPTIONS[0].label);

    // OTP 6 chữ số state
    const [otpValues, setOtpValues] = useState<string[]>(Array(6).fill(""));
    const inputRefs = useRef<(HTMLInputElement | null)[]>([]);

    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [acceptingInvite, setAcceptingInvite] = useState(false);

    // Đồng hồ đếm ngược gửi lại OTP (60s)
    const [resendTimer, setResendTimer] = useState(60);

    const emailLocked = !!prefillEmail;

    useEffect(() => {
        if (step !== 5 || resendTimer === 0) {
            return;
        }

        const interval = setInterval(() => setResendTimer((prev) => prev - 1), 1000);
        return () => clearInterval(interval);
    }, [step, resendTimer]);

    const canResend = step === 5 && resendTimer === 0;

    // ------------ XỬ LÝ CHUYỂN BƯỚC ------------
    const handleNextStep1 = (e: React.FormEvent) => {
        e.preventDefault();
        if (!email.includes("@")) {
            setError("Vui lòng nhập Email công việc hợp lệ.");
            return;
        }
        setError("");
        setStep(2);
    };

    const handleNextStep2 = (e: React.FormEvent) => {
        e.preventDefault();
        if (!firstName.trim() || !lastName.trim() || password.length < 6) {
            setError("Vui lòng điền Họ, Tên và Mật khẩu tối thiểu 6 ký tự.");
            return;
        }
        setError("");
        setStep(3);
    };

    const handleNextStep3 = (e: React.FormEvent) => {
        e.preventDefault();
        if (!companyName.trim()) {
            setError("Vui lòng nhập tên Workspace / Công ty.");
            return;
        }
        setError("");
        setStep(4);
    };

    // ------------ BƯỚC 4: ĐĂNG KÝ VÀ TẠO WORKSPACE ------------
    const handleFinalRegister = async (e?: React.FormEvent) => {
        if (e) e.preventDefault();
        setLoading(true);
        setError("");

        const selectedOption =
            COMPANY_SIZE_OPTIONS.find((opt) => opt.label === companySize) || COMPANY_SIZE_OPTIONS[0];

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

            // Chuyển sang Bước 5: Nhập mã OTP
            setStep(5);
            setResendTimer(60);
        } catch (err: unknown) {
            const msg =
                err instanceof ApiError
                    ? err.message
                    : err instanceof Error
                        ? err.message
                        : "Đăng ký thất bại. Vui lòng thử lại.";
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
                        : "Gửi lại mã OTP thất bại";
            setError(msg);
        } finally {
            setLoading(false);
        }
    };

    // ------------ BƯỚC 5: XÁC THỰC MÃ OTP ------------
    const handleOtpChange = (index: number, value: string) => {
        if (!/^\d*$/.test(value)) return;
        const newOtp = [...otpValues];
        newOtp[index] = value.slice(-1);
        setOtpValues(newOtp);

        if (value && index < 5) {
            inputRefs.current[index + 1]?.focus();
        }

        // Tự động submit khi nhập đủ 6 chữ số
        if (newOtp.every((v) => v !== "")) {
            handleVerifyOtp(newOtp.join(""));
        }
    };

    const handleKeyDown = (index: number, e: React.KeyboardEvent<HTMLInputElement>) => {
        if (e.key === "Backspace" && !otpValues[index] && index > 0) {
            inputRefs.current[index - 1]?.focus();
        }
    };

    const handleVerifyOtp = async (otpCodeStr?: string) => {
        const code = otpCodeStr || otpValues.join("");
        if (code.length !== 6 || loading) return;

        setLoading(true);
        setError("");

        try {
            await apiClient.post("/auth/verify-otp", {
                email,
                otpCode: code,
            });

            // Tự động đăng nhập sau khi xác thực thành công
            await authService.login({ email, password });

            // Nếu có Lời mời tham gia Workspace -> Tự động Chấp nhận
            if (inviteToken) {
                setAcceptingInvite(true);
                try {
                    await membershipService.acceptInvitation(inviteToken);
                } catch (acceptErr) {
                    console.warn("Accept invitation failed after OTP verification:", acceptErr);
                }
            }

            // Hoàn tất -> Vào thẳng Dashboard
            router.replace("/dashboard");
        } catch (err: unknown) {
            const msg =
                err instanceof ApiError
                    ? err.message
                    : err instanceof Error
                        ? err.message
                        : "Xác thực OTP thất bại";
            setError(msg);
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="flex min-h-screen flex-col bg-[#FAF9F6] font-sans text-slate-900 antialiased">
            {/* Header Phong cách Intercom */}
            <header className="flex w-full items-center justify-between border-b border-slate-200/60 bg-white px-8 py-4">
                <div className="flex items-center gap-3 cursor-pointer"
                    onClick={() => router.push("/")}
                >
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-black text-white shadow-sm">
                        <svg viewBox="0 0 32 32" className="h-5 w-5 fill-current">
                            <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
                        </svg>
                    </div>
                    <span className="font-semibold text-slate-900 text-[16px]">NexusHub</span>
                </div>

                <button
                    onClick={() =>
                        router.push(
                            inviteToken
                                ? `/login?redirect=${encodeURIComponent(`/accept-invite?token=${inviteToken}`)}`
                                : "/login"
                        )
                    }
                    className="rounded-lg border border-slate-300 bg-white px-4 py-1.5 text-[13px] font-medium text-slate-800 shadow-sm transition hover:bg-slate-50"
                >
                    Sign in
                </button>
            </header>

            {/* Thanh Tiến Trình (Progress Indicator Bar) */}
            <div className="h-1 w-full bg-slate-100">
                <div
                    className="h-full bg-black transition-all duration-500 ease-out"
                    style={{ width: `${(step / 5) * 100}%` }}
                />
            </div>

            {/* Main Content Split (2 Cột Intercom) */}
            <main className="flex flex-1 items-center justify-center px-6 py-12">
                <div className="grid w-full max-w-[1100px] grid-cols-1 items-center gap-12 lg:grid-cols-12">

                    {/* CỘT TRÁI: KHUNG ĐĂNG KÝ VÀ FORM CÁC BƯỚC */}
                    <div className="lg:col-span-6 flex justify-center">
                        <div className="w-full max-w-[440px] rounded-[24px] border border-slate-200/80 bg-white p-8 shadow-[0_8px_30px_rgba(0,0,0,0.03)]">

                            {/* Banner Lời mời */}
                            {inviteToken && (
                                <div className="mb-5 rounded-xl bg-indigo-50 border border-indigo-100 p-3.5 text-[12px] text-indigo-700 font-medium text-center">
                                    📩 Bạn nhận được lời mời tham gia workspace. Hoàn tất đăng ký để tiếp tục.
                                </div>
                            )}

                            {acceptingInvite && (
                                <div className="mb-5 rounded-xl bg-indigo-50 p-3.5 text-xs text-indigo-700 font-medium flex items-center justify-center gap-2">
                                    <svg className="animate-spin h-4 w-4" viewBox="0 0 24 24" fill="none">
                                        <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                                        <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                                    </svg>
                                    Đang thêm bạn vào workspace...
                                </div>
                            )}

                            {error && (
                                <div className="mb-5 rounded-xl bg-rose-50 border border-rose-100 p-3.5 text-[13px] text-rose-600 font-medium">
                                    {error}
                                </div>
                            )}

                            {/* ------------ BƯỚC 1: WORK EMAIL ------------ */}
                            {step === 1 && (
                                <form onSubmit={handleNextStep1} className="space-y-6">
                                    <div className="text-center">
                                        <h1 className="font-serif text-[28px] font-normal leading-tight text-slate-900" style={{ fontFamily: "var(--app-font-serif)" }}>
                                            Try Fin with NexusHub, our AI-first helpdesk
                                        </h1>
                                        <p className="mt-2 text-[13px] text-slate-500">
                                            14 days free. No credit card needed.
                                        </p>
                                    </div>

                                    <div>
                                        <label className="block mb-2 text-[12px] font-semibold text-slate-700">Your work email</label>
                                        <input
                                            type="email"
                                            value={email}
                                            onChange={(e) => !emailLocked && setEmail(e.target.value)}
                                            placeholder="name@company.com"
                                            readOnly={emailLocked}
                                            className={`w-full rounded-xl border px-4 py-3 text-[14px] outline-none transition ${emailLocked
                                                ? "border-indigo-200 bg-indigo-50 text-indigo-900 cursor-not-allowed"
                                                : "border-slate-200 bg-slate-50/50 focus:border-black focus:bg-white text-slate-900"
                                                }`}
                                            required
                                        />
                                        {emailLocked && (
                                            <span className="mt-1 block text-[11px] text-indigo-600">
                                                Email được cố định theo lời mời.
                                            </span>
                                        )}
                                    </div>

                                    <button
                                        type="submit"
                                        className="w-full rounded-full bg-[#111111] py-3 text-[14px] font-semibold text-white shadow-sm transition hover:bg-black"
                                    >
                                        Continue
                                    </button>

                                    <div className="relative flex items-center justify-center my-4">
                                        <div className="w-full border-t border-slate-200"></div>
                                        <span className="absolute bg-white px-3 text-[12px] text-slate-400">or</span>
                                    </div>

                                    <button
                                        type="button"
                                        className="flex w-full items-center justify-center gap-3 rounded-full border border-slate-200 bg-white py-3 text-[14px] font-medium text-slate-700 shadow-sm hover:bg-slate-50"
                                    >
                                        <svg className="h-4 w-4" viewBox="0 0 24 24">
                                            <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z" />
                                            <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" />
                                            <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.06H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.94l2.85-2.22.81-.63z" />
                                            <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.06l3.66 2.84c.87-2.6 3.3-4.52 6.16-4.52z" />
                                        </svg>
                                        Continue with Google
                                    </button>
                                </form>
                            )}

                            {/* ------------ BƯỚC 2: SET UP ACCOUNT ------------ */}
                            {step === 2 && (
                                <form onSubmit={handleNextStep2} className="space-y-6">
                                    <div>
                                        <h1 className="font-serif text-[28px] font-normal leading-tight text-slate-900" style={{ fontFamily: "var(--app-font-serif)" }}>
                                            Set up your account
                                        </h1>
                                        <p className="mt-1 text-[13px] text-slate-500">
                                            Create your login details to access your workspace.
                                        </p>
                                    </div>

                                    <div className="space-y-4">
                                        <div className="flex gap-3">
                                            <div className="flex-1">
                                                <label className="block mb-1.5 text-[12px] font-semibold text-slate-700">Họ (Last name)</label>
                                                <input
                                                    type="text"
                                                    value={lastName}
                                                    onChange={(e) => setLastName(e.target.value)}
                                                    placeholder="Nguyễn"
                                                    className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-[14px] outline-none transition focus:border-black"
                                                    required
                                                />
                                            </div>
                                            <div className="flex-1">
                                                <label className="block mb-1.5 text-[12px] font-semibold text-slate-700">Tên (First name)</label>
                                                <input
                                                    type="text"
                                                    value={firstName}
                                                    onChange={(e) => setFirstName(e.target.value)}
                                                    placeholder="Văn A"
                                                    className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-[14px] outline-none transition focus:border-black"
                                                    required
                                                />
                                            </div>
                                        </div>

                                        <div>
                                            <label className="block mb-1.5 text-[12px] font-semibold text-slate-700">Password</label>
                                            <div className="relative">
                                                <input
                                                    type={showPassword ? "text" : "password"}
                                                    value={password}
                                                    onChange={(e) => setPassword(e.target.value)}
                                                    placeholder="Enter password"
                                                    className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 pr-10 text-[14px] outline-none transition focus:border-black"
                                                    required
                                                />
                                                <button
                                                    type="button"
                                                    onClick={() => setShowPassword(!showPassword)}
                                                    className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
                                                >
                                                    {showPassword ? (
                                                        <svg className="h-[18px] w-[18px]" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                                                            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13.875 18.825A10.05 10.05 0 0112 19c-4.478 0-8.268-2.943-9.543-7a9.97 9.97 0 011.563-3.029m5.858.908a3 3 0 114.243 4.243M9.878 9.878l4.242 4.242M9.88 9.88l-3.29-3.29m7.532 7.532l3.29 3.29M3 3l3.59 3.59m0 0A9.953 9.953 0 0112 5c4.478 0 8.268 2.943 9.543 7a10.025 10.025 0 01-4.132 5.411m0 0L21 21" />
                                                        </svg>
                                                    ) : (
                                                        <svg className="h-[18px] w-[18px]" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                                                            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" />
                                                            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" />
                                                        </svg>
                                                    )}
                                                </button>
                                            </div>
                                            <p className="mt-1.5 text-[11px] text-slate-400">At least 6 characters</p>
                                        </div>
                                    </div>

                                    <button
                                        type="submit"
                                        className="w-full rounded-full bg-[#111111] py-3 text-[14px] font-semibold text-white transition hover:bg-black"
                                    >
                                        Continue
                                    </button>
                                </form>
                            )}

                            {/* ------------ BƯỚC 3: SET UP WORKSPACE ------------ */}
                            {step === 3 && (
                                <form onSubmit={handleNextStep3} className="space-y-6">
                                    <div>
                                        <h1 className="font-serif text-[28px] font-normal leading-tight text-slate-900" style={{ fontFamily: "var(--app-font-serif)" }}>
                                            Set up your workspace
                                        </h1>
                                        <p className="mt-1 text-[13px] text-slate-500">
                                            Add your company name as it appears on customer-facing surfaces. You can change it later.
                                        </p>
                                    </div>

                                    <div>
                                        <label className="block mb-1.5 text-[12px] font-semibold text-slate-700">Company name</label>
                                        <input
                                            type="text"
                                            value={companyName}
                                            onChange={(e) => setCompanyName(e.target.value)}
                                            placeholder="Acme Inc."
                                            className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-[14px] outline-none transition focus:border-black"
                                            required
                                        />
                                    </div>

                                    <button
                                        type="submit"
                                        className="w-full rounded-full bg-[#111111] py-3 text-[14px] font-semibold text-white transition hover:bg-black"
                                    >
                                        Continue
                                    </button>
                                </form>
                            )}

                            {/* ------------ BƯỚC 4: PERSONALIZE SETUP ------------ */}
                            {step === 4 && (
                                <form onSubmit={handleFinalRegister} className="space-y-6">
                                    <div>
                                        <h1 className="font-serif text-[28px] font-normal leading-tight text-slate-900" style={{ fontFamily: "var(--app-font-serif)" }}>
                                            Personalize your setup
                                        </h1>
                                        <p className="mt-1 text-[13px] text-slate-500">
                                            Add your company size. This will be used to ensure you receive the right setup experience.
                                        </p>
                                    </div>

                                    <div className="space-y-2.5">
                                        <label className="block text-[12px] font-semibold text-slate-700">Company size</label>
                                        {COMPANY_SIZE_OPTIONS.map((opt) => (
                                            <label
                                                key={opt.label}
                                                className={`flex cursor-pointer items-center justify-between rounded-full border px-4 py-2.5 text-[13px] font-medium transition ${companySize === opt.label
                                                    ? "border-black bg-slate-50 text-slate-900"
                                                    : "border-slate-200 text-slate-600 hover:border-slate-300"
                                                    }`}
                                            >
                                                <div className="flex items-center gap-3">
                                                    <input
                                                        type="radio"
                                                        name="companySize"
                                                        value={opt.label}
                                                        checked={companySize === opt.label}
                                                        onChange={() => setCompanySize(opt.label)}
                                                        className="h-4 w-4 accent-black"
                                                    />
                                                    <span>{opt.label}</span>
                                                </div>
                                                <span className="text-[11px] text-slate-400">Setup estimate only</span>
                                            </label>
                                        ))}
                                    </div>

                                    <button
                                        type="submit"
                                        disabled={loading}
                                        className="w-full rounded-full bg-[#111111] py-3 text-[14px] font-semibold text-white transition hover:bg-black disabled:opacity-50"
                                    >
                                        {loading ? "Creating..." : "Start free trial"}
                                    </button>
                                </form>
                            )}

                            {/* ------------ BƯỚC 5: VERIFY EMAIL & OTP ------------ */}
                            {step === 5 && (
                                <div className="space-y-6 text-center">
                                    <div>
                                        <h1 className="font-serif text-[28px] font-normal text-slate-900" style={{ fontFamily: "var(--app-font-serif)" }}>
                                            Verify your email
                                        </h1>
                                        <p className="mt-2 text-[13px] text-slate-500">
                                            We sent a verification email to <br />
                                            <span className="font-semibold text-slate-900">{email}</span>
                                        </p>
                                        <p className="mt-1 text-[11px] text-slate-400">
                                            Open your email client. It may take up to a minute to arrive.
                                        </p>
                                        <p className="mt-1 text-[11px] text-slate-400">
                                            Already have an account? No code is sent in that case.{" "}
                                            <button
                                                type="button"
                                                onClick={() => router.push("/login")}
                                                className="font-medium text-slate-600 underline"
                                            >
                                                Log in instead
                                            </button>
                                        </p>
                                    </div>

                                    {/* Mở nhanh Client Mail */}
                                    <div className="grid grid-cols-2 gap-2 text-[12px] font-medium">
                                        <a
                                            href="https://mail.google.com"
                                            target="_blank"
                                            rel="noreferrer"
                                            className="flex items-center justify-center gap-2 rounded-xl border border-slate-200 py-2.5 text-slate-700 hover:bg-slate-50 transition"
                                        >
                                            <span>✉️</span> Open Gmail
                                        </a>
                                        <a
                                            href="https://outlook.live.com"
                                            target="_blank"
                                            rel="noreferrer"
                                            className="flex items-center justify-center gap-2 rounded-xl border border-slate-200 py-2.5 text-slate-700 hover:bg-slate-50 transition"
                                        >
                                            <span>📧</span> Open Outlook
                                        </a>
                                    </div>

                                    {/* Nhập mã OTP 6 chữ số */}
                                    <div>
                                        <p className="mb-3 text-[12px] font-medium text-slate-600">Enter 6-digit verification code:</p>
                                        <div className="flex justify-center gap-2">
                                            {otpValues.map((digit, idx) => (
                                                <input
                                                    key={idx}
                                                    ref={(el) => { inputRefs.current[idx] = el; }}
                                                    type="text"
                                                    maxLength={1}
                                                    value={digit}
                                                    onChange={(e) => handleOtpChange(idx, e.target.value)}
                                                    onKeyDown={(e) => handleKeyDown(idx, e)}
                                                    className="h-11 w-11 rounded-xl border border-slate-300 text-center text-lg font-bold text-slate-900 outline-none transition focus:border-black focus:ring-1 focus:ring-black"
                                                />
                                            ))}
                                        </div>
                                    </div>

                                    <button
                                        onClick={() => handleVerifyOtp()}
                                        disabled={otpValues.join("").length !== 6 || loading}
                                        className="w-full rounded-full bg-[#111111] py-3 text-[14px] font-semibold text-white transition hover:bg-black disabled:opacity-50"
                                    >
                                        {loading ? "Verifying..." : "Verify & Complete"}
                                    </button>

                                    <div className="text-[12px] text-slate-500">
                                        Didn&apos;t receive the email?{" "}
                                        {canResend ? (
                                            <button onClick={handleResendOtp} disabled={loading} className="font-semibold text-black underline disabled:opacity-50">
                                                Send it again
                                            </button>
                                        ) : (
                                            <span>Resend in <b>{resendTimer}s</b></span>
                                        )}
                                    </div>
                                </div>
                            )}

                        </div>
                    </div>

                    {/* CỘT PHẢI: LIVE PREVIEW & SOCIAL PROOF (CHUẨN INTERCOM) */}
                    <div className="hidden lg:col-span-6 lg:block pl-6">
                        {step === 1 && (
                            <div className="space-y-8 text-center lg:text-left">
                                <p className="text-[11px] font-semibold tracking-wider text-slate-400 uppercase">
                                    TRUSTED BY INDUSTRY LEADERS:
                                </p>
                                <div className="grid grid-cols-3 gap-y-6 gap-x-4 text-[14px] font-bold text-slate-400">
                                    {TRUSTED_LOGOS.map((logo) => (
                                        <div key={logo} className="flex items-center gap-2 hover:text-slate-600 transition">
                                            <span>{logo}</span>
                                        </div>
                                    ))}
                                </div>
                            </div>
                        )}

                        {(step === 2 || step === 3 || step === 4) && (
                            <div className="relative rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                                <div className="flex items-center gap-2 border-b border-slate-100 pb-4">
                                    <div className="h-3 w-3 rounded-full bg-rose-400"></div>
                                    <div className="h-3 w-3 rounded-full bg-amber-400"></div>
                                    <div className="h-3 w-3 rounded-full bg-emerald-400"></div>
                                    <span className="ml-2 text-[12px] font-medium text-slate-400">
                                        {companyName ? `${companyName} Workspace` : "NexusHub AI Desk"}
                                    </span>
                                </div>
                                <div className="mt-6 space-y-4">
                                    <div className="rounded-xl bg-indigo-50/60 p-4 border border-indigo-100/80">
                                        <p className="text-[12px] font-semibold text-indigo-900">Summary</p>
                                        <p className="mt-1 text-[11px] text-indigo-700">
                                            Fin AI Copilot is setting up {companyName || "your workspace"} with custom agent policies and real-time knowledge base indexing.
                                        </p>
                                    </div>
                                    <div className="h-28 rounded-xl bg-slate-50 border border-dashed border-slate-200 flex items-center justify-center text-slate-400 text-xs font-mono">
                                        LIVE UI DASHBOARD PREVIEW
                                    </div>
                                </div>
                                <p className="mt-4 text-center text-[10px] font-mono tracking-widest text-slate-400 uppercase">
                                    THE NEXUSHUB SUPPORT PLATFORM WITH FIN BUILT IN
                                </p>
                            </div>
                        )}

                        {step === 5 && (
                            <div className="max-w-[340px] mx-auto rounded-2xl bg-[#E6A1B0]/20 p-6 text-slate-800">
                                <div className="h-44 w-full rounded-xl bg-slate-300 overflow-hidden mb-4 relative">
                                    <div className="absolute inset-0 bg-slate-400 flex items-center justify-center text-white text-xs font-semibold">
                                        Customer Photo Mockup
                                    </div>
                                </div>
                                <p className="text-[13px] italic leading-relaxed text-slate-700">
                                    &ldquo;We were looking for strong technology and a team that could back us up to get to the place we needed for this to be successful.&rdquo;
                                </p>
                                <div className="mt-4 border-t border-slate-300/40 pt-3">
                                    <p className="text-[12px] font-bold text-slate-900">Jess Bergson</p>
                                    <p className="text-[11px] text-slate-600">Head of Customer Experience, Clay</p>
                                </div>
                            </div>
                        )}
                    </div>

                </div>
            </main>

            {/* Footer */}
            <footer className="px-8 py-4 text-[11px] text-slate-400">
                <div className="flex items-center gap-2">
                    <span className="h-2 w-2 rounded-full bg-blue-500"></span>
                    <span>Your Privacy Choices</span>
                </div>
            </footer>
        </div>
    );
}
