"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import {
  AlertCircle,
  ArrowLeft,
  ChevronDown,
  Loader2,
} from "lucide-react";

import { NexusHubMark } from "@/components/shell/marketing-shell";
import {
  workspaceService,
  COMPANY_SIZE_OPTIONS,
} from "@/services/workspace.service";
import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";
import type { ApiError } from "@/services/api";

export default function CreateWorkspacePage() {
  const router = useRouter();
  const [workspaceName, setWorkspaceName] = useState("");
  const [companySizeBand, setCompanySizeBand] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const user = useAuthStore((state) => state.user);

  const isValid = workspaceName.trim().length >= 2 && companySizeBand !== "";

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid || loading) return;

    setLoading(true);
    setError("");

    try {
      const selectedSize = COMPANY_SIZE_OPTIONS.find(
        (option) => option.value === companySizeBand,
      );
      const newWorkspace = {
        name: workspaceName.trim(),
        companySizeBand,
        expectedAgents: selectedSize?.expectedAgents,
        creatorUserId: user?.id,
      };

      const createdWorkspace =
        await workspaceService.createWorkspace(newWorkspace);

      // Sync sidebar: add new workspace to localStorage and set it as active
      const storedRaw = localStorage.getItem("workspaces");
      const stored: { id: string; name: string }[] = storedRaw
        ? JSON.parse(storedRaw)
        : [];

      const wsId = createdWorkspace.id ?? String(Date.now());
      const updatedList = [
        ...stored,
        { id: wsId, name: createdWorkspace.name },
      ];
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

          <button
            type="button"
            onClick={() => router.back()}
            className="hidden cursor-pointer items-center gap-1.5 rounded-md border-l border-stone-200 pl-4 text-xs font-medium text-stone-500 transition hover:text-stone-900 sm:inline-flex"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
            Back to dashboard
          </button>
        </div>

        <div className="flex items-center gap-2 text-xs text-stone-500">
          <span className="hidden sm:inline">Wrong account?</span>
          <Link
            href="/login"
            className="rounded-full border border-stone-300 bg-white px-4 py-2 text-xs font-semibold text-stone-900 shadow-xs transition hover:border-stone-400 hover:bg-stone-50"
          >
            Switch account
          </Link>
        </div>
      </header>

      <main className="my-auto flex w-full justify-center py-8">
        <div className="w-full max-w-[440px] rounded-2xl border border-stone-200/90 bg-white p-7 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_32px_rgba(15,23,42,0.04)] sm:p-9">
            <div className="mb-7">
              <h2 className="text-[26px] font-semibold tracking-tight text-slate-950">
                Your new workspace
              </h2>
              <p className="mt-1.5 text-sm text-slate-500">
                Set it up in seconds — details can be changed later in workspace
                settings.
              </p>
            </div>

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

            <form onSubmit={handleSubmit} className="space-y-4">
              <div>
                <label
                  htmlFor="workspace-name"
                  className="mb-1.5 block text-[13px] font-medium text-slate-700"
                >
                  Workspace name
                </label>
                <input
                  id="workspace-name"
                  name="organization"
                  type="text"
                  autoComplete="organization"
                  required
                  value={workspaceName}
                  onChange={(e) => setWorkspaceName(e.target.value)}
                  placeholder="Enter a name for your new workspace"
                  disabled={loading}
                  className={[
                    "nexushub-light-input w-full rounded-xl border bg-white px-3.5 py-2.5 text-sm text-slate-900 placeholder-slate-400 outline-none transition",
                    "focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10",
                    error ? "border-red-500" : "border-slate-300",
                  ].join(" ")}
                />
                <p className="mt-1.5 text-xs text-slate-500">
                  Minimum 2 characters.
                </p>
              </div>

              <div>
                <label
                  htmlFor="company-size"
                  className="mb-1.5 block text-[13px] font-medium text-slate-700"
                >
                  Company size
                </label>
                <div className="relative">
                  <select
                    id="company-size"
                    required
                    value={companySizeBand}
                    onChange={(e) => setCompanySizeBand(e.target.value)}
                    disabled={loading}
                    className={[
                      "w-full appearance-none rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 pr-10 text-sm outline-none transition cursor-pointer",
                      "focus:border-slate-900 focus:ring-2 focus:ring-slate-900/10",
                      companySizeBand ? "text-slate-900" : "text-slate-400",
                    ].join(" ")}
                  >
                    <option value="" disabled>
                      Select company size
                    </option>
                    {COMPANY_SIZE_OPTIONS.map((opt) => (
                      <option
                        key={opt.value}
                        value={opt.value}
                        className="text-slate-900"
                      >
                        {opt.label}
                      </option>
                    ))}
                  </select>
                  <ChevronDown
                    className="pointer-events-none absolute right-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                </div>
                <p className="mt-1.5 text-xs leading-5 text-slate-500">
                  Used to personalize onboarding only. Your selected plan
                  controls the actual teammate limit.
                </p>
              </div>

              <button
                type="submit"
                disabled={!isValid || loading}
                id="create-workspace-btn"
                className={[
                  "mt-2 flex w-full items-center justify-center gap-2 rounded-full px-5 py-3.5 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-slate-950",
                  isValid && !loading
                    ? "cursor-pointer bg-[#0B0D12] text-white shadow-xs hover:bg-[#1C222E] active:bg-black"
                    : "cursor-not-allowed bg-slate-200 text-slate-500",
                ].join(" ")}
              >
                {loading && (
                  <Loader2
                    className="h-4 w-4 animate-spin"
                    aria-hidden="true"
                  />
                )}
                <span>
                  {loading ? "Creating workspace..." : "Create new workspace"}
                </span>
              </button>
            </form>

            <div className="mt-6 text-center sm:hidden">
              <button
                type="button"
                onClick={() => router.back()}
                className="inline-flex cursor-pointer items-center gap-1.5 text-xs font-medium text-stone-500 hover:text-stone-900"
              >
                <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
                Back to dashboard
              </button>
            </div>
          </div>
      </main>

      <footer className="mx-auto flex w-full max-w-5xl items-center justify-between text-xs text-stone-400">
        <span>&copy; {new Date().getFullYear()} NexusHub</span>
        <span>You can customize workspace billing and branding after creation.</span>
      </footer>
    </div>
  );
}
