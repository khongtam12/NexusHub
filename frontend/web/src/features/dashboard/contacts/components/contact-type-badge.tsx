import type { ContactType } from "@/services/contact.service";

const TYPE_STYLES: Record<ContactType, string> = {
  IDENTIFIED: "border-sky-500/30 bg-sky-500/10 text-sky-400",
  GUEST: "border-white/10 bg-white/5 text-slate-300",
};

const TYPE_LABELS: Record<ContactType, string> = {
  IDENTIFIED: "Identified",
  GUEST: "Guest",
};

export function ContactTypeBadge({ type }: { type: ContactType }) {
  return (
    <span
      className={`inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-semibold ${TYPE_STYLES[type]}`}
    >
      {TYPE_LABELS[type]}
    </span>
  );
}
