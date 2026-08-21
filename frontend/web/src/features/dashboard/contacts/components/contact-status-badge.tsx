import type { ContactStatus } from "@/services/contact.service";

const STATUS_STYLES: Record<ContactStatus, string> = {
  ACTIVE: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  ARCHIVED: "border-zinc-500/30 bg-zinc-500/10 text-zinc-400",
  MERGED: "border-slate-500/30 bg-slate-500/10 text-slate-400",
  BLOCKED: "border-rose-500/30 bg-rose-500/10 text-rose-400",
};

const STATUS_LABELS: Record<ContactStatus, string> = {
  ACTIVE: "Active",
  ARCHIVED: "Archived",
  MERGED: "Merged",
  BLOCKED: "Blocked",
};

export function ContactStatusBadge({ status }: { status: ContactStatus }) {
  return (
    <span
      className={`inline-flex items-center rounded-full border px-2 py-0.5 text-xs font-semibold ${STATUS_STYLES[status]}`}
    >
      {STATUS_LABELS[status]}
    </span>
  );
}
