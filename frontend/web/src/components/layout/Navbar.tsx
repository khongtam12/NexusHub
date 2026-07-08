"use client";

import { useRouter } from "next/navigation";
import Container from "@/components/layout/Container";

export default function Navbar() {
  const router = useRouter();

  return (
    <header
      className="fixed left-[260px] top-0 right-0 h-16 bg-[#111827] border-b border-white/10 z-20"
    >
      <Container className="h-16">
        <div className="h-16 flex items-center justify-between gap-4">
          <div className="hidden sm:flex items-center gap-3 flex-1">
            <div className="text-slate-300 text-sm">Search</div>
            <div className="h-9 w-[420px] rounded-lg bg-white/5 border border-white/10" />
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => router.push("/dashboard/inbox")}
              className="p-2 rounded-lg bg-white/5 hover:bg-white/10 text-slate-200"
              aria-label="Inbox"
            >
              🔔
            </button>
            <button
              type="button"
              onClick={() => router.push("/dashboard/settings")}
              className="p-2 rounded-lg bg-white/5 hover:bg-white/10 text-slate-200"
              aria-label="Theme"
            >
              ☾
            </button>

            <div className="flex items-center gap-3 pl-2 border-l border-white/10">
              <div className="h-9 w-9 rounded-full bg-white/10 border border-white/10" />
              <div className="hidden md:block">
                <div className="text-slate-100 text-sm leading-4 font-medium">
                  Demo User
                </div>
                <div className="text-slate-400 text-xs leading-4">Admin</div>
              </div>
            </div>
          </div>
        </div>
      </Container>
    </header>
  );
}

