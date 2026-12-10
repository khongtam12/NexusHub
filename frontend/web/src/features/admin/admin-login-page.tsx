"use client";

import { Suspense, useState, type FormEvent } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Spin } from "antd";
import { AlertCircle, CheckCircle2, Eye, EyeOff, Lock, Mail, X } from "lucide-react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { authService } from "@/services/auth.service";
import { ApiError } from "@/services/api";
import { getSessionNotice } from "@/lib/session-notice";
import { useLoginSessionError } from "@/hooks/use-login-session-error";

function AdminLoginForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const redirectUrl = searchParams.get("redirect") || "/admin";

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);

  const reason = searchParams.get("reason");
  const sessionNotice = getSessionNotice(reason);
  const [error, setError] = useLoginSessionError(reason, "/admin/login");
  const successNotice =
    sessionNotice?.tone === "success" ? sessionNotice.message : "";

  const handleSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const trimmedEmail = email.trim();
    if (!trimmedEmail) {
      setError("Enter your admin email.");
      return;
    }
    if (!password) {
      setError("Enter your password.");
      return;
    }

    setLoading(true);
    setError("");

    try {
      const user = await authService.login({
        email: trimmedEmail,
        password,
      });

      const role = user.systemRole;
      if (role !== "SUPER_ADMIN" && role !== "SUPPORT_ADMIN") {
        await authService.logout();
        setError(
          "This account doesn't have access to the system admin portal (only SUPPORT_ADMIN and SUPER_ADMIN do).",
        );
        return;
      }

      router.push(redirectUrl);
    } catch (err: unknown) {
      const message =
        err instanceof ApiError
          ? err.message
          : "Incorrect email or password. Please try again.";
      setError(message);
    } finally {
      setLoading(false);
    }
  };

  const inputBaseClass =
    "h-10 w-full rounded-lg border border-white/[0.1] bg-[#141720] pl-9 pr-9 text-sm text-[#F5F6F8] placeholder:text-[#6E7685] outline-none transition-colors focus:border-white/[0.28] focus:bg-[#171B26] selection:bg-sky-500/35 selection:text-white [&:-webkit-autofill]:[-webkit-box-shadow:0_0_0_1000px_#141720_inset] [&:-webkit-autofill]:[-webkit-text-fill-color:#F5F6F8] [&:-webkit-autofill]:caret-white";

  return (
    <div className="flex min-h-screen items-center justify-center bg-[#090A0F] px-4 text-[#F5F6F8]">
      <div className="w-full max-w-[380px] rounded-2xl border border-white/[0.08] bg-[#11131A] p-7 shadow-2xl">
        {/* Header */}
        <div className="mb-6 text-center">
          <div className="mx-auto mb-3 inline-flex h-9 items-center rounded-full border border-white/[0.08] bg-white/[0.03] px-3 text-[11px] font-medium tracking-wide text-[#9BA3B2]">
            NexusHub Operations
          </div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8] m-0">
            Admin sign-in
          </h1>
          <p className="mt-1 text-xs text-[#8B93A1] m-0">
            For platform operator accounts
          </p>
        </div>

        {/* Notices */}
        {successNotice && !error && (
          <div className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-500/25 bg-emerald-500/10 px-3.5 py-2.5 text-xs text-emerald-200">
            <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />
            <span className="flex-1 leading-relaxed">{successNotice}</span>
          </div>
        )}

        {error && (
          <div className="mb-4 flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-200">
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-rose-400" />
            <span className="flex-1 leading-relaxed">{error}</span>
            <button
              type="button"
              onClick={() => setError("")}
              className="text-rose-300/70 transition-colors hover:text-rose-100 cursor-pointer"
              aria-label="Dismiss message"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        {/* Form */}
        <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4" noValidate>
          <div>
            <label
              htmlFor="admin-login-email"
              className="mb-1.5 block text-xs font-medium text-[#C8CFD9]"
            >
              Email
            </label>
            <div className="relative">
              <Mail className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[#6E7685]" />
              <input
                id="admin-login-email"
                name="email"
                type="email"
                autoComplete="username"
                autoFocus
                disabled={loading}
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="admin@nexushub.local"
                className={inputBaseClass}
              />
              {email && !loading && (
                <button
                  type="button"
                  tabIndex={-1}
                  onClick={() => setEmail("")}
                  aria-label="Clear email"
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded p-0.5 text-[#6E7685] transition-colors hover:bg-white/[0.06] hover:text-[#D1D7E0] cursor-pointer"
                >
                  <X className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          </div>

          <div>
            <label
              htmlFor="admin-login-password"
              className="mb-1.5 block text-xs font-medium text-[#C8CFD9]"
            >
              Password
            </label>
            <div className="relative">
              <Lock className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[#6E7685]" />
              <input
                id="admin-login-password"
                name="password"
                type={showPassword ? "text" : "password"}
                autoComplete="current-password"
                disabled={loading}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className={inputBaseClass}
              />
              <button
                type="button"
                tabIndex={-1}
                onClick={() => setShowPassword((prev) => !prev)}
                aria-label={showPassword ? "Hide password" : "Show password"}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded p-0.5 text-[#6E7685] transition-colors hover:bg-white/[0.06] hover:text-[#D1D7E0] cursor-pointer"
              >
                {showPassword ? (
                  <EyeOff className="h-3.5 w-3.5" />
                ) : (
                  <Eye className="h-3.5 w-3.5" />
                )}
              </button>
            </div>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="mt-2 flex h-10 w-full items-center justify-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white disabled:opacity-50 cursor-pointer"
          >
            {loading ? "Signing in..." : "Sign in"}
          </button>
        </form>
      </div>
    </div>
  );
}

export function AdminLoginPage() {
  return (
    <CrmAntdProvider>
      <Suspense
        fallback={
          <div className="flex min-h-screen items-center justify-center bg-[#090A0F]">
            <Spin size="large" />
          </div>
        }
      >
        <AdminLoginForm />
      </Suspense>
    </CrmAntdProvider>
  );
}
