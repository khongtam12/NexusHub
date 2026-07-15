export function DashboardBanner() {
  return (
    <div className="flex items-center justify-between rounded-[22px] border border-white/8 bg-[#3a3157] px-5 py-4 text-sm text-white shadow-[0_20px_40px_rgba(0,0,0,0.28)]">
      <div className="max-w-4xl leading-6">
        <span className="font-medium">Your Advanced trial ends in 8 days.</span>{" "}
        Subscribe now for over 35% off Essential seats.
      </div>
      <div className="flex items-center gap-3">
        <a href="#" className="hidden font-semibold underline-offset-4 hover:underline sm:inline">
          Apply for a 93% Early Stage discount
        </a>
        <button
          type="button"
          className="rounded-full bg-white px-4 py-2 text-sm font-semibold text-slate-950 shadow-sm transition hover:bg-slate-100"
        >
          Buy Intercom
        </button>
      </div>
    </div>
  );
}
