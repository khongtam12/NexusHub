import { ArrowRight, BookOpenCheck, MessageSquareText, UsersRound } from "lucide-react";

const STEPS = [
  { icon: MessageSquareText, title: "Describe the situation", text: "Give the policy a clear name and add phrases customers normally use." },
  { icon: UsersRound, title: "Choose what happens", text: "Transfer to a teammate, stop the AI, or protect sensitive information." },
  { icon: BookOpenCheck, title: "Test, then publish", text: "Try a sample message. Published policies apply to customer conversations." },
];

export function PolicyGuidancePanel() {
  return (
    <section className="rounded-xl border border-[#30384A] bg-[#171B25] p-5">
      <div className="grid gap-4 lg:grid-cols-[220px_1fr] lg:items-center">
        <div>
          <h2 className="text-sm font-semibold text-[#F5F6F8]">How policies work</h2>
          <p className="mt-1.5 text-xs leading-5 text-[#8B93A1]">You define one business rule. Fin applies it at the right point automatically.</p>
        </div>
        <ol className="grid gap-3 sm:grid-cols-3">
          {STEPS.map((step, index) => (
            <li key={step.title} className="flex gap-2.5">
              <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-[#343D4C] bg-[#0B0D12] text-[#AEB9FF]">
                <step.icon className="h-3.5 w-3.5" />
              </span>
              <div>
                <p className="flex items-center gap-1 text-xs font-semibold text-[#F5F6F8]">
                  {step.title}{index < STEPS.length - 1 && <ArrowRight className="hidden h-3 w-3 text-[#596273] xl:block" />}
                </p>
                <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">{step.text}</p>
              </div>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
