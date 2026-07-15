export function AIAgentPageFeature() {
  return (
    <div className="h-full overflow-auto p-6 lg:p-8">
      <div className="mx-auto max-w-6xl">
        <div className="text-center">
          <div className="mx-auto inline-flex items-center gap-2 rounded-full border border-white/8 bg-white/5 px-4 py-2 text-sm text-slate-300">
            <span className="h-2 w-2 rounded-full bg-emerald-400" />
            Fin AI Agent
          </div>
          <h1 className="mt-6 text-4xl font-semibold tracking-tight text-white sm:text-5xl">
            One agent for the entire customer journey
          </h1>
          <p className="mx-auto mt-4 max-w-2xl text-base leading-7 text-slate-400">
            Fin switches between roles to support customers at every stage, from service to sales
            to ecommerce.
          </p>
        </div>

        <div className="mt-10 grid gap-4 lg:grid-cols-3">
          {[
            {
              title: "Service",
              tone: "from-orange-300 to-rose-200",
              subtitle: "Support your customers.",
              points: ["Provide instant support", "Resolve complex queries", "Across every channel"],
            },
            {
              title: "Sales",
              tone: "from-indigo-300 to-sky-200",
              subtitle: "Acquire new customers.",
              points: ["Engage B2B prospects", "Guide product discovery", "Qualify and route leads"],
            },
            {
              title: "Ecommerce",
              tone: "from-lime-300 to-emerald-200",
              subtitle: "Engage your shoppers.",
              points: ["All service capabilities", "Advanced product discovery", "Only for Shopify"],
            },
          ].map((card) => (
            <article
              key={card.title}
              className="overflow-hidden rounded-[28px] border border-white/8 bg-[#151922]"
            >
              <div className={`h-56 bg-gradient-to-br ${card.tone} p-5`}>
                <div className="flex h-full items-end rounded-[24px] bg-white/90 p-4 text-slate-900 shadow-lg">
                  <div>
                    <div className="text-sm font-semibold uppercase tracking-[0.2em]">
                      {card.title}
                    </div>
                    <div className="mt-2 text-sm">{card.subtitle}</div>
                  </div>
                </div>
              </div>
              <div className="space-y-4 p-5">
                <div className="text-xl font-semibold text-white">{card.title}</div>
                <div className="text-sm leading-6 text-slate-400">{card.subtitle}</div>
                <ul className="space-y-2 text-sm text-slate-300">
                  {card.points.map((point) => (
                    <li key={point} className="flex items-start gap-3">
                      <span className="mt-1 h-2 w-2 rounded-full bg-white/50" />
                      <span>{point}</span>
                    </li>
                  ))}
                </ul>
                <button className="rounded-full bg-white px-5 py-2.5 text-sm font-semibold text-slate-950">
                  Get started
                </button>
              </div>
            </article>
          ))}
        </div>
      </div>
    </div>
  );
}
