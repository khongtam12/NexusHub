"use client";

import { Plus } from "lucide-react";

interface EmailHeaderProps {
  onConnectClick: () => void;
}

export function EmailHeader({ onConnectClick }: EmailHeaderProps) {
  return (
    <div className="flex items-center justify-between gap-4">
      <div>
        <h2 className="text-xl font-bold tracking-tight text-white">Email Channels</h2>
        <p className="text-xs text-slate-400 mt-1">
          Connect support email addresses to receive and reply to customer emails directly from your Inbox.
        </p>
      </div>

      <button
        type="button"
        onClick={onConnectClick}
        className="px-4 py-2 bg-orange-500 hover:bg-orange-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-orange-500/20 active:scale-95 cursor-pointer shrink-0 text-white"
      >
        <Plus className="w-4 h-4" />
        <span>Connect Email Address</span>
      </button>
    </div>
  );
}
