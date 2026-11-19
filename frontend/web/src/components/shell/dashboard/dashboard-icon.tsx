type IconName = "home" | "inbox" | "grid" | "book" | "chart" | "send" | "users" | "gear" | "user";

export function DashboardIcon({ name }: { name: IconName }) {
  switch (name) {
    case "home":
      return (
        <svg
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-4 w-4"
          aria-hidden="true"
        >
          <path d="M3 10.5L12 3l9 7.5" />
          <path d="M5 9.5V20a1 1 0 0 0 1 1h4v-5a1 1 0 0 1 1-1h2a1 1 0 0 1 1 1v5h4a1 1 0 0 0 1-1V9.5" />
        </svg>
      );
    case "inbox":
      return (
        <span className="relative inline-flex h-4 w-4 items-center justify-center">
          <span className="absolute inset-x-0 bottom-0 h-[8px] rounded-b-[4px] border border-current/30" />
          <span className="absolute left-1/2 top-[1px] h-1.5 w-2 -translate-x-1/2 rounded-[2px] border border-current/30" />
        </span>
      );
    case "grid":
      return (
        <span className="grid h-4 w-4 grid-cols-3 gap-0.5">
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
          <span className="h-1.5 w-1.5 rounded-[3px] bg-current" />
        </span>
      );
    case "book":
      return (
        <span className="relative inline-flex h-4 w-4">
          <span className="absolute left-0 top-0 h-full w-[7px] rounded-l-[3px] border border-current/30" />
          <span className="absolute right-0 top-0 h-full w-[7px] rounded-r-[3px] border border-current/30" />
          <span className="absolute left-1/2 top-[2px] h-[10px] w-px -translate-x-1/2 bg-current/30" />
        </span>
      );
    case "chart":
      return (
        <span className="flex h-4 w-4 items-end gap-0.5">
          <span className="h-2 w-1 rounded-t-[2px] bg-current/40" />
          <span className="h-3 w-1 rounded-t-[2px] bg-current/60" />
          <span className="h-4 w-1 rounded-t-[2px] bg-current" />
        </span>
      );
    case "send":
      return (
        <span className="inline-block h-0 w-0 border-l-[11px] border-t-[6px] border-b-[6px] border-l-current/75 border-t-transparent border-b-transparent" />
      );
    case "users":
      return (
        <span className="relative inline-flex h-4 w-4">
          <span className="absolute left-0 top-1 h-2.5 w-2.5 rounded-full border border-current/30 bg-current/10" />
          <span className="absolute right-0 top-0.5 h-3 w-3 rounded-full border border-current/30 bg-current/10" />
        </span>
      );
    case "gear":
      return (
        <span className="relative inline-flex h-4 w-4 items-center justify-center">
          <span className="h-3 w-3 rounded-full border border-current/30" />
          <span className="absolute h-1 w-1 rounded-full bg-current/60" />
        </span>
      );
    case "user":
      return (
        <span className="relative inline-flex h-4 w-4 items-center justify-center">
          <span className="absolute top-0 h-2.5 w-2.5 rounded-full border border-current/30 bg-current/10" />
          <span className="absolute bottom-0 h-1.5 w-3 rounded-t-full border border-current/30 border-b-0 bg-current/10" />
        </span>
      );
  }
}
