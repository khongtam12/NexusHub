"use client";

import { useState } from "react";
import { useContactNotes } from "@/features/dashboard/contacts/hooks/use-contact-notes";
import type { Teammate } from "@/services/membership.service";

interface InboxUserNotesProps {
  contactId: string;
  teammates: Teammate[];
}

export function InboxUserNotes({ contactId, teammates }: InboxUserNotesProps) {
  const { notes, isLoading, isSubmitting, addNote } = useContactNotes(contactId);
  const [draft, setDraft] = useState("");

  const handleSubmit = async () => {
    if (isSubmitting) return;
    if (await addNote(draft.trim())) setDraft("");
  };

  const authorName = (authorId: string) =>
    teammates.find((t) => t.userId === authorId || t.id === authorId)?.name || "Teammate";

  return (
    <div className="space-y-2 pt-1 text-[11px]">
      <textarea
        value={draft}
        onChange={(e) => setDraft(e.target.value)}
        placeholder="Write a note..."
        rows={2}
        className="w-full resize-none rounded-lg border border-white/[0.08] bg-white/[0.04] px-2 py-1.5 text-slate-200 outline-none placeholder:text-slate-500 focus:border-sky-500/40"
      />
      <div className="flex justify-end">
        <button
          type="button"
          disabled={!draft.trim() || isSubmitting}
          onClick={handleSubmit}
          className="rounded-md bg-sky-600/80 px-2.5 py-1 font-semibold text-white transition hover:bg-sky-500 disabled:cursor-not-allowed disabled:opacity-40"
        >
          {isSubmitting ? "Saving..." : "Add note"}
        </button>
      </div>

      {isLoading ? (
        <div className="py-2 text-center text-slate-500">Loading...</div>
      ) : notes.length === 0 ? (
        <div className="py-2 text-center text-slate-500">No notes yet</div>
      ) : (
        <ul className="space-y-1.5">
          {notes.map((note) => (
            <li key={note.id} className="rounded-lg border border-white/[0.06] bg-white/[0.03] px-2 py-1.5">
              <div className="mb-0.5 flex items-center justify-between gap-2 text-[10px] text-slate-500">
                <span className="truncate font-semibold text-slate-300">{authorName(note.authorId)}</span>
                <span className="shrink-0">{new Date(note.createdAt).toLocaleString("en-US")}</span>
              </div>
              <p className="whitespace-pre-wrap break-words text-slate-200">{note.content}</p>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
