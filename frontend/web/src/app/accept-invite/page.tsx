"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Loader2,
  Lock,
  UserPlus,
  Users,
} from "lucide-react";

import { NexusHubMark } from "@/components/shell/marketing-shell";
import { membershipService } from "@/services/membership.service";
import { ApiError } from "@/services/api";

type Status =
  | "loading"
  | "success"
  | "not_found"
  | "expired"
  | "already_used"
  | "user_not_found"
  | "unauthorized"
  | "plan_limit"
  | "error";

interface StatusConfig {
  title: string;
  description: string;
  badgeClass: string;
  icon: React.ReactNode;
}

const STATUS_CONFIG: Record<Status, StatusConfig> = {
  loading: {
    title: "Verifying your invitation...",
    description:
      "Please wait a moment while we check the invitation link and workspace access.",
    badgeClass: "border-slate-200 bg-slate-50 text-slate-700",
    icon: <Loader2 className="h-7 w-7 animate-spin" aria-hidden="true" />,
  },
  success: {
    title: "Invitation accepted",
    description:
      "You are now a member of the workspace. Redirecting you to the dashboard...",
    badgeClass: "border-emerald-200 bg-emerald-50 text-emerald-700",
    icon: <CheckCircle2 className="h-7 w-7" aria-hidden="true" />,
  },
  not_found: {
    title: "Invitation not found",
    description:
      "This link is invalid, no longer exists, or was revoked by a workspace administrator.",
    badgeClass: "border-red-200 bg-red-50 text-red-700",
    icon: <AlertCircle className="h-7 w-7" aria-hidden="true" />,
  },
  expired: {
    title: "Invitation expired",
    description:
      "This 24-hour invitation link has expired. Ask a workspace admin to send a new invite.",
    badgeClass: "border-amber-200 bg-amber-50 text-amber-700",
    icon: <Clock className="h-7 w-7" aria-hidden="true" />,
  },
  already_used: {
    title: "Invitation already accepted",
    description:
      "You have already joined this workspace. Sign in to open your dashboard.",
    badgeClass: "border-sky-200 bg-sky-50 text-sky-700",
    icon: <CheckCircle2 className="h-7 w-7" aria-hidden="true" />,
  },
  user_not_found: {
    title: "Account setup required",
    description:
      "This email does not have a NexusHub account yet. Create an account to accept the invite.",
    badgeClass: "border-sky-200 bg-sky-50 text-sky-700",
    icon: <UserPlus className="h-7 w-7" aria-hidden="true" />,
  },
  unauthorized: {
    title: "Signed-in account mismatch",
    description:
      "The currently signed-in account does not match the invited email address. Sign out and sign in with the invited email.",
    badgeClass: "border-amber-200 bg-amber-50 text-amber-700",
    icon: <Lock className="h-7 w-7" aria-hidden="true" />,
  },
  plan_limit: {
    title: "Workspace teammate limit reached",
    description:
      "This workspace cannot accept another active teammate on its current plan. Ask a workspace owner to review the plan, then try this invitation again.",
    badgeClass: "border-amber-200 bg-amber-50 text-amber-700",
    icon: <Users className="h-7 w-7" aria-hidden="true" />,
  },
  error: {
    title: "Unable to process invitation",
    description:
      "Something went wrong while checking this invitation. Please try signing in or try again later.",
    badgeClass: "border-red-200 bg-red-50 text-red-700",
    icon: <AlertCircle className="h-7 w-7" aria-hidden="true" />,
  },
};

function AcceptInviteContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const token = searchParams.get("token") ?? "";
  const email = searchParams.get("email") ?? "";
  const [status, setStatus] = useState<Status>(() =>
    token ? "loading" : "not_found",
  );
  const [tenantId, setTenantId] = useState<string | null>(null);
  const acceptance = useRef<{
    token: string;
    request: ReturnType<typeof membershipService.acceptInvitation>;
  } | null>(null);

  useEffect(() => {
    if (!token) return;

    // Reuse the in-flight request when React re-runs the effect.
    const pending = acceptance.current?.token === token
      ? acceptance.current
      : { token, request: membershipService.acceptInvitation(token) };
    acceptance.current = pending;
    let disposed = false;
    let redirectTimer: ReturnType<typeof setTimeout> | undefined;

    pending.request
      .then((res) => {
        if (disposed) return;
        setTenantId(res.tenantId);
        setStatus("success");
        redirectTimer = setTimeout(() => {
          router.replace("/dashboard");
        }, 2000);
      })
      .catch((err: unknown) => {
        if (disposed) return;
        if (err instanceof ApiError) {
          if (err.status === 404) {
            const msg = err.message?.toLowerCase() ?? "";
            if (msg.includes("user")) {
              router.replace(
                `/register?inviteToken=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}`,
              );
              return;
            }
            setStatus("not_found");
          } else if (err.status === 410) {
            setStatus("expired");
          } else if (err.status === 409) {
            if (
              (err.data &&
                typeof err.data === "object" &&
                (err.data as { error?: unknown }).error ===
                  "AGENT_LIMIT_REACHED") ||
              err.message.toLowerCase().includes("active teammate limit")
            ) {
              setStatus("plan_limit");
            } else {
              setStatus("already_used");
            }
          } else if (err.status === 401) {
            const currentUrl = window.location.href;
            router.replace(`/login?redirect=${encodeURIComponent(currentUrl)}`);
          } else if (err.status === 403) {
            setStatus("unauthorized");
          } else {
            setStatus("error");
          }
        } else {
          setStatus("error");
        }
      });
    return () => {
      disposed = true;
      clearTimeout(redirectTimer);
    };
  }, [email, token, router]);

  const config = STATUS_CONFIG[status];

  return (
    <div className="flex min-h-screen flex-col justify-between bg-[#FAFAFB] px-5 py-6 font-sans antialiased text-slate-900 sm:px-10">
      <header className="mx-auto flex w-full max-w-5xl items-center justify-between">
        <Link
          href="/"
          className="inline-flex items-center gap-2.5 rounded-lg text-slate-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-900"
        >
          <NexusHubMark />
          <span className="text-sm font-semibold tracking-tight text-slate-950">
            NexusHub
          </span>
        </Link>

        <Link
          href="/login"
          className="rounded-full border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-900 shadow-xs transition hover:border-slate-400 hover:bg-slate-50"
        >
          Sign in
        </Link>
      </header>

      <main className="my-auto flex w-full justify-center py-10">
        <div className="w-full max-w-[440px] rounded-2xl border border-slate-200/90 bg-white p-8 text-center shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_32px_rgba(15,23,42,0.04)]">
          <div className="mb-6 flex justify-center">
            <div
              className={`flex h-16 w-16 items-center justify-center rounded-2xl border ${config.badgeClass}`}
            >
              {config.icon}
            </div>
          </div>

          <h1 className="text-xl font-semibold tracking-tight text-slate-950">
            {config.title}
          </h1>
          <p className="mt-2.5 text-sm leading-6 text-slate-500">
            {config.description}
          </p>

          {status !== "loading" && status !== "success" && (
            <div className="mt-7">
              {status === "user_not_found" ? (
                <button
                  id="btn-register"
                  type="button"
                  onClick={() => {
                    const tok = searchParams.get("token") ?? "";
                    const em = searchParams.get("email") ?? "";
                    router.replace(
                      `/register?inviteToken=${encodeURIComponent(tok)}&email=${encodeURIComponent(em)}`,
                    );
                  }}
                  className="w-full cursor-pointer rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black"
                >
                  Create account now
                </button>
              ) : (
                <button
                  id="btn-go-login"
                  type="button"
                  onClick={() => router.replace("/login")}
                  className="w-full cursor-pointer rounded-full bg-[#0B0D12] px-5 py-3.5 text-sm font-semibold text-white shadow-xs transition hover:bg-[#1C222E] active:bg-black"
                >
                  Go to sign in
                </button>
              )}
            </div>
          )}

          {status === "success" && tenantId && (
            <div className="mt-6 flex items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-left">
              <span className="text-[11px] font-semibold tracking-wide text-slate-500 uppercase">
                Workspace ID
              </span>
              <code className="font-mono text-xs font-medium text-slate-900">
                {tenantId}
              </code>
            </div>
          )}
        </div>
      </main>

      <footer className="mx-auto flex w-full max-w-5xl items-center justify-between text-xs text-slate-400">
        <span>&copy; {new Date().getFullYear()} NexusHub</span>
        <span>Invitation verification</span>
      </footer>
    </div>
  );
}

export default function AcceptInvitePage() {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center bg-[#FAFAFB] text-sm font-medium text-slate-600">
          Loading invitation...
        </div>
      }
    >
      <AcceptInviteContent />
    </Suspense>
  );
}
