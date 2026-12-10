"use client";

import {
  useState,
  useCallback,
  useEffect,
  useRef,
  Suspense,
  type AnimationEvent,
  type FormEvent,
} from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import Script from "next/script";
import {
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  Eye,
  EyeOff,
  Loader2,
} from "lucide-react";

import { NexusHubMark } from "@/components/shell/marketing-shell";
import { authService, type User } from "@/services/auth.service";
import { ApiError } from "@/services/api";
import { getSessionNotice } from "@/lib/session-notice";
import { useLoginSessionError } from "@/hooks/use-login-session-error";
import { useAuthStore } from "@/stores/auth-store";

const GOOGLE_CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const MAX_EMAIL_LENGTH = 320;
const MAX_PASSWORD_LENGTH = 200;

interface FieldErrors {
  email?: string;
  password?: string;
}

interface ParsedLoginError {
  banner?: string;
  fieldErrors?: FieldErrors;
  suggestPasswordReset?: boolean;
}

function resolveSafeRedirect(redirectUrl: string): string {
  return redirectUrl.startsWith("/") && !redirectUrl.startsWith("//")
    ? redirectUrl
    : "/dashboard";
}

function buildRegisterHref(redirectUrl: string): string {
  if (!redirectUrl.includes("/accept-invite")) {
    return "/register";
  }
  try {
    const parsed = new URL(redirectUrl, "http://localhost");
    const token = parsed.searchParams.get("token") ?? "";
    const email = parsed.searchParams.get("email") ?? "";
    return `/register?inviteToken=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}`;
  } catch {
    return "/register";
  }
}

function buildForgotPasswordHref(email: string): string {
  const trimmed = email.trim();
  return trimmed
    ? `/forgot-password?email=${encodeURIComponent(trimmed)}`
    : "/forgot-password";
}

function validateEmailValue(rawValue: string): string | undefined {
  const trimmed = rawValue.trim();
  if (!trimmed) {
    return "Work email is required.";
  }
  if (trimmed.length > MAX_EMAIL_LENGTH) {
    return "Work email must not exceed 320 characters.";
  }
  if (!EMAIL_REGEX.test(trimmed)) {
    return "Enter a valid email address (for example, name@company.com).";
  }
  return undefined;
}

function validatePasswordValue(rawValue: string): string | undefined {
  if (rawValue.trim().length === 0) {
    return "Password is required.";
  }
  if (rawValue.length > MAX_PASSWORD_LENGTH) {
    return "Password must not exceed 200 characters.";
  }
  return undefined;
}

function parseApiFieldErrors(data: unknown): FieldErrors {
  if (!data || typeof data !== "object" || !("fieldErrors" in data)) {
    return {};
  }
  const raw = (data as { fieldErrors?: unknown }).fieldErrors;
  if (!raw || typeof raw !== "object") {
    return {};
  }
  const record = raw as Record<string, unknown>;
  const mapped: FieldErrors = {};
  if (typeof record.email === "string" && record.email.trim()) {
    mapped.email = record.email;
  }
  if (typeof record.password === "string" && record.password.trim()) {
    mapped.password = record.password;
  }
  return mapped;
}

function mapLoginError(
  err: unknown,
  mode: "password" | "google",
): ParsedLoginError {
  if (err instanceof ApiError) {
    const backendFieldErrors = parseApiFieldErrors(err.data);
    if (backendFieldErrors.email || backendFieldErrors.password) {
      return { fieldErrors: backendFieldErrors };
    }

    switch (err.code) {
      case "EMAIL_REQUIRED":
        return { fieldErrors: { email: "Work email is required." } };
      case "INVALID_EMAIL":
        return { fieldErrors: { email: "Enter a valid email address." } };
      case "PASSWORD_REQUIRED":
        return { fieldErrors: { password: "Password is required." } };
      case "PASSWORD_TOO_LONG":
        return {
          fieldErrors: { password: "Password must not exceed 200 characters." },
        };
      case "UNAUTHENTICATED":
      case "USER_NOT_EXISTED":
        return {
          banner:
            "Incorrect email or password. Please check your credentials and try again.",
        };
      case "TOO_MANY_ATTEMPTS":
        return {
          banner:
            "Too many failed sign-in attempts. Wait 15 minutes before trying again or reset your password.",
          suggestPasswordReset: true,
        };
      case "ACCOUNT_SUSPENDED":
        return {
          banner:
            "Your account has been suspended. Please contact your workspace administrator for help.",
        };
      case "GOOGLE_TOKEN_INVALID":
        return {
          banner:
            "Your Google sign-in token expired or is invalid. Please try again.",
        };
      case "GOOGLE_EMAIL_NOT_VERIFIED":
        return {
          banner:
            "Your Google email address is not verified. Verify it with Google and try again.",
        };
      default:
        break;
    }

    if (err.status === 429 || err.code === "RATE_LIMIT_EXCEEDED") {
      const seconds = err.retryAfterSeconds;
      return {
        banner:
          seconds !== null
            ? `Too many sign-in requests. Please try again in ${seconds} ${seconds === 1 ? "second" : "seconds"}.`
            : "Too many sign-in requests. Please try again shortly.",
      };
    }

    if (err.message && err.message !== "Request failed") {
      return { banner: err.message };
    }
  } else if (err instanceof Error && err.message) {
    return { banner: err.message };
  }

  return {
    banner:
      mode === "google"
        ? "Google sign-in failed. Please try again."
        : "Sign-in failed. Please try again.",
  };
}

function postLoginDestination(user: User, redirectUrl: string): string {
  if (user.systemRole && user.systemRole !== "USER") {
    return "/admin";
  }
  if (!user.lastActiveTenantId) {
    return "/workspace/new";
  }
  return resolveSafeRedirect(redirectUrl);
}

function LoginForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const redirectUrl = searchParams.get("redirect") || "/dashboard";
  const authInitialized = useAuthStore((state) => state.initialized);
  const authenticatedUser = useAuthStore((state) => state.user);

  const emailRef = useRef<HTMLInputElement>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const googleButtonRef = useRef<HTMLDivElement>(null);

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);

  const reason = searchParams.get("reason");
  const sessionNotice = getSessionNotice(reason);
  const [bannerError, setBannerError] = useLoginSessionError(reason, "/login");
  const [suggestReset, setSuggestReset] = useState(false);
  const successNotice =
    sessionNotice?.tone === "success" ? sessionNotice.message : "";
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});

  useEffect(() => {
    if (!authInitialized || !authenticatedUser) return;
    router.replace(postLoginDestination(authenticatedUser, redirectUrl));
  }, [authInitialized, authenticatedUser, redirectUrl, router]);

  // Sync browser-autofilled DOM values into React state when Chrome/Edge populates inputs
  // before or without dispatching React's synthetic onChange event.
  const syncAutofilledInputs = useCallback(() => {
    const domEmail = emailRef.current?.value;
    const domPassword = passwordRef.current?.value;
    if (domEmail !== undefined && domEmail !== email) {
      setEmail(domEmail);
    }
    if (domPassword !== undefined && domPassword !== password) {
      setPassword(domPassword);
    }
  }, [email, password]);

  useEffect(() => {
    if (!authInitialized || authenticatedUser) return;
    const shortTimer = window.setTimeout(syncAutofilledInputs, 120);
    const lateTimer = window.setTimeout(syncAutofilledInputs, 450);
    return () => {
      window.clearTimeout(shortTimer);
      window.clearTimeout(lateTimer);
    };
  }, [authInitialized, authenticatedUser, syncAutofilledInputs]);

  const handleAutofillAnimation = (event: AnimationEvent<HTMLInputElement>) => {
    if (event.animationName === "onAutoFillStart") {
      syncAutofilledInputs();
    }
  };

  const handleEmailChange = (value: string) => {
    setEmail(value);
    if (fieldErrors.email) {
      setFieldErrors((prev) => ({ ...prev, email: validateEmailValue(value) }));
    }
    if (bannerError) {
      setBannerError("");
      setSuggestReset(false);
    }
  };

  const handlePasswordChange = (value: string) => {
    setPassword(value);
    if (fieldErrors.password) {
      setFieldErrors((prev) => ({
        ...prev,
        password: validatePasswordValue(value),
      }));
    }
    if (bannerError) {
      setBannerError("");
      setSuggestReset(false);
    }
  };

  const handleEmailBlur = () => {
    const currentEmail = emailRef.current?.value ?? email;
    if (currentEmail !== email) {
      setEmail(currentEmail);
    }
    const emailError = validateEmailValue(currentEmail);
    setFieldErrors((prev) => ({ ...prev, email: emailError }));
  };

  const handlePasswordBlur = () => {
    const currentPassword = passwordRef.current?.value ?? password;
    if (currentPassword !== password) {
      setPassword(currentPassword);
    }
    const passwordError = validatePasswordValue(currentPassword);
    setFieldErrors((prev) => ({ ...prev, password: passwordError }));
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (loading) return;

    const currentEmail = (emailRef.current?.value ?? email).trim();
    const currentPassword = passwordRef.current?.value ?? password;
    setEmail(currentEmail);
    setPassword(currentPassword);

    const nextFieldErrors: FieldErrors = {
      email: validateEmailValue(currentEmail),
      password: validatePasswordValue(currentPassword),
    };

    if (nextFieldErrors.email || nextFieldErrors.password) {
      setFieldErrors(nextFieldErrors);
      setBannerError("");
      setSuggestReset(false);
      if (nextFieldErrors.email) {
        emailRef.current?.focus();
      } else {
        passwordRef.current?.focus();
      }
      return;
    }

    setLoading(true);
    setFieldErrors({});
    setBannerError("");
    setSuggestReset(false);

    try {
      const user = await authService.login({
        email: currentEmail,
        password: currentPassword,
      });
      router.push(postLoginDestination(user, redirectUrl));
    } catch (err: unknown) {
      const parsed = mapLoginError(err, "password");
      if (parsed.fieldErrors) {
        setFieldErrors(parsed.fieldErrors);
        if (parsed.fieldErrors.email) {
          emailRef.current?.focus();
        } else if (parsed.fieldErrors.password) {
          passwordRef.current?.focus();
        }
      }
      if (parsed.banner) {
        setBannerError(parsed.banner);
        setSuggestReset(Boolean(parsed.suggestPasswordReset));
      }
    } finally {
      setLoading(false);
    }
  };

  const handleGoogleCredential = useCallback(
    async (response: GoogleCredentialResponse) => {
      setBannerError("");
      setSuggestReset(false);
      setFieldErrors({});
      setLoading(true);
      try {
        const user = await authService.loginWithGoogle(response.credential);
        router.push(postLoginDestination(user, redirectUrl));
      } catch (err: unknown) {
        const parsed = mapLoginError(err, "google");
        setBannerError(
          parsed.banner || "Google sign-in failed. Please try again.",
        );
      } finally {
        setLoading(false);
      }
    },
    [router, redirectUrl, setBannerError],
  );

  // Render classic OAuth button rather than One Tap prompt() to avoid third-party cookie failures.
  const initializeGoogle = useCallback(() => {
    if (
      !GOOGLE_CLIENT_ID ||
      !window.google?.accounts?.id ||
      !googleButtonRef.current
    ) {
      return;
    }

    window.google.accounts.id.initialize({
      client_id: GOOGLE_CLIENT_ID,
      callback: handleGoogleCredential,
    });

    googleButtonRef.current.innerHTML = "";
    const width = Math.min(
      Math.max(googleButtonRef.current.clientWidth || 356, 260),
      400,
    );
    window.google.accounts.id.renderButton(googleButtonRef.current, {
      theme: "filled_black",
      size: "large",
      shape: "pill",
      text: "signin_with",
      logo_alignment: "left",
      locale: "en",
      width,
    });
  }, [handleGoogleCredential]);

  useEffect(() => {
    initializeGoogle();
  }, [initializeGoogle]);

  if (!authInitialized || authenticatedUser) {
    const statusText = authenticatedUser
      ? "Opening your workspace"
      : "Signing you in";
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#FAF9F6] text-stone-600">
        <div
          className="flex flex-col items-center gap-3"
          role="status"
          aria-live="polite"
        >
          <div className="flex items-center gap-1.5" aria-hidden="true">
            <span className="h-2 w-2 rounded-full bg-stone-800 animate-bounce [animation-delay:-0.3s]" />
            <span className="h-2 w-2 rounded-full bg-stone-800/70 animate-bounce [animation-delay:-0.15s]" />
            <span className="h-2 w-2 rounded-full bg-stone-800/45 animate-bounce" />
          </div>
          <span className="text-sm font-normal tracking-tight text-stone-600">
            {statusText}
          </span>
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col justify-between bg-[#FAF9F6] px-5 py-6 font-sans antialiased text-stone-900 sm:px-10">
      {GOOGLE_CLIENT_ID && (
        <Script
          src="https://accounts.google.com/gsi/client?hl=en"
          strategy="afterInteractive"
          onLoad={initializeGoogle}
        />
      )}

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

        <div className="flex items-center gap-2 text-xs text-stone-500">
          <span className="hidden sm:inline">New to NexusHub?</span>
          <Link
            href={buildRegisterHref(redirectUrl)}
            className="rounded-full border border-stone-300 bg-white px-4 py-2 text-xs font-semibold text-stone-900 shadow-xs transition hover:border-stone-400 hover:bg-stone-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-stone-900"
          >
            Create workspace
          </Link>
        </div>
      </header>

      <main className="my-auto flex w-full justify-center py-8">
        <div className="w-full max-w-[420px] rounded-2xl border border-stone-200/90 bg-white p-7 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_32px_rgba(15,23,42,0.04)] sm:p-9">
          <div className="mb-7 text-center">
            <h1 className="text-[26px] font-semibold tracking-tight text-slate-950">
              Sign in to your account
            </h1>
            <p className="mt-1.5 text-sm text-slate-500">
              Enter your work email and password to access your workspace.
            </p>
          </div>

          {successNotice && !bannerError && (
            <div
              role="status"
              className="mb-5 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 p-3.5 text-xs leading-5 font-medium text-emerald-800"
            >
              <CheckCircle2
                className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600"
                aria-hidden="true"
              />
              <span>{successNotice}</span>
            </div>
          )}

          {bannerError && (
            <div
              role="alert"
              className="mb-5 flex items-start gap-2.5 rounded-xl border border-red-200 bg-red-50 p-3.5 text-xs leading-5 font-medium text-red-700"
            >
              <AlertCircle
                className="mt-0.5 h-4 w-4 shrink-0 text-red-600"
                aria-hidden="true"
              />
              <div>
                <p>{bannerError}</p>
                {suggestReset && (
                  <Link
                    href={buildForgotPasswordHref(email)}
                    className="mt-1 inline-block font-semibold text-red-800 underline underline-offset-2 hover:text-red-950"
                  >
                    Reset your password
                  </Link>
                )}
              </div>
            </div>
          )}

          <div>
            <div
              ref={googleButtonRef}
              className={`flex min-h-[44px] w-full justify-center ${loading ? "pointer-events-none opacity-60" : ""}`}
            />
            {!GOOGLE_CLIENT_ID && (
              <p className="mt-2 rounded-lg border border-dashed border-slate-200 bg-slate-50 px-3 py-2 text-center text-xs text-slate-500">
                Google Sign-In is not configured for this environment.
              </p>
            )}
          </div>

          <div className="relative my-6 flex items-center justify-center">
            <div className="w-full border-t border-slate-200" />
            <span className="bg-white px-3 text-xs font-medium text-slate-400 whitespace-nowrap">
              or sign in with email
            </span>
            <div className="w-full border-t border-slate-200" />
          </div>

          <form onSubmit={handleSubmit} noValidate className="space-y-4">
            <div>
              <label
                htmlFor="email"
                className="mb-1.5 block text-[13px] font-medium text-slate-700"
              >
                Work email
              </label>
              <input
                ref={emailRef}
                id="email"
                name="email"
                type="email"
                inputMode="email"
                autoComplete="email"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                value={email}
                onChange={(e) => handleEmailChange(e.target.value)}
                onBlur={handleEmailBlur}
                onAnimationStart={handleAutofillAnimation}
                placeholder="name@company.com"
                aria-invalid={Boolean(fieldErrors.email)}
                aria-describedby={fieldErrors.email ? "email-error" : undefined}
                disabled={loading}
                className={[
                  "nexushub-light-input w-full rounded-xl border bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder-slate-400 outline-none transition",
                  fieldErrors.email
                    ? "border-red-500 focus:border-red-600 focus:ring-2 focus:ring-red-500/15"
                    : "border-slate-300 focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10",
                ].join(" ")}
              />
              {fieldErrors.email && (
                <p
                  id="email-error"
                  role="alert"
                  className="mt-1.5 text-xs font-medium text-red-600"
                >
                  {fieldErrors.email}
                </p>
              )}
            </div>

            <div>
              <div className="mb-1.5 flex items-center justify-between">
                <label
                  htmlFor="pass"
                  className="text-[13px] font-medium text-slate-700"
                >
                  Password
                </label>
                <Link
                  href={buildForgotPasswordHref(email)}
                  className="text-xs font-medium text-slate-600 transition hover:text-slate-950 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-900 rounded"
                >
                  Forgot password?
                </Link>
              </div>
              <div className="relative">
                <input
                  ref={passwordRef}
                  id="pass"
                  name="password"
                  type={showPassword ? "text" : "password"}
                  autoComplete="current-password"
                  value={password}
                  onChange={(e) => handlePasswordChange(e.target.value)}
                  onBlur={handlePasswordBlur}
                  onAnimationStart={handleAutofillAnimation}
                  placeholder="Enter your password"
                  aria-invalid={Boolean(fieldErrors.password)}
                  aria-describedby={
                    fieldErrors.password ? "password-error" : undefined
                  }
                  disabled={loading}
                  className={[
                    "nexushub-light-input w-full rounded-xl border bg-white py-2.5 pl-3.5 pr-11 text-sm text-slate-900 placeholder-slate-400 outline-none transition",
                    fieldErrors.password
                      ? "border-red-500 focus:border-red-600 focus:ring-2 focus:ring-red-500/15"
                      : "border-slate-300 focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10",
                  ].join(" ")}
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  aria-pressed={showPassword}
                  disabled={loading}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-slate-400 transition hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-slate-900"
                >
                  {showPassword ? (
                    <EyeOff className="h-4 w-4" aria-hidden="true" />
                  ) : (
                    <Eye className="h-4 w-4" aria-hidden="true" />
                  )}
                </button>
              </div>
              {fieldErrors.password && (
                <p
                  id="password-error"
                  role="alert"
                  className="mt-1.5 text-xs font-medium text-red-600"
                >
                  {fieldErrors.password}
                </p>
              )}
            </div>

            <button
              type="submit"
              disabled={loading}
              aria-busy={loading}
              className="mt-2 flex w-full cursor-pointer items-center justify-center gap-2 rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black disabled:cursor-wait disabled:opacity-75 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-950"
            >
              {loading && (
                <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              )}
              <span>{loading ? "Signing in..." : "Continue"}</span>
            </button>
          </form>

          <p className="mt-6 text-center text-xs text-slate-500">
            Don&apos;t have a workspace yet?{" "}
            <Link
              href={buildRegisterHref(redirectUrl)}
              className="font-semibold text-slate-900 underline-offset-2 hover:underline"
            >
              Register
            </Link>
          </p>
        </div>
      </main>

      <footer className="mx-auto flex w-full max-w-5xl items-center justify-between text-xs text-stone-400">
        <span>&copy; {new Date().getFullYear()} NexusHub</span>
        <span>
          Need help? Use Forgot password or contact your workspace admin.
        </span>
      </footer>
    </div>
  );
}

export function LoginPage() {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center bg-[#FAF9F6] text-sm font-medium text-stone-600">
          Loading sign-in...
        </div>
      }
    >
      <LoginForm />
    </Suspense>
  );
}
