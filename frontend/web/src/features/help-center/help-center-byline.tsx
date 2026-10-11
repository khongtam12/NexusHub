"use client";

import { Avatar } from "@/components/ui/avatar";

export function HelpCenterByline({
  name,
  avatarUrl,
  suffix,
  secondLine,
  size = 28,
}: {
  name?: string | null;
  avatarUrl?: string | null;
  suffix?: string;
  secondLine?: string | null;
  size?: number;
}) {
  if (!name) {
    if (!secondLine && !suffix) return null;
    return (
      <p className="text-sm text-slate-500">{[suffix, secondLine].filter(Boolean).join(" · ")}</p>
    );
  }

  return (
    <div className="flex items-center gap-2.5 text-sm text-slate-600">
      <Avatar name={name} src={avatarUrl} size={size} />
      {secondLine ? (
        <span className="leading-tight">
          <span className="block">By {name}</span>
          <span className="block text-slate-500">{secondLine}</span>
        </span>
      ) : (
        <span>
          By {name}
          {suffix ? ` · ${suffix}` : ""}
        </span>
      )}
    </div>
  );
}
