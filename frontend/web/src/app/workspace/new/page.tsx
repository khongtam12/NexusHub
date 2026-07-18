"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { workspaceService, COMPANY_SIZE_OPTIONS } from "@/services/workspace.service";
import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";
import type { ApiError } from "@/services/api";

export default function CreateWorkspacePage() {
  const router = useRouter();
  const [workspaceName, setWorkspaceName] = useState("");
  const [maxAgents, setMaxAgents] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const user = useAuthStore((state) => state.user);

  const isValid = workspaceName.trim().length >= 2 && maxAgents !== null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid || loading) return;

    setLoading(true);
    setError("");

    try {
      const newWorkspace = {
        name: workspaceName.trim(),
        maxAgents: maxAgents!,
        creatorUserId: user?.id,
      };

      const createdWorkspace = await workspaceService.createWorkspace(newWorkspace);

      // Sync sidebar: add new workspace to localStorage and set it as active
      const storedRaw = localStorage.getItem("workspaces");
      const stored: { id: string; name: string }[] = storedRaw
        ? JSON.parse(storedRaw)
        : [];

      const wsId = createdWorkspace.id ?? String(Date.now());
      const updatedList = [...stored, { id: wsId, name: createdWorkspace.name }];
      localStorage.setItem("workspaces", JSON.stringify(updatedList));
      localStorage.setItem("activeWorkspaceId", wsId);
      window.dispatchEvent(new Event("workspace-created"));

      // Persist the newly created workspace as active on the server
      await authService.updateActiveTenant(wsId);

      router.push("/dashboard");
    } catch (err: unknown) {
      const apiErr = err as ApiError;
      setError(apiErr?.message || "Something went wrong. Please try again.");
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen flex-col bg-[#0f1015] font-sans antialiased text-white">
      {/* Header */}
      <header className="flex w-full items-center justify-between px-8 py-5 border-b border-white/5">
        <div className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-white text-black shadow-md">
            <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current">
              <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
            </svg>
          </div>
          <span className="text-[15px] font-semibold text-white/80 tracking-tight">
            AI Helpdesk
          </span>
        </div>

        <div className="flex items-center gap-4 text-[13px] text-slate-400">
          <span>Want to sign in with a different account?</span>
          <Link
            href="/login"
            className="font-semibold text-white underline underline-offset-2 hover:text-slate-300 transition"
          >
            Sign out
          </Link>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex flex-1">
        {/* Left Panel */}
        <div className="hidden lg:flex flex-col justify-center px-16 py-20 w-1/2 border-r border-white/5 relative overflow-hidden">
          {/* Gradient backdrop art */}
          <div className="absolute inset-0 pointer-events-none">
            <div className="absolute top-[-80px] left-[-80px] h-[420px] w-[420px] rounded-full bg-violet-700/10 blur-[120px]" />
            <div className="absolute bottom-[-60px] right-[-60px] h-[320px] w-[320px] rounded-full bg-blue-700/10 blur-[100px]" />
          </div>

          <div className="relative z-10 max-w-[460px]">
            {/* Eyebrow */}
            <div className="mb-5 inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3.5 py-1.5 text-[12px] font-medium text-slate-300">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 animate-pulse" />
              New workspace
            </div>

            <h1
              className="mb-5 text-[38px] font-semibold leading-tight tracking-tight text-white"
              style={{ fontFamily: 'Georgia, Cambria, "Times New Roman", Times, serif' }}
            >
              Create a new workspace
            </h1>

            <p className="mb-8 text-[15px] leading-relaxed text-slate-400">
              A workspace is where you and your team manage projects and
              collaborate. Each workspace requires its own paid{" "}
              <span className="text-sky-400 underline underline-offset-2 cursor-pointer hover:text-sky-300 transition">
                subscription
              </span>
              . You&apos;ll choose a{" "}
              <span className="text-sky-400 underline underline-offset-2 cursor-pointer hover:text-sky-300 transition">
                plan
              </span>{" "}
              after creating the workspace.
            </p>

            {/* Feature list */}
            <ul className="space-y-4">
              {[
                {
                  icon: (
                    <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-5 w-5">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d="M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0z" />
                    </svg>
                  ),
                  title: "Invite your team",
                  desc: "Add teammates and collaborate together on support.",
                },
                {
                  icon: (
                    <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-5 w-5">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z" />
                    </svg>
                  ),
                  title: "Separate data & permissions",
                  desc: "Each workspace has isolated data and access controls.",
                },
                {
                  icon: (
                    <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-5 w-5">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={1.8} d="M13 10V3L4 14h7v7l9-11h-7z" />
                    </svg>
                  ),
                  title: "Powered by AI",
                  desc: "Fin AI Agent ready from day one for instant support.",
                },
              ].map((item) => (
                <li key={item.title} className="flex items-start gap-4">
                  <div className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-white/5 text-slate-300">
                    {item.icon}
                  </div>
                  <div>
                    <div className="text-[14px] font-semibold text-white">{item.title}</div>
                    <div className="mt-0.5 text-[13px] text-slate-500">{item.desc}</div>
                  </div>
                </li>
              ))}
            </ul>
          </div>
        </div>

        {/* Right Panel — Form */}
        <div className="flex flex-1 flex-col items-center justify-center px-8 py-16">
          <div className="w-full max-w-[440px]">
            <div className="mb-8">
              <h2 className="text-[22px] font-semibold text-white tracking-tight">
                Your new workspace
              </h2>
              <p className="mt-1 text-[13px] text-slate-500">
                Set it up in seconds — details can be changed later.
              </p>
            </div>

            <form onSubmit={handleSubmit} className="space-y-5">
              {/* Workspace Name */}
              <div>
                <label
                  htmlFor="workspace-name"
                  className="mb-2 block text-[13px] font-semibold text-slate-400"
                >
                  Workspace name
                </label>
                <input
                  id="workspace-name"
                  type="text"
                  required
                  value={workspaceName}
                  onChange={(e) => setWorkspaceName(e.target.value)}
                  placeholder="Enter a name for your new workspace"
                  disabled={loading}
                  className={[
                    "w-full rounded-xl border bg-[#1a1d26] px-4 py-3 text-[14px] text-white placeholder-slate-600 outline-none transition",
                    "focus:border-slate-500 focus:ring-1 focus:ring-slate-500/30",
                    error ? "border-red-500/50" : "border-white/10 hover:border-white/20",
                  ].join(" ")}
                />
              </div>

              {/* Company Size */}
              <div>
                <label
                  htmlFor="company-size"
                  className="mb-2 block text-[13px] font-semibold text-slate-400"
                >
                  Company size
                </label>
                <div className="relative">
                  <select
                    id="company-size"
                    required
                    value={maxAgents ?? ""}
                    onChange={(e) => setMaxAgents(e.target.value ? Number(e.target.value) : null)}
                    disabled={loading}
                    className={[
                      "w-full appearance-none rounded-xl border bg-[#1a1d26] px-4 py-3 text-[14px] outline-none transition cursor-pointer",
                      "focus:border-slate-500 focus:ring-1 focus:ring-slate-500/30",
                      maxAgents !== null ? "text-white" : "text-slate-600",
                      "border-white/10 hover:border-white/20",
                    ].join(" ")}
                  >
                    <option value="" disabled>
                      Select company size
                    </option>
                    {COMPANY_SIZE_OPTIONS.map((opt) => (
                      <option key={opt.maxAgents} value={opt.maxAgents} className="bg-[#1a1d26] text-white">
                        {opt.label}
                      </option>
                    ))}
                  </select>
                  {/* Custom chevron */}
                  <div className="pointer-events-none absolute right-4 top-1/2 -translate-y-1/2 text-slate-500">
                    <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 9l-7 7-7-7" />
                    </svg>
                  </div>
                </div>
              </div>

              {/* Error */}
              {error && (
                <div className="rounded-xl border border-red-500/20 bg-red-500/10 px-4 py-3 text-[13px] text-red-400">
                  {error}
                </div>
              )}

              {/* Submit */}
              <button
                type="submit"
                disabled={!isValid || loading}
                id="create-workspace-btn"
                className={[
                  "mt-2 w-full rounded-xl py-3.5 text-[14px] font-semibold transition-all duration-200",
                  isValid && !loading
                    ? "bg-white text-slate-950 hover:bg-slate-100 active:bg-slate-200 shadow-[0_0_0_1px_rgba(255,255,255,0.08)] hover:shadow-[0_4px_20px_rgba(255,255,255,0.1)]"
                    : "cursor-not-allowed bg-white/10 text-slate-600",
                ].join(" ")}
              >
                {loading ? (
                  <span className="flex items-center justify-center gap-2">
                    <svg className="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24">
                      <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                      <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
                    </svg>
                    Creating workspace...
                  </span>
                ) : (
                  "Create new workspace"
                )}
              </button>
            </form>

            {/* Legal text */}
            <p className="mt-5 text-center text-[12px] leading-relaxed text-slate-600">
              By creating a workspace, you agree to AI Helpdesk&apos;s{" "}
              <Link
                href="#"
                className="text-slate-400 underline underline-offset-2 hover:text-slate-300 transition"
              >
                Terms of Service
              </Link>{" "}
              and{" "}
              <Link
                href="#"
                className="text-slate-400 underline underline-offset-2 hover:text-slate-300 transition"
              >
                Privacy Policy
              </Link>
              .
            </p>

            {/* Back link */}
            <div className="mt-6 text-center">
              <button
                type="button"
                onClick={() => router.back()}
                className="text-[13px] text-slate-600 hover:text-slate-400 transition flex items-center justify-center gap-1.5 mx-auto"
              >
                <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 19l-7-7 7-7" />
                </svg>
                Back to dashboard
              </button>
            </div>
          </div>
        </div>
      </main>
    </div>
  );
}
