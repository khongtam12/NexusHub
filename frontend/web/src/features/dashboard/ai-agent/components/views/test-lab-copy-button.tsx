"use client";

import { useState } from "react";
import { Check, Copy } from "lucide-react";
import { toast } from "sonner";

export function TestLabCopyButton({
  text,
  className = "",
  label = "Copy message",
}: {
  text: string;
  className?: string;
  label?: string;
}) {
  const [copied, setCopied] = useState(false);

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      toast.success("Message copied");
      window.setTimeout(() => setCopied(false), 1600);
    } catch {
      toast.error("Could not copy the message");
    }
  }

  return (
    <button
      type="button"
      onClick={(event) => {
        event.stopPropagation();
        void copy();
      }}
      className={`inline-flex h-7 w-7 items-center justify-center rounded-md border border-[#343D4C] bg-[#0B0D12]/85 text-[#AEB6C4] opacity-0 shadow-sm transition hover:bg-[#242A35] hover:text-[#F5F6F8] focus-visible:opacity-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] group-hover:opacity-100 ${className}`}
      aria-label={copied ? "Message copied" : label}
      title={copied ? "Copied" : label}
    >
      {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
    </button>
  );
}
