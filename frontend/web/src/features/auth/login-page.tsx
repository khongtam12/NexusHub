"use client";

import { useState, useCallback, useEffect, useRef, Suspense } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import Script from "next/script";

import { authService } from "@/services/auth.service";
import { getSessionNotice } from "@/lib/session-notice";
import { useAuthStore } from "@/stores/auth-store";

const GOOGLE_CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID;

type LoginError = {
  data?: {
    message?: string;
  };
  message?: string;
};

function LoginForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const redirectUrl = searchParams.get("redirect") || "/dashboard";
  const authInitialized = useAuthStore((state) => state.initialized);
  const authenticatedUser = useAuthStore((state) => state.user);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [keepSignedIn, setKeepSignedIn] = useState(false);
  const [loading, setLoading] = useState(false);
  const sessionNotice = getSessionNotice(searchParams.get("reason"));
  const [error, setError] = useState(sessionNotice?.tone === "error" ? sessionNotice.message : "");
  const successNotice = sessionNotice?.tone === "success" ? sessionNotice.message : "";
  const [region, setRegion] = useState("US United States");
  const [showRegionDropdown, setShowRegionDropdown] = useState(false);

  const isValid = email.includes("@") && password.length >= 6;

  useEffect(() => {
    if (!authInitialized || !authenticatedUser) return;

    if (authenticatedUser.systemRole && authenticatedUser.systemRole !== "USER") {
      router.replace("/admin");
      return;
    }

    const safeRedirect = redirectUrl.startsWith("/") && !redirectUrl.startsWith("//")
      ? redirectUrl
      : "/dashboard";
    router.replace(authenticatedUser.lastActiveTenantId ? safeRedirect : "/workspace/new");
  }, [authInitialized, authenticatedUser, redirectUrl, router]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid || loading) return;

    setLoading(true);
    setError("");

    try {
      await authService.login({ email, password });
      router.push(redirectUrl);
    } catch (err: unknown) {
      const backendError = err as LoginError;
      const backendMsg =
        backendError.data?.message ||
        backendError.message ||
        "Email hoặc mật khẩu không đúng. Vui lòng thử lại.";

      setError(backendMsg);
    } finally {
      setLoading(false);
    }
  };

  const handleGoogleCredential = useCallback(
    async (response: GoogleCredentialResponse) => {
      setError("");
      setLoading(true);
      try {
        const user = await authService.loginWithGoogle(response.credential);
        // User Google lần đầu chưa có workspace nào (backend cố ý không tự tạo, xem
        // AuthenticationService.authenticateWithGoogle) — cho họ tự đặt tên/company size
        // giống hệt bước 3-4 của luồng đăng ký thủ công, thay vì âm thầm dùng tên mặc định.
        if (!user.lastActiveTenantId) {
          router.push("/workspace/new");
        } else {
          router.push(redirectUrl);
        }
      } catch (err: unknown) {
        const backendError = err as LoginError;
        const backendMsg =
          backendError.data?.message ||
          backendError.message ||
          "Đăng nhập Google thất bại. Vui lòng thử lại.";
        setError(backendMsg);
      } finally {
        setLoading(false);
      }
    },
    [router, redirectUrl]
  );

  const googleButtonRef = useRef<HTMLDivElement>(null);

  // Dùng renderButton (popup OAuth cổ điển) thay vì prompt()/One Tap — prompt() phụ thuộc 1 request
  // trạng thái qua cookie bên thứ 3 tới accounts.google.com mà trình duyệt hiện đại chặn mặc định,
  // khiến One Tap fail âm thầm hoặc báo nhầm lỗi "origin not allowed". renderButton không có vấn đề này.
  const initializeGoogle = useCallback(() => {
    if (!GOOGLE_CLIENT_ID || !window.google?.accounts?.id || !googleButtonRef.current) return;

    window.google.accounts.id.initialize({
      client_id: GOOGLE_CLIENT_ID,
      callback: handleGoogleCredential,
    });

    const width = Math.min(googleButtonRef.current.clientWidth || 350, 400);
    window.google.accounts.id.renderButton(googleButtonRef.current, {
      theme: "filled_black",
      size: "large",
      shape: "pill",
      text: "signin_with",
      logo_alignment: "left",
      width,
    });
  }, [handleGoogleCredential]);

  if (!authInitialized || authenticatedUser) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-white text-slate-700">
        <div className="flex items-center gap-3 text-sm font-medium">
          <svg className="h-5 w-5 animate-spin" fill="none" viewBox="0 0 24 24" aria-hidden="true">
            <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
            <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
          </svg>
          Checking your session...
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col bg-white font-sans antialiased text-slate-800">
      {GOOGLE_CLIENT_ID && (
        <Script
          src="https://accounts.google.com/gsi/client"
          strategy="afterInteractive"
          onLoad={initializeGoogle}
        />
      )}
      <header className="flex w-full items-center justify-between px-6 py-5 md:px-[60px]">
        <div className="flex items-center">
          <div
            className="cursor-pointer flex h-9 w-9 items-center justify-center rounded-lg bg-black text-white"
            aria-label="NexusHub logo"
            onClick={() => router.push("/")}
          >
            <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current">
              <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
            </svg>
          </div>
        </div>

        <button
          onClick={() => router.push("/register")}
          className="rounded-full border border-slate-900 bg-white px-5 py-2 text-[13px] font-semibold text-slate-950 shadow-sm transition hover:bg-slate-50"
        >
          Join NexusHub
        </button>
      </header>

      <main className="flex flex-1 flex-col items-center justify-center px-4 pb-20">
        <div className="w-full max-w-[430px]">
          <div className="relative mb-5 flex justify-center">
            <button
              onClick={() => setShowRegionDropdown(!showRegionDropdown)}
              className="inline-flex items-center gap-1 text-[13px] font-normal text-slate-400 hover:text-slate-700"
            >
              Your account region:{" "}
              <span className="font-semibold text-slate-500">{region}</span>
              <svg viewBox="0 0 20 20" fill="currentColor" className="h-4 w-4 text-slate-400">
                <path
                  fillRule="evenodd"
                  d="M5.23 7.21a.75.75 0 011.06.02L10 11.168l3.71-3.938a.75.75 0 111.08 1.04l-4.25 4.5a.75.75 0 01-1.08 0l-4.25-4.5a.75.75 0 01.02-1.06z"
                  clipRule="evenodd"
                />
              </svg>
            </button>

            {showRegionDropdown && (
              <div className="absolute top-6 z-10 w-44 rounded-xl border border-slate-100 bg-white p-1 shadow-lg">
                {["US United States", "EU Europe", "AU Australia"].map((r) => (
                  <button
                    key={r}
                    type="button"
                    onClick={() => {
                      setRegion(r);
                      setShowRegionDropdown(false);
                    }}
                    className="w-full rounded-lg px-3 py-2 text-left text-xs font-medium text-slate-700 hover:bg-slate-50"
                  >
                    {r}
                  </button>
                ))}
              </div>
            )}
          </div>

          <div className="relative rounded-[20px] border border-slate-100 bg-white p-8 px-9 shadow-[0_8px_40px_rgba(0,0,0,0.03)]">
            {loading && (
              <div className="absolute inset-0 z-10 flex flex-col items-center justify-center gap-3 rounded-[20px] bg-white/85 backdrop-blur-[1px]">
                <svg className="h-7 w-7 animate-spin text-slate-900" fill="none" viewBox="0 0 24 24">
                  <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                  <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
                </svg>
                <span className="text-[13px] font-medium text-slate-500">Đang đăng nhập...</span>
              </div>
            )}
            <h1
              className="mb-8 text-center font-serif text-[32px] font-normal tracking-tight text-[#111111]"
              style={{ fontFamily: "var(--app-font-serif)" }}
            >
              Sign in to your account
            </h1>

            {successNotice && !error && (
              <div className="mb-5 rounded-xl bg-emerald-50 p-3.5 text-xs leading-5 font-medium text-emerald-700">
                {successNotice}
              </div>
            )}

            {error && (
              <div className="mb-5 rounded-xl bg-red-50 p-3.5 text-xs leading-5 text-red-650 font-medium">
                {error}
              </div>
            )}

            <div
              ref={googleButtonRef}
              className={`flex w-full justify-center ${loading ? "pointer-events-none opacity-60" : ""}`}
            />
            {!GOOGLE_CLIENT_ID && (
              <p className="mt-2 text-center text-[11px] text-slate-400">
                Google Sign-In chưa được cấu hình (thiếu NEXT_PUBLIC_GOOGLE_CLIENT_ID).
              </p>
            )}

            <div className="relative my-7 flex items-center justify-center">
              <div className="w-full border-t border-slate-100" />
              <span className="absolute bg-white px-3 text-[12px] text-slate-400">or</span>
            </div>

            <form onSubmit={handleSubmit} className="space-y-5">
              <div>
                <label htmlFor="email" className="mb-2 block text-[13px] font-semibold text-slate-500">
                  Your work email
                </label>
                <input
                  id="email"
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@yourcompany.com"
                  className="w-full rounded-lg border border-slate-350 bg-white px-3.5 py-3 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800"
                  disabled={loading}
                />
                <span className="mt-2 block text-[11px] leading-normal text-slate-400">
                  Check your account region before signing in.
                </span>
              </div>

              <div>
                <label htmlFor="pass" className="mb-2 block text-[13px] font-semibold text-slate-500">
                  Your password
                </label>
                <div className="relative">
                  <input
                    id="pass"
                    type={showPassword ? "text" : "password"}
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="Enter password"
                    className="w-full rounded-lg border border-slate-350 bg-white px-3.5 py-3 pl-3.5 pr-10 text-[14px] text-slate-900 placeholder-slate-400 outline-none transition focus:border-slate-800"
                    disabled={loading}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    className="absolute right-3.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-655"
                    aria-label={showPassword ? "Hide password" : "Show password"}
                  >
                    {showPassword ? (
                      <svg className="h-[18px] w-[18px] opacity-70" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M13.875 18.825A10.05 10.05 0 0112 19c-4.478 0-8.268-2.943-9.543-7a9.97 9.97 0 011.563-3.029m5.858.908a3 3 0 114.243 4.243M9.878 9.878l4.242 4.242M9.88 9.88l-3.29-3.29m7.532 7.532l3.29 3.29M3 3l3.59 3.59m0 0A9.953 9.953 0 0112 5c4.478 0 8.268 2.943 9.543 7a10.025 10.025 0 01-4.132 5.411m0 0L21 21" />
                      </svg>
                    ) : (
                      <svg className="h-[18px] w-[18px] opacity-70" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" />
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" />
                      </svg>
                    )}
                  </button>
                </div>
              </div>

              <div className="flex items-center justify-between pt-1">
                <label className="flex cursor-pointer select-none items-center gap-2">
                  <input
                    type="checkbox"
                    checked={keepSignedIn}
                    onChange={(e) => setKeepSignedIn(e.target.checked)}
                    className="h-4.5 w-4.5 rounded border-slate-300 text-slate-900 focus:ring-slate-900"
                    disabled={loading}
                  />
                  <span className="text-[13px] font-normal text-slate-400 hover:text-slate-700">
                    Keep me signed in
                  </span>
                </label>
                <a
                  href="/forgot-password"
                  onClick={(e) => {
                    e.preventDefault();
                    const trimmed = email.trim();
                    router.push(
                      trimmed ? `/forgot-password?email=${encodeURIComponent(trimmed)}` : "/forgot-password"
                    );
                  }}
                  className="text-[13px] font-normal text-slate-400 hover:text-slate-700"
                >
                  Forgot your password?
                </a>
              </div>

              <button
                type="submit"
                disabled={!isValid || loading}
                className={[
                  "mt-2 w-full cursor-pointer rounded-full py-4 text-[14px] font-semibold transition",
                  isValid
                    ? "bg-[#111111] text-white hover:bg-[#222222] active:bg-black"
                    : "cursor-not-allowed bg-[#f2f2f2] text-[#a3a3a3]",
                ].join(" ")}
              >
                {loading ? "Signing in..." : "Continue"}
              </button>
            </form>

            <div className="mt-6 text-center">
              <a
                href="/register"
                onClick={(e) => {
                  e.preventDefault();
                  if (redirectUrl.includes("/accept-invite")) {
                    try {
                      const url = new URL(redirectUrl, window.location.origin);
                      const t = url.searchParams.get("token") || "";
                      const em = url.searchParams.get("email") || "";
                      router.push(`/register?inviteToken=${encodeURIComponent(t)}&email=${encodeURIComponent(em)}`);
                    } catch {
                      router.push("/register");
                    }
                  } else {
                    router.push("/register");
                  }
                }}
                className="text-xs text-slate-400 hover:text-slate-700 hover:underline"
              >
                Don&apos;t have an account? Register
              </a>
            </div>
          </div>
        </div>
      </main>

      <footer className="w-full px-6 py-6 pb-9 md:px-[60px]">
        <span className="text-xs text-slate-400">© NexusHub</span>
      </footer>
    </div>
  );
}

export function LoginPage() {
  return (
    <Suspense fallback={<div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center" }}>Đang tải...</div>}>
      <LoginForm />
    </Suspense>
  );
}
