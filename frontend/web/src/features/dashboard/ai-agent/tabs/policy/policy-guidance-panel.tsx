import { BookOpenCheck, MessageSquareText, UsersRound } from "lucide-react";

const STEPS = [
  {
    icon: MessageSquareText,
    title: "1. Add phrases",
    text: "Name the policy and list words or phrases customers use.",
  },
  {
    icon: UsersRound,
    title: "2. Choose an action",
    text: "Hand off to your team, stop replying, or protect private info.",
  },
  {
    icon: BookOpenCheck,
    title: "3. Test & publish",
    text: "Try a sample message below before turning policies live.",
  },
];

export function PolicyGuidancePanel() {
  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] px-5 py-4">
      <div className="grid gap-4 lg:grid-cols-[210px_1fr] lg:items-center">
        <div>
          <h2 className="text-xs sm:text-sm font-medium text-[#F5F6F8]">
            How policies work
          </h2>
          <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
            Define business rules once and Fin follows them automatically.
          </p>
        </div>
        <ol className="grid gap-3 sm:grid-cols-3">
          {STEPS.map((step) => (
            <li
              key={step.title}
              className="flex items-start gap-2.5 rounded-lg border border-white/[0.05] bg-[#161922]/50 p-3"
            >
              <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md border border-white/[0.08] bg-[#12151C] text-[#8B93A1]">
                <step.icon className="h-3.5 w-3.5" />
              </span>
              <div>
                <p className="text-xs font-medium text-[#F5F6F8]">
                  {step.title}
                </p>
                <p className="mt-0.5 text-[11px] leading-4 text-[#8B93A1]">
                  {step.text}
                </p>
              </div>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
