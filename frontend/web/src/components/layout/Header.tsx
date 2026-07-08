"use client";

import { useRouter } from "next/navigation";
import { useCallback } from "react";
import Container from "@/components/layout/Container";

export default function Header() {
  const router = useRouter();

  const goDashboard = useCallback(() => {
    router.push("/dashboard");
  }, [router]);

  return (
    <div className="sticky top-0 z-30 bg-white/80 backdrop-blur border-b border-slate-200">
      <Container className="h-16 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="h-9 w-9 rounded-xl bg-slate-900 text-white flex items-center justify-center font-bold">
            AI
          </div>
          <div>
            <div className="font-semibold text-slate-900">AI Helpdesk</div>
            <div className="text-xs text-slate-500">SaaS for support teams</div>
          </div>
        </div>

        <nav className="hidden md:flex items-center gap-6 text-sm text-slate-700">
          <button className="hover:text-slate-900" type="button">
            Product
          </button>
          <button className="hover:text-slate-900" type="button">
            Features
          </button>
          <button className="hover:text-slate-900" type="button">
            Pricing
          </button>
          <button className="hover:text-slate-900" type="button">
            Docs
          </button>
          <button className="hover:text-slate-900" type="button">
            Blog
          </button>
        </nav>

        <div className="flex items-center gap-3">
          <button
            className="text-sm text-slate-700 hover:text-slate-900 px-3 py-2 rounded-lg"
            type="button"
            onClick={() => router.push("/login")}
          >
            Login
          </button>
          <button
            type="button"
            onClick={goDashboard}
            className="px-4 py-2 rounded-xl bg-slate-900 text-white text-sm font-medium shadow-sm hover:bg-slate-800 transition"
          >
            Start Free Trial
          </button>
        </div>
      </Container>
    </div>
  );
}

