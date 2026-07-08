import Header from "@/components/layout/Header";
import Footer from "@/components/layout/Footer";

export default function HomePage() {
  return (
    <>
      <Header />

      <main className="bg-white">
        {/* Hero */}
        <section className="pt-20 pb-10">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="grid items-center gap-10 md:grid-cols-2">
              <div>
                <div className="inline-flex items-center gap-2 rounded-full border border-slate-200 bg-white px-3 py-1 text-sm text-slate-700">
                  <span className="h-2 w-2 rounded-full bg-slate-900" />
                  AI Helpdesk SaaS
                </div>
                <h1 className="mt-5 text-4xl font-semibold tracking-tight text-slate-900 sm:text-5xl">
                  Automate support with an Intercom-style AI helpdesk.
                </h1>
                <p className="mt-4 text-lg text-slate-600">
                  Triage, draft replies, and build knowledge with a minimal workflow—built for teams.
                </p>

                <div className="mt-8 flex flex-col sm:flex-row gap-3">
                  <button
                    type="button"
                    className="rounded-xl bg-slate-900 px-5 py-3 text-white font-medium shadow-sm hover:bg-slate-800"
                    disabled
                    aria-disabled="true"
                    title="Use Header button to navigate"
                  >
                    Start Free Trial
                  </button>
                  <button
                    type="button"
                    className="rounded-xl border border-slate-200 px-5 py-3 text-slate-800 font-medium hover:bg-slate-50"
                    disabled
                    aria-disabled="true"
                  >
                    See a demo
                  </button>
                </div>

              </div>

              <div className="relative">
                <div className="aspect-[4/3] rounded-2xl border border-slate-200 bg-slate-50" />
                <div className="absolute -bottom-4 -left-4 rounded-2xl bg-white border border-slate-200 p-4 shadow-sm">
                  <div className="text-xs text-slate-500">Example workflow</div>
                  <div className="mt-2 text-sm font-medium text-slate-900">Draft → Review → Send</div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* Feature Section */}
        <section className="py-12">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <h2 className="text-2xl font-semibold text-slate-900">Designed for fast support teams</h2>
            <div className="mt-8 grid gap-6 md:grid-cols-3">
              {["Smart triage", "AI reply drafting", "Knowledge base"].map((t) => (
                <div key={t} className="rounded-2xl border border-slate-200 bg-white p-6">
                  <div className="text-slate-900 font-medium">{t}</div>
                  <div className="mt-2 text-sm text-slate-600">
                    Minimal UI. Clear ownership. Great performance.
                  </div>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* Placeholder sections to match requested layout blocks */}
        <section className="py-12 bg-slate-50">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="h-48 rounded-2xl bg-white border border-slate-200 flex items-center justify-center text-slate-600">
              AI Helpdesk Demo
            </div>
          </div>
        </section>

        <section className="py-12">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <h2 className="text-2xl font-semibold text-slate-900">Customer stories</h2>
            <div className="mt-8 grid gap-6 md:grid-cols-3">
              {[1, 2, 3].map((i) => (
                <div key={i} className="rounded-2xl border border-slate-200 bg-white p-6">
                  <div className="h-24 rounded-xl bg-slate-50" />
                  <div className="mt-4 text-sm font-medium text-slate-900">Team {i}</div>
                  <div className="mt-1 text-sm text-slate-600">Reduced response time by 40%.</div>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="py-12 bg-slate-50">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <h2 className="text-2xl font-semibold text-slate-900">Pricing</h2>
            <div className="mt-8 grid gap-6 md:grid-cols-3">
              {["Starter", "Pro", "Enterprise"].map((plan) => (
                <div key={plan} className="rounded-2xl border border-slate-200 bg-white p-6">
                  <div className="text-slate-900 font-medium">{plan}</div>
                  <div className="mt-2 text-sm text-slate-600">Monthly pricing placeholder</div>
                  <div className="mt-6 h-10 w-1/2 rounded-lg bg-slate-900/10" />
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="py-12">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <h2 className="text-2xl font-semibold text-slate-900">FAQ</h2>
            <div className="mt-6 space-y-4">
              {[
                "Is this a real product?",
                "Do I need to integrate an API?",
                "Can we customize workflows?",
              ].map((q) => (
                <div key={q} className="rounded-2xl border border-slate-200 bg-white p-5">
                  <div className="text-sm font-medium text-slate-900">{q}</div>
                  <div className="mt-2 text-sm text-slate-600">Answer placeholder.</div>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="py-14 bg-slate-50">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="rounded-3xl bg-slate-900 p-8 md:p-12">
              <div className="max-w-2xl">
                <div className="text-white font-semibold text-2xl">Ready to ship faster support?</div>
                <div className="mt-3 text-white/80">
                  Start your free trial and feel the difference.
                </div>
                <button
                  type="button"
                  className="mt-6 rounded-xl bg-white px-6 py-3 text-slate-900 font-medium hover:bg-slate-100"
                  disabled
                  aria-disabled="true"
                  title="Use Header button to navigate"
                >
                  Start Free Trial
                </button>

              </div>
            </div>
          </div>
        </section>
      </main>


      <Footer />
    </>
  );
}