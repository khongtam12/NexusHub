import type { ContactResponse } from "@/services/contact.service";
import { ContactAvatar } from "./contact-avatar";
import { ContactStatusBadge } from "./contact-status-badge";
import { ContactTypeBadge } from "./contact-type-badge";

const TABLE_COLUMNS = ["Name", "Email", "Phone", "Company", "Type", "Status"];

interface ContactTableProps {
  contacts: ContactResponse[];
  isLoading: boolean;
  onSelectContact: (id: string) => void;
  page: number;
  totalPages: number;
  totalElements: number;
  onPageChange: (page: number) => void;
}

export function ContactTable({
  contacts,
  isLoading,
  onSelectContact,
  page,
  totalPages,
  totalElements,
  onPageChange,
}: ContactTableProps) {
  return (
    <div>
      <div className="overflow-hidden rounded-t-xl border border-white/5 bg-[#0e0f15]">
        <table className="w-full text-left">
          <thead>
            <tr className="border-b border-white/5 bg-[#12131a]">
              {TABLE_COLUMNS.map((col) => (
                <th
                  key={col}
                  className="whitespace-nowrap px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500"
                >
                  {col}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-white/4">
            {isLoading ? (
              <tr>
                <td colSpan={TABLE_COLUMNS.length} className="px-4 py-12 text-center text-sm text-slate-400">
                  <div className="flex items-center justify-center gap-2">
                    <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
                    <span>Loading contacts...</span>
                  </div>
                </td>
              </tr>
            ) : contacts.length === 0 ? (
              <tr>
                <td colSpan={TABLE_COLUMNS.length} className="px-4 py-12 text-center text-sm text-slate-500">
                  No contacts found
                </td>
              </tr>
            ) : (
              contacts.map((contact) => (
                <tr
                  key={contact.id}
                  onClick={() => onSelectContact(contact.id)}
                  className="group cursor-pointer transition hover:bg-white/[0.025]"
                >
                  <td className="px-4 py-3.5">
                    <div className="flex items-center gap-3">
                      <ContactAvatar id={contact.id} name={contact.name} avatarUrl={contact.avatarUrl} size={36} />
                      <div className="min-w-0">
                        <div className="text-sm font-semibold text-white">{contact.name || "Unnamed contact"}</div>
                      </div>
                    </div>
                  </td>
                  <td className="px-4 py-3.5 text-sm text-slate-300">{contact.email || "-"}</td>
                  <td className="px-4 py-3.5 text-sm text-slate-300">{contact.phone || "-"}</td>
                  <td className="px-4 py-3.5 text-sm text-slate-300">{contact.company || "-"}</td>
                  <td className="px-4 py-3.5">
                    <ContactTypeBadge type={contact.type} />
                  </td>
                  <td className="px-4 py-3.5">
                    <ContactStatusBadge status={contact.status} />
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {!isLoading && totalElements > 0 && (
        <div className="flex items-center justify-between rounded-b-xl border border-t-0 border-white/5 bg-[#0e0f15] px-4 py-2.5">
          <span className="text-xs text-slate-500">
            Page {page + 1} of {Math.max(totalPages, 1)} · {totalElements} contact{totalElements !== 1 ? "s" : ""}
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={page <= 0}
              onClick={() => onPageChange(page - 1)}
              className="rounded-lg border border-white/8 bg-white/5 px-3 py-1 text-xs font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:cursor-not-allowed disabled:opacity-40"
            >
              Previous
            </button>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => onPageChange(page + 1)}
              className="rounded-lg border border-white/8 bg-white/5 px-3 py-1 text-xs font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:cursor-not-allowed disabled:opacity-40"
            >
              Next
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
