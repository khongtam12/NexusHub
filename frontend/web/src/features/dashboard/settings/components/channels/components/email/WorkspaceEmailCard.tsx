"use client";

import { useState } from "react";
import { Copy, Check } from "lucide-react";
import { toast } from "@/components/ui/toast";

interface WorkspaceEmailCardProps {
  tenantId?: string;
  emailOverride?: string;
}

export function WorkspaceEmailCard({ tenantId = "74f4a6d62141c", emailOverride }: WorkspaceEmailCardProps) {
  const [copied, setCopied] = useState(false);

  const workspaceEmail = emailOverride || `dwjh59ys@qqq-${tenantId.substring(0, 13)}.intercom-mail.com`;

  const handleCopy = () => {
    navigator.clipboard.writeText(workspaceEmail);
    setCopied(true);
    toast.success("Workspace email address copied to clipboard!");
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="mx-6 mt-6 mb-6 rounded-xl border border-[#353843] bg-[#1D1F28] p-[34px] flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
      {/* Left Column */}
      <div className="space-y-1.5 max-w-[500px]">
        <h3 className="text-[16px] font-bold text-white tracking-tight">Workspace email address</h3>
        <p className="text-[14px] text-[#B8BBC4] leading-[1.45]">
          Every workspace comes with an email address automatically assigned. This is primarily used for setting up email forwarding and troubleshooting.
        </p>
      </div>

      {/* Right Column: Display Field with Copy Icon */}
      <div className="flex items-center gap-2 w-full md:w-auto">
        <div className="flex items-center justify-between h-[34px] bg-[#41444E] rounded-[7px] px-3.5 min-w-[320px] max-w-md border border-[#4F5360]">
          <span className="text-xs font-mono text-[#F2F2F3] truncate select-all">{workspaceEmail}</span>
          <button
            type="button"
            onClick={handleCopy}
            className="ml-3 text-white hover:text-orange-400 p-1 rounded transition cursor-pointer shrink-0"
            title="Copy to clipboard"
          >
            {copied ? (
              <Check className="w-4 h-4 text-emerald-400" />
            ) : (
              <Copy className="w-4 h-4 text-white" />
            )}
          </button>
        </div>
      </div>
    </div>
  );
}
