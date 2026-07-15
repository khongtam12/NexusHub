export function RoutePlaceholder({
  title,
  description,
  eyebrow,
}: {
  title: string;
  description: string;
  eyebrow: string;
}) {
  return (
    <div className="flex min-h-[calc(100vh-8rem)] items-center justify-center px-6 py-10">
      <div className="w-full max-w-4xl rounded-[28px] border border-white/8 bg-white/5 p-8">
        <div className="text-xs font-semibold uppercase tracking-[0.22em] text-slate-400">
          {eyebrow}
        </div>
        <h1 className="mt-4 text-4xl font-semibold tracking-tight text-white">{title}</h1>
        <p className="mt-4 max-w-2xl text-base leading-7 text-slate-300">{description}</p>
        <div className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div className="rounded-2xl border border-white/8 bg-[#11141a] p-5">
            <div className="text-sm font-semibold text-white">Layout ready</div>
            <div className="mt-2 text-sm leading-6 text-slate-400">
              This route now lives under the dashboard shell and matches the sidebar structure.
            </div>
          </div>
          <div className="rounded-2xl border border-white/8 bg-[#11141a] p-5">
            <div className="text-sm font-semibold text-white">Easy to extend</div>
            <div className="mt-2 text-sm leading-6 text-slate-400">
              Replace this placeholder with real business data or keep the current scaffold.
            </div>
          </div>
          <div className="rounded-2xl border border-white/8 bg-[#11141a] p-5">
            <div className="text-sm font-semibold text-white">Consistent shell</div>
            <div className="mt-2 text-sm leading-6 text-slate-400">
              The same frame works for inbox, AI agent, reports, and settings.
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
