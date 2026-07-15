const logoRows = [
  ["Stripe", "Notion", "Linear", "Vercel", "Ramp", "GitHub"],
  ["Airbnb", "Intercom", "Loom", "Perplexity", "Airtable", "Webflow"],
];

function StatCard({
  value,
  label,
}: {
  value: string;
  label: string;
}) {
  return (
    <div className="rounded-[22px] border border-black/8 bg-white/70 p-4 backdrop-blur">
      <div className="text-2xl font-semibold text-slate-950">{value}</div>
      <div className="mt-1 text-sm text-slate-500">{label}</div>
    </div>
  );
}

function FeatureCard({
  title,
  description,
}: {
  title: string;
  description: string;
}) {
  return (
    <div className="rounded-[28px] border border-black/8 bg-white p-5">
      <div className="text-sm font-semibold text-slate-950">{title}</div>
      <div className="mt-2 text-sm leading-6 text-slate-500">{description}</div>
    </div>
  );
}

export function MarketingHome() {
  return (
    <main>
      <section className="mx-auto grid max-w-7xl gap-10 px-4 py-12 sm:px-6 lg:grid-cols-[1.05fr_0.95fr] lg:px-8 lg:py-20">
        <div className="max-w-3xl">
          <div className="inline-flex items-center gap-2 rounded-full border border-black/10 bg-white px-3 py-1 text-xs font-semibold uppercase tracking-[0.2em] text-slate-600">
            The AI agent era
          </div>
          <h1 className="mt-6 text-5xl font-semibold tracking-tight text-slate-950 sm:text-6xl lg:text-7xl">
            The only helpdesk designed for the AI agent era
          </h1>
          <p className="mt-6 max-w-2xl text-lg leading-8 text-slate-600">
            Bring inboxes, workflows, knowledge, and AI into one calm, focused workspace.
            This layout mirrors the Intercom rhythm: bold hero, structured sections, and a
            product-first dashboard feel.
          </p>

          <div className="mt-8 flex flex-wrap gap-3">
            <a
              href="/dashboard"
              className="rounded-full bg-slate-950 px-6 py-3 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800"
            >
              Start free trial
            </a>
            <a
              href="#product"
              className="rounded-full border border-slate-300 bg-white px-6 py-3 text-sm font-semibold text-slate-700 transition hover:border-slate-400 hover:text-slate-950"
            >
              Explore product
            </a>
          </div>

          <div className="mt-10 grid gap-3 sm:grid-cols-3">
            <StatCard value="15 min" label="Setup time" />
            <StatCard value="4x" label="Faster triage" />
            <StatCard value="92%" label="Automated replies" />
          </div>
        </div>

        <div className="relative">
          <div className="absolute -left-6 top-12 h-48 w-48 rounded-full bg-amber-200/70 blur-3xl" />
          <div className="absolute right-4 top-0 h-40 w-40 rounded-full bg-sky-200/70 blur-3xl" />
          <div className="relative overflow-hidden rounded-[32px] border border-black/10 bg-white p-5 shadow-[0_30px_80px_rgba(17,17,17,0.12)]">
            <div className="rounded-[26px] bg-[#0f1218] p-4 text-white">
              <div className="flex items-center justify-between border-b border-white/8 pb-4">
                <div>
                  <div className="text-sm text-slate-400">Preview</div>
                  <div className="text-xl font-semibold">Get set up</div>
                </div>
                <div className="rounded-full border border-white/10 px-3 py-1 text-xs text-slate-400">
                  0 / 4
                </div>
              </div>
              <div className="mt-4 grid gap-4">
                {[
                  "Set up channels to connect with your customers",
                  "Invite teammates to collaborate faster",
                  "Add content to power your AI and Help Center",
                  "Set up Fin to give instant answers",
                ].map((item, index) => (
                  <div
                    key={item}
                    className={[
                      "rounded-3xl border px-4 py-4",
                      index === 0 ? "border-white/12 bg-white/8" : "border-white/6 bg-white/4",
                    ].join(" ")}
                  >
                    <div className="flex items-center gap-3">
                      <span className="h-4 w-4 rounded-full border border-white/20" />
                      <div>
                        <div className="text-sm font-medium text-white">{item}</div>
                        <div className="mt-1 text-xs text-slate-400">
                          Click to expand the workflow.
                        </div>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>

      <section id="customers" className="border-y border-black/5 bg-white/55">
        <div className="mx-auto max-w-7xl px-4 py-10 sm:px-6 lg:px-8">
          <div className="grid gap-3 text-center text-sm text-slate-500 sm:grid-cols-3">
            <div>Trusted by modern support teams</div>
            <div>Built for AI workflows</div>
            <div>One workspace, many channels</div>
          </div>
          {logoRows.map((row) => (
            <div
              key={row.join("-")}
              className="mt-6 flex flex-wrap items-center justify-center gap-3"
            >
              {row.map((logo) => (
                <span
                  key={logo}
                  className="rounded-full border border-black/8 bg-white px-4 py-2 text-sm font-medium text-slate-500 shadow-sm"
                >
                  {logo}
                </span>
              ))}
            </div>
          ))}
        </div>
      </section>

      <section id="product" className="scroll-mt-24 py-16 sm:py-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="text-xs font-semibold uppercase tracking-[0.22em] text-slate-500">
            Product
          </div>
          <div className="mt-4 grid gap-6 lg:grid-cols-[1.2fr_1fr] lg:items-end">
            <div>
              <h2 className="text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
                A complete operating system for support, not just another inbox
              </h2>
              <p className="mt-4 max-w-2xl text-base leading-7 text-slate-600">
                The layout intentionally follows the image: strong editorial sections, generous
                spacing, and a visual hierarchy that lets the product panels do the talking.
              </p>
            </div>
            <div className="rounded-[28px] border border-black/8 bg-white p-5 shadow-sm">
              <div className="aspect-[1.5] rounded-[22px] bg-[linear-gradient(180deg,#efe6d7,#f7f5f1)] p-4">
                <div className="grid h-full grid-cols-2 gap-3">
                  <div className="rounded-[18px] bg-white/90 p-4 shadow-sm" />
                  <div className="rounded-[18px] bg-black/5 p-4" />
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      <section id="solutions" className="scroll-mt-24 py-16 sm:py-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="text-xs font-semibold uppercase tracking-[0.22em] text-slate-500">
            Solutions
          </div>
          <div className="mt-4 grid gap-6 lg:grid-cols-[1.2fr_1fr] lg:items-end">
            <div>
              <h2 className="text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
                One design language across service, sales, and onboarding
              </h2>
              <p className="mt-4 max-w-2xl text-base leading-7 text-slate-600">
                Each section can stay visually distinct while still using the same underlying
                shell. That keeps the project structure clean and the pages consistent.
              </p>
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <FeatureCard
                title="AI-first service"
                description="Triage conversations, suggest replies, and keep handoffs smooth."
              />
              <FeatureCard
                title="Proactive growth"
                description="Use the same shell for outbound, contacts, and lifecycle workflows."
              />
            </div>
          </div>
        </div>
      </section>

      <section id="pricing" className="py-[72px]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="rounded-[36px] border border-black/8 bg-white p-8 shadow-sm sm:p-10">
            <div className="max-w-2xl">
              <div className="text-xs font-semibold uppercase tracking-[0.22em] text-slate-500">
                Pricing
              </div>
              <h2 className="mt-4 text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
                Transparent pricing that scales with the team
              </h2>
              <p className="mt-4 text-base leading-7 text-slate-600">
                Keep pricing clear and product-led, then connect it to the dashboard shell so
                the transition from landing page to app feels seamless.
              </p>
            </div>

            <div className="mt-8 grid gap-4 lg:grid-cols-3">
              {[
                ["Starter", "$19", "For early teams"],
                ["Growth", "$49", "For active support teams"],
                ["Scale", "Custom", "For larger operations"],
              ].map(([plan, price, label]) => (
                <div key={plan} className="rounded-[28px] border border-black/8 bg-[#faf7f1] p-6">
                  <div className="text-sm font-semibold text-slate-950">{plan}</div>
                  <div className="mt-4 text-4xl font-semibold tracking-tight text-slate-950">
                    {price}
                  </div>
                  <div className="mt-2 text-sm text-slate-500">{label}</div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>
    </main>
  );
}
