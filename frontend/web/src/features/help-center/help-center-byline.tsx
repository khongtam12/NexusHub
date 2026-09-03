"use client";


function initial(name: string): string {
  const trimmed = name.trim();
  return trimmed ? trimmed[0].toUpperCase() : "?";
}

export function HelpCenterAvatar({
  name,
  avatarUrl,
  size = 28,
}: {
  name: string;
  avatarUrl?: string | null;
  size?: number;
}) {
  if (avatarUrl) {
    return (
      <img
        src={avatarUrl}
        alt=""
        width={size}
        height={size}
        className="shrink-0 rounded-full object-cover"
        style={{ width: size, height: size }}
      />
    );
  }
  return (
    <span
      aria-hidden
      className="flex shrink-0 items-center justify-center rounded-full bg-slate-700 font-semibold text-white"
      style={{ width: size, height: size, fontSize: Math.round(size * 0.45) }}
    >
      {initial(name)}
    </span>
  );
}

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
      <HelpCenterAvatar name={name} avatarUrl={avatarUrl} size={size} />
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
