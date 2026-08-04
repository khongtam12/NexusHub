"use client";

import { useState, Suspense } from "react";
import { useRouter, useSearchParams } from "next/navigation";

import { authService } from "@/services/auth.service";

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
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [keepSignedIn, setKeepSignedIn] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [region, setRegion] = useState("US United States");
  const [showRegionDropdown, setShowRegionDropdown] = useState(false);

  const isValid = email.includes("@") && password.length >= 6;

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

  const handleGoogleSignIn = async () => {
    setError("Google Sign-In chưa được hỗ trợ. Vui lòng đăng nhập bằng email và mật khẩu.");
  };

  return (
    <div className="flex min-h-screen flex-col bg-white font-sans antialiased text-slate-800">
      <header className="flex w-full items-center justify-between px-6 py-5 md:px-[60px]">
        <div className="flex items-center">
          <div
            className="cursor-pointer flex h-9 w-9 items-center justify-center rounded-lg bg-black text-white"
            aria-label="Intercom Logo"
            onClick={() => router.push("/")}
          >
            <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current">
              <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
            </svg>
          </div>
        </div>

        <button
          onClick={() => alert("Redirecting to registration...")}
          className="rounded-full border border-slate-900 bg-white px-5 py-2 text-[13px] font-semibold text-slate-950 shadow-sm transition hover:bg-slate-50"
        >
          Join Intercom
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

          <div className="rounded-[20px] border border-slate-100 bg-white p-8 px-9 shadow-[0_8px_40px_rgba(0,0,0,0.03)]">
            <h1
              className="mb-8 text-center font-serif text-[32px] font-normal tracking-tight text-[#111111]"
              style={{ fontFamily: 'Georgia, Cambria, "Times New Roman", Times, serif' }}
            >
              Sign in to your account
            </h1>

            {error && (
              <div className="mb-5 rounded-xl bg-red-50 p-3.5 text-xs leading-5 text-red-650 font-medium">
                {error}
              </div>
            )}

            <button
              type="button"
              onClick={handleGoogleSignIn}
              disabled={loading}
              className="flex w-full cursor-pointer items-center justify-center gap-3 rounded-full bg-[#111111] py-3.5 text-[14px] font-semibold text-white shadow-sm transition hover:bg-[#222222] active:bg-[#000000]"
            >
              <svg className="h-[18px] w-[18px]" viewBox="0 0 24 24">
                <path fill="#ea4335" d="M12 5.04c1.66 0 3.2.57 4.38 1.69l3.27-3.27C17.67 1.54 14.98 0 12 0 7.35 0 3.37 2.67 1.48 6.56l3.86 3C6.26 6.94 8.91 5.04 12 5.04z" />
                <path fill="#4285f4" d="M23.49 12.27c0-.81-.07-1.59-.2-2.36H12v4.51h6.46c-.29 1.48-1.14 2.73-2.4 3.56l3.77 2.92c2.2-2.03 3.66-5.02 3.66-8.63z" />
                <path fill="#fbbc05" d="M5.34 14.28c-.25-.74-.39-1.53-.39-2.35 0-.82.14-1.61.39-2.35L1.48 6.56C.54 8.2.01 10.04.01 12s.53 3.8 1.47 5.44l3.86-3.16z" />
                <path fill="#34a853" d="M12 24c3.24 0 5.97-1.07 7.96-2.91l-3.77-2.92c-1.05.7-2.39 1.13-4.19 1.13-3.09 0-5.74-1.9-6.66-4.52l-3.86 3C3.37 21.33 7.35 24 12 24z" />
              </svg>
              <span>Sign in with Google</span>
            </button>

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
                  href="#"
                  onClick={(e) => {
                    e.preventDefault();
                    alert("Instructions sent to email.");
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
                href="#"
                onClick={(e) => {
                  e.preventDefault();
                  alert("Redirecting to SAML single sign-on...");
                }}
                className="text-xs text-slate-400 hover:text-slate-700 hover:underline"
              >
                Sign in with SAML SSO
              </a>
            </div>
          </div>
        </div>
      </main>

      <footer className="w-full px-6 py-6 pb-9 md:px-[60px]">
        <a
          href="#"
          onClick={(e) => {
            e.preventDefault();
            alert("Opening Privacy Policy...");
          }}
          className="flex w-fit items-center gap-1.5 text-xs text-slate-400 hover:text-slate-600"
        >
          <span className="inline-flex items-center rounded border border-blue-500/30 bg-sky-50/50 px-1 py-0.5 text-[9px] font-bold text-sky-500">
            ✓ Choices
          </span>
          <span>Your Privacy Choices</span>
        </a>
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
