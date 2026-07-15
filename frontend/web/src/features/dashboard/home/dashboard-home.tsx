export function DashboardHome() {
  return (
    <div className="h-full overflow-auto p-6 lg:p-8">
      <div className="mx-auto max-w-6xl">
        <div className="mb-6 flex items-center gap-3 text-sm text-slate-400">
          <span className="h-3 w-3 rounded-full border border-slate-500/60" />
          Get set up
          <span className="rounded-full border border-white/10 px-2 py-1 text-xs text-slate-300">
            0 / 4 steps
          </span>
        </div>

        <h1 className="max-w-4xl text-4xl font-semibold tracking-tight text-white sm:text-5xl">
          Get started with AI-first customer support
        </h1>

        <div className="mt-10 grid gap-6 xl:grid-cols-[1.2fr_0.9fr]">
          <section className="rounded-[28px] border border-white/8 bg-[#151922] p-6 shadow-[0_20px_60px_rgba(0,0,0,0.28)]">
            <div className="flex items-center gap-3 text-sm font-semibold text-white">
              <span className="h-4 w-4 rounded-full border border-white/20" />
              Set up channels to connect with your customers
            </div>
            <p className="mt-4 max-w-2xl text-base leading-7 text-slate-300">
              Manage conversations across Messenger, email, phone, WhatsApp, SMS, and social.
              Route each thread straight into the inbox and keep the AI assistant synced.
            </p>

            <div className="mt-6 flex flex-wrap gap-3">
              <button className="rounded-full bg-white px-5 py-3 text-sm font-semibold text-slate-950">
                Set up channels
              </button>
              <button className="rounded-full border border-white/10 px-5 py-3 text-sm font-semibold text-white">
                Learn more
              </button>
            </div>

            <div className="mt-8 divide-y divide-white/8 overflow-hidden rounded-[22px] border border-white/8">
              {[
                "Invite your teammates to collaborate faster",
                "Add content to power your AI and Help Center",
                "Set up Fin to give instant answers",
              ].map((step) => (
                <div key={step} className="flex items-center justify-between bg-[#10141b] px-5 py-4">
                  <div className="flex items-center gap-3">
                    <span className="h-4 w-4 rounded-full border border-slate-500" />
                    <span className="text-sm font-medium text-white">{step}</span>
                  </div>
                  <span className="text-slate-500">›</span>
                </div>
              ))}
            </div>
          </section>

          <aside className="rounded-[28px] border border-white/8 bg-[#151922] p-6 shadow-[0_20px_60px_rgba(0,0,0,0.28)]">
            <div className="text-sm font-semibold uppercase tracking-[0.2em] text-slate-400">
              Preview
            </div>
            <div className="mt-5 rounded-[24px] border border-white/8 bg-[linear-gradient(180deg,#f6f1e4,#d7d0c4)] p-4 text-slate-900">
              <div className="rounded-[22px] bg-white/90 p-4 shadow-lg">
                <div className="text-sm font-semibold">Views</div>
                <div className="mt-4 space-y-3 text-sm">
                  {[
                    ["All channels", "47"],
                    ["Messenger", "21"],
                    ["Email", "14"],
                    ["WhatsApp & Social", "7"],
                    ["Phone & SMS", "5"],
                  ].map(([label, value]) => (
                    <div
                      key={label}
                      className="flex items-center justify-between rounded-2xl bg-slate-100 px-3 py-2"
                    >
                      <span>{label}</span>
                      <span className="text-slate-500">{value}</span>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </aside>
        </div>
      </div>
    </div>
  );
}
