"use client";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D26 -- avatar tron + dong
// byline, dung o ca 3 trang (the category, dau trang category, dau bai viet).
//
// `name` null (khong tra duoc ten, hoac membership-service loi -- xem
// TeammateDirectory fail-soft) thi component nay tra ve null: an han ca dong,
// KHONG hien cho trong hay chu "undefined".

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
      // eslint-disable-next-line @next/next/no-img-element -- avatar la URL tuy y tu membership-service, khong qua next/image loader duoc.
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
  // Vd "1 article" -- noi sau ten bang dau cham giua.
  suffix?: string;
  // Vd "Updated 15 minutes ago" -- xuong dong duoi ten (anh 3).
  secondLine?: string | null;
  size?: number;
}) {
  if (!name) {
    // Khong co ten nhung van co dong thu 2 (vd "Updated ...") thi giu lai
    // rieng dong do -- thong tin thoi gian khong phu thuoc vao viec tra duoc
    // ten hay khong.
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
