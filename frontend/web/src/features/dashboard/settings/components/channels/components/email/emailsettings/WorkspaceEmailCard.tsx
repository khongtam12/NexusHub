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

  const workspaceEmail = emailOverride || `support-${tenantId.substring(0, 12)}@mail.nexushub.app`;

  const handleCopy = () => {
    navigator.clipboard.writeText(workspaceEmail);
    setCopied(true);
    toast.success("Workspace email address copied to clipboard!");
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="rounded-2xl border border-slate-800/80 bg-[#14151b] p-6 flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
      <div className="space-y-1 max-w-lg">
        <h3 className="text-sm font-semibold text-white tracking-tight">Workspace email address</h3>
        <p className="text-xs text-slate-400 leading-relaxed">
          Every workspace comes with an email address automatically assigned. This is primarily used for setting up email forwarding and troubleshooting.
        </p>
      </div>

      <div className="flex items-center gap-2 w-full md:w-auto">
        <div className="flex items-center justify-between h-9 bg-[#090a0d] rounded-xl px-3.5 min-w-[280px] max-w-md border border-slate-800">
          <span className="text-xs font-mono text-slate-200 truncate select-all">{workspaceEmail}</span>
          <button
            type="button"
            onClick={handleCopy}
            className="ml-3 text-slate-400 hover:text-orange-400 p-1 rounded transition cursor-pointer shrink-0"
            title="Copy to clipboard"
          >
            {copied ? (
              <Check className="w-3.5 h-3.5 text-emerald-400" />
            ) : (
              <Copy className="w-3.5 h-3.5" />
            )}
          </button>
        </div>
      </div>
    </div>
  );
}
