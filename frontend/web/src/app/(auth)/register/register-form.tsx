"use client";

import { useState, useEffect } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { authService } from "@/services/auth.service";
import { membershipService } from "@/services/membership.service";
import { ApiError } from "@/services/api";

interface RegisterBody {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
}

interface BackendRegisterResponse {
    status: number;
    message: string;
    data: { id: string; email: string };
}

export function RegisterForm() {
    const router = useRouter();
    const searchParams = useSearchParams();

    // Đọc params từ URL
    const inviteToken = searchParams.get("inviteToken") ?? "";
    const prefillEmail = searchParams.get("email") ?? "";

    const [firstName, setFirstName] = useState("");
    const [lastName, setLastName] = useState("");
    const [email, setEmail] = useState(prefillEmail);
    const [password, setPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");
    const [showPassword, setShowPassword] = useState(false);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [step, setStep] = useState<"register" | "accepting">("register");

    // Nếu email được prefill từ URL thì lock lại không cho sửa
    const emailLocked = !!prefillEmail;

    useEffect(() => {
        if (prefillEmail) setEmail(prefillEmail);
    }, [prefillEmail]);

    const isValid =
        firstName.trim().length > 0 &&
        email.includes("@") &&
        password.length >= 6 &&
        password === confirmPassword;

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!isValid || loading) return;

        setLoading(true);
        setError("");

        try {
            // Bước 1: Đăng ký tài khoản
            const res = await fetch(
                `${process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1"}/auth/register`,
                {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    credentials: "include",
                    body: JSON.stringify({
                        email,
                        password,
                        firstName,
                        lastName,
                    } satisfies RegisterBody),
                }
            );

            const data: BackendRegisterResponse = await res.json();
            if (!res.ok) {
                throw new Error(data.message || "Đăng ký thất bại");
            }

            // Bước 2: Đăng nhập ngay sau khi đăng ký
            await authService.login({ email, password });

            // Bước 3: Nếu có inviteToken → auto accept invitation
            if (inviteToken) {
                setStep("accepting");
                try {
                    const acceptRes = await membershipService.acceptInvitation(inviteToken);
                    // Redirect vào đúng workspace sau khi join
                    router.replace("/dashboard");
                    return;
                } catch (acceptErr) {
                    // Nếu accept thất bại (token hết hạn v.v.) → vẫn vào dashboard
                    console.warn("Accept invitation failed after register:", acceptErr);
                    router.replace("/dashboard");
                    return;
                }
            }

            // Bước 4: Không có invite → vào dashboard bình thường
            router.replace("/dashboard");
        } catch (err: unknown) {
            const msg =
                err instanceof ApiError
                    ? err.message
                    : err instanceof Error
                    ? err.message
                    : "Đăng ký thất bại. Vui lòng thử lại.";
            setError(msg);
            setStep("register");
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="flex min-h-screen flex-col bg-white font-sans antialiased text-slate-800">
            {/* Header */}
            <header className="flex w-full items-center justify-between px-6 py-5 md:px-[60px]">
                <div className="flex items-center gap-2">
                    <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-black text-white">
                        <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current">
                            <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
                        </svg>
                    </div>
                    <span className="font-bold text-slate-900 text-[15px]">NexusHub</span>
                </div>
                <button
                    onClick={() => router.push("/login")}
                    className="rounded-full border border-slate-900 bg-white px-5 py-2 text-[13px] font-semibold text-slate-950 shadow-sm transition hover:bg-slate-50"
                >
                    Đăng nhập
                </button>
            </header>

            {/* Main */}
            <main className="flex flex-1 flex-col items-center justify-center px-4 pb-20">
                <div className="w-full max-w-[430px]">

                    {/* Banner lời mời */}
                    {inviteToken && (
                        <div className="mb-5 rounded-xl bg-indigo-50 border border-indigo-100 px-4 py-3 text-[13px] text-indigo-700 font-medium text-center">
                            🎉 Bạn được mời tham gia workspace. Tạo tài khoản để tiếp tục.
                        </div>
                    )}

                    <div className="rounded-[20px] border border-slate-100 bg-white p-8 px-9 shadow-[0_8px_40px_rgba(0,0,0,0.03)]">
                        <h1
                            className="mb-6 text-center font-serif text-[28px] font-normal tracking-tight text-[#111111]"
                            style={{ fontFamily: 'Georgia, Cambria, "Times New Roman", Times, serif' }}
                        >
                            {inviteToken ? "Tạo tài khoản để tham gia" : "Tạo tài khoản"}
                        </h1>

                        {/* Hiển thị trạng thái đang accept */}
                        {step === "accepting" && (
                            <div className="mb-5 rounded-xl bg-indigo-50 p-3.5 text-xs text-indigo-700 font-medium flex items-center gap-2">
                                <svg className="animate-spin h-4 w-4" viewBox="0 0 24 24" fill="none">
                                    <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4"/>
                                    <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z"/>
                                </svg>
                                Đang thêm bạn vào workspace...
                            </div>
                        )}

                        {error && (
                            <div className="mb-5 rounded-xl bg-red-50 p-3.5 text-xs leading-5 text-red-600 font-medium">
                                {error}
                            </div>
                        )}

                        <form onSubmit={handleSubmit} className="space-y-4">
                            {/* Tên */}
                            <div className="flex gap-3">
                                <div className="flex-1">
                                    <label htmlFor="firstName" className="mb-1.5 block text-[13px] font-semibold text-slate-500">
                                        Tên
                                    </label>
                                    <input
                                        id="firstName"
                                        type="text"
                                        required
                                        value={firstName}
                                        onChange={(e) => setFirstName(e.target.value)}
                                        placeholder="Nguyễn"
                                        className="w-full rounded-lg border border-slate-200 bg-white px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800"
                                        disabled={loading}
                                    />
                                </div>
                                <div className="flex-1">
                                    <label htmlFor="lastName" className="mb-1.5 block text-[13px] font-semibold text-slate-500">
                                        Họ
                                    </label>
                                    <input
                                        id="lastName"
                                        type="text"
                                        value={lastName}
                                        onChange={(e) => setLastName(e.target.value)}
                                        placeholder="Văn A"
                                        className="w-full rounded-lg border border-slate-200 bg-white px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800"
                                        disabled={loading}
                                    />
                                </div>
                            </div>

                            {/* Email */}
                            <div>
                                <label htmlFor="reg-email" className="mb-1.5 block text-[13px] font-semibold text-slate-500">
                                    Email
                                </label>
                                <input
                                    id="reg-email"
                                    type="email"
                                    required
                                    value={email}
                                    onChange={(e) => !emailLocked && setEmail(e.target.value)}
                                    placeholder="ban@coquan.com"
                                    readOnly={emailLocked}
                                    className={[
                                        "w-full rounded-lg border px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition",
                                        emailLocked
                                            ? "border-indigo-200 bg-indigo-50 text-indigo-800 cursor-not-allowed"
                                            : "border-slate-200 bg-white focus:border-slate-800"
                                    ].join(" ")}
                                    disabled={loading}
                                />
                                {emailLocked && (
                                    <span className="mt-1 block text-[11px] text-indigo-500">
                                        Email được điền từ lời mời và không thể thay đổi.
                                    </span>
                                )}
                            </div>

                            {/* Mật khẩu */}
                            <div>
                                <label htmlFor="reg-pass" className="mb-1.5 block text-[13px] font-semibold text-slate-500">
                                    Mật khẩu
                                </label>
                                <div className="relative">
                                    <input
                                        id="reg-pass"
                                        type={showPassword ? "text" : "password"}
                                        required
                                        value={password}
                                        onChange={(e) => setPassword(e.target.value)}
                                        placeholder="Tối thiểu 6 ký tự"
                                        className="w-full rounded-lg border border-slate-200 bg-white px-3.5 py-3 pr-10 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800"
                                        disabled={loading}
                                    />
                                    <button
                                        type="button"
                                        onClick={() => setShowPassword(!showPassword)}
                                        className="absolute right-3.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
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
                            </div>

                            {/* Xác nhận mật khẩu */}
                            <div>
                                <label htmlFor="confirm-pass" className="mb-1.5 block text-[13px] font-semibold text-slate-500">
                                    Xác nhận mật khẩu
                                </label>
                                <input
                                    id="confirm-pass"
                                    type="password"
                                    required
                                    value={confirmPassword}
                                    onChange={(e) => setConfirmPassword(e.target.value)}
                                    placeholder="Nhập lại mật khẩu"
                                    className={[
                                        "w-full rounded-lg border px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition",
                                        confirmPassword && password !== confirmPassword
                                            ? "border-red-300 focus:border-red-400"
                                            : "border-slate-200 focus:border-slate-800"
                                    ].join(" ")}
                                    disabled={loading}
                                />
                                {confirmPassword && password !== confirmPassword && (
                                    <span className="mt-1 block text-[11px] text-red-500">Mật khẩu không khớp</span>
                                )}
                            </div>

                            <button
                                id="btn-register-submit"
                                type="submit"
                                disabled={!isValid || loading}
                                className={[
                                    "mt-2 w-full cursor-pointer rounded-full py-4 text-[14px] font-semibold transition",
                                    isValid && !loading
                                        ? "bg-[#111111] text-white hover:bg-[#222222] active:bg-black"
                                        : "cursor-not-allowed bg-[#f2f2f2] text-[#a3a3a3]",
                                ].join(" ")}
                            >
                                {loading
                                    ? step === "accepting"
                                        ? "Đang tham gia workspace..."
                                        : "Đang tạo tài khoản..."
                                    : inviteToken
                                    ? "Tạo tài khoản và tham gia"
                                    : "Tạo tài khoản"}
                            </button>
                        </form>

                        <div className="mt-5 text-center text-[13px] text-slate-400">
                            Đã có tài khoản?{" "}
                            <button
                                onClick={() =>
                                    router.push(
                                        inviteToken
                                            ? `/login?redirect=${encodeURIComponent(`/accept-invite?token=${inviteToken}`)}`
                                            : "/login"
                                    )
                                }
                                className="font-semibold text-slate-700 hover:underline"
                            >
                                Đăng nhập
                            </button>
                        </div>
                    </div>
                </div>
            </main>
        </div>
    );
}
