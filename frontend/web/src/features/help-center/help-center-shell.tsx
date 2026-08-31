"use client";

import { useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { SearchOutlined } from "@ant-design/icons";
import { knowledgePublicService, type PublicHelpCenterSettings } from "@/services/knowledge-public.service";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D22/D23 -- vo rieng cua
// trang Help Center. Truoc day 2 route /help/** boc MarketingHeader/
// MarketingFooter cua NexusHub: khach hang cuoi cua tenant nhin thay nav
// "Product/Pricing" va nut "Start trial"/"View dashboard" dan thang vao
// dashboard noi bo -- sai doi tuong nguoi xem.
//
// KHONG dat hero vao layout.tsx: layout la server component, con siteName/
// tagline phai fetch client-side (route public khong co session, dung axios
// tran -- xem knowledge-public.service.ts).
//
// D20 -- mau dai hero la HANG SO o day, khong con la cai dat theo tenant.
const HERO_CLASS = "bg-slate-950 text-white";

const DEFAULT_SETTINGS: PublicHelpCenterSettings = {
  siteName: "Help Center",
  tagline: "Browse articles and guides.",
};

interface HelpCenterShellProps {
  tenantId: string;
  children: ReactNode;
  // Chi trang chu co dong tieu de lon giua hero (anh 1). Trang category va
  // trang bai viet chi co ten site + o tim kiem (anh 2, anh 3).
  showHeadline?: boolean;
  // Trang chu truyen 2 prop nay de o tim kiem loc tai cho. Cac trang khac bo
  // trong -> go xong Enter se dieu huong ve trang chu kem ?q= (D33).
  searchValue?: string;
  onSearchChange?: (value: string) => void;
}

export function HelpCenterShell({
  tenantId,
  children,
  showHeadline = false,
  searchValue,
  onSearchChange,
}: HelpCenterShellProps) {
  const router = useRouter();
  const [settings, setSettings] = useState<PublicHelpCenterSettings>(DEFAULT_SETTINGS);
  const [localSearch, setLocalSearch] = useState(searchValue ?? "");

  useEffect(() => {
    knowledgePublicService
      .getSettings(tenantId)
      .then(setSettings)
      .catch(() => {
        /* giu DEFAULT_SETTINGS -- hero khong duoc trong khi settings loi */
      });
  }, [tenantId]);

  const isControlled = typeof onSearchChange === "function";
  const value = isControlled ? searchValue ?? "" : localSearch;

  const handleChange = (next: string) => {
    if (isControlled) {
      onSearchChange!(next);
      return;
    }
    setLocalSearch(next);
  };

  const handleSubmit = () => {
    if (isControlled) return;
    const term = localSearch.trim();
    router.push(term ? `/help/${tenantId}?q=${encodeURIComponent(term)}` : `/help/${tenantId}`);
  };

  return (
    <div className="flex min-h-screen flex-col bg-white">
      <header className={HERO_CLASS}>
        <div className="mx-auto w-full max-w-5xl px-4 pb-10 pt-6 sm:px-6 lg:px-8">
          <Link href={`/help/${tenantId}`} className="text-sm font-semibold tracking-tight hover:opacity-80">
            {settings.siteName}
          </Link>

          {showHeadline && settings.tagline && (
            <h1 className="mx-auto mt-10 max-w-2xl text-center text-3xl font-semibold tracking-tight sm:text-4xl">
              {settings.tagline}
            </h1>
          )}

          <div className={showHeadline ? "mx-auto mt-8 max-w-xl" : "mt-6"}>
            <div className="flex items-center gap-3 rounded-2xl bg-white/10 px-5 py-3.5 transition focus-within:bg-white/15">
              <SearchOutlined className="text-white/60" />
              <input
                type="search"
                value={value}
                onChange={(e) => handleChange(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") handleSubmit();
                }}
                placeholder="Search for articles…"
                aria-label="Search for articles"
                className="w-full bg-transparent text-base text-white placeholder:text-white/60 focus:outline-none"
              />
            </div>
          </div>
        </div>
      </header>

      <main className="flex-1">{children}</main>

      <footer className="py-10 text-center text-sm text-slate-400">{settings.siteName}</footer>
    </div>
  );
}
