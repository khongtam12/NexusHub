"use client";

interface InboxSidebarProps {
  inboxCategory: string;
  onSelectCategory: (category: string) => void;
}

export function InboxSidebar({ inboxCategory, onSelectCategory }: InboxSidebarProps) {
  return (
    <section className="flex flex-col bg-[#0c0d11] p-3 overflow-y-auto no-scrollbar">
      <div className="flex items-center justify-between px-2 pb-3 pt-1">
        <div className="text-lg font-bold tracking-tight text-white">Inbox</div>
        <button className="flex h-8 w-8 items-center justify-center rounded-xl bg-white/10 text-lg hover:bg-white/20 transition">
          +
        </button>
      </div>

      {/* Search box */}
      <div className="relative mb-4 px-2">
        <input
          type="text"
          placeholder="Search..."
          className="w-full rounded-xl bg-white/5 border border-white/5 pl-8 pr-3 py-1.5 text-xs placeholder-slate-500 outline-none focus:border-white/10"
        />
        <span className="absolute left-4 top-1/2 -translate-y-1/2 text-slate-500 text-xs">⌕</span>
      </div>

      {/* Categories */}
      <div className="space-y-0.5 mb-6">
        {[
          { name: "Your inbox", count: "4" },
          { name: "Mentions", count: "0" },
          { name: "Created by you", count: "0" },
          { name: "All", count: "4" },
          { name: "Unassigned", count: "0" },
          { name: "Spam", count: "0" },
        ].map((cat) => (
          <button
            key={cat.name}
            onClick={() => onSelectCategory(cat.name)}
            className={[
              "flex w-full items-center justify-between rounded-xl px-3 py-2 text-left text-xs font-semibold transition-colors",
              inboxCategory === cat.name
                ? "bg-white/10 text-white"
                : "text-slate-400 hover:bg-white/5 hover:text-white",
            ].join(" ")}
          >
            <span>{cat.name}</span>
            {cat.count && (
              <span className="rounded-full bg-white/5 px-1.5 py-0.5 text-[10px] text-slate-400">
                {cat.count}
              </span>
            )}
          </button>
        ))}
      </div>

      {/* Groups list accordions */}
      <div className="space-y-4 text-xs font-semibold text-slate-400">
        <div>
          <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
            <span className="text-[10px] uppercase tracking-wider">Service Queue</span>
            <span className="opacity-0 group-hover:opacity-100 transition-opacity">+</span>
          </div>
          <div className="space-y-0.5 pl-3">
            {["All conversations", "Resolved", "Needs teammate input", "Escalated & Handoff", "Pending"].map((sub) => (
              <button key={sub} className="block w-full py-1 text-left hover:text-white transition">
                • {sub}
              </button>
            ))}
          </div>
        </div>

        <div>
          <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
            <span className="text-[10px] uppercase tracking-wider">Team inboxes</span>
            <span>+</span>
          </div>
        </div>
      </div>

      {/* Setup Box */}
      <div className="mt-auto p-2.5 bg-gradient-to-br from-indigo-950/40 to-slate-900 rounded-2xl border border-white/5">
        <div className="text-[11px] font-semibold text-indigo-400">Connected Channels</div>
        <p className="text-[10px] text-slate-400 mt-1 leading-normal">
          Message Service Backend is listening on port 8087 (Golang + MongoDB).
        </p>
      </div>
    </section>
  );
}
