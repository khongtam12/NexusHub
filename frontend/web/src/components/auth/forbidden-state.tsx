"use client";

import Link from "next/link";
import { ShieldAlert } from "lucide-react";

export function ForbiddenState() {
  return (
    <div className="flex min-h-[60vh] flex-col items-center justify-center px-6 text-center">
      <span className="flex h-10 w-10 items-center justify-center rounded-lg border border-[#242A35] bg-[#141820] text-[#8B93A1]">
        <ShieldAlert className="h-5 w-5" />
      </span>
      <h1 className="mt-4 text-lg font-semibold text-[#F5F6F8]">Bạn không có quyền truy cập trang này</h1>
      <p className="mt-1.5 max-w-sm text-sm text-[#8B93A1]">
        Liên hệ chủ sở hữu hoặc quản trị viên workspace để được cấp quyền.
      </p>
      <Link
        href="/dashboard/inbox"
        className="mt-5 inline-flex h-9 items-center rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
      >
        Về Inbox
      </Link>
    </div>
  );
}
