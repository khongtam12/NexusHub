"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { ArrowLeft } from "lucide-react";

function safeInternalReturnPath(raw: string | null): string | null {
  if (!raw) return null;
  if (!raw.startsWith("/dashboard/") || raw.startsWith("//")) return null;
  return raw;
}

export function SettingsReturnBar() {
  const searchParams = useSearchParams();
  const returnTo = safeInternalReturnPath(searchParams.get("returnTo"));
  if (!returnTo) return null;

  const label = returnTo.includes("tab=handoff")
    ? "Back to Team Handoff"
    : "Back to Fin AI Agent";

  return (
    <div className="shrink-0 border-b border-white/[0.06] bg-[#0d0e12] px-6 py-2.5 sm:px-8">
      <Link
        href={returnTo}
        className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/[0.04] px-3 py-1.5 text-xs font-medium text-slate-200 transition hover:bg-white/[0.08] hover:text-white"
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        <span>{label}</span>
      </Link>
    </div>
  );
}

