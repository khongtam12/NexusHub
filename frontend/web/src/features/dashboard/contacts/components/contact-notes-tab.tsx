"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useState } from "react";
import { useContactNotes } from "../hooks/use-contact-notes";

export function ContactNotesTab({ contactId }: { contactId: string }) {
  const timezone = useWorkspaceTimezone();
  const { notes, isLoading, isSubmitting, addNote } = useContactNotes(contactId);
  const [draft, setDraft] = useState("");

  const handleSubmit = async () => {
    if (isSubmitting) return;
    if (await addNote(draft.trim())) setDraft("");
  };

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <textarea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          placeholder="Write a note for this contact..."
          rows={3}
          className="w-full resize-none rounded-xl border border-white/8 bg-white/5 px-3.5 py-2.5 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
        />
        <div className="flex justify-end">
          <button
            type="button"
            disabled={!draft.trim() || isSubmitting}
            onClick={handleSubmit}
            className="rounded-xl bg-orange-500 px-4 py-1.5 text-xs font-semibold text-white transition hover:bg-orange-600 disabled:cursor-not-allowed disabled:opacity-40"
          >
            {isSubmitting ? "Saving..." : "Add note"}
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="py-8 text-center text-sm text-slate-500">Loading...</div>
      ) : notes.length === 0 ? (
        <div className="py-8 text-center text-sm text-slate-500">No notes yet</div>
      ) : (
        <ul className="space-y-2.5">
          {notes.map((note) => (
            <li key={note.id} className="rounded-xl border border-white/8 bg-white/5 px-3.5 py-2.5">
              <div className="mb-1 flex items-center justify-between text-xs text-slate-500">
                <span className="font-semibold text-slate-300">{note.authorId}</span>
                <span>{formatWorkspaceTimestamp(note.createdAt, timezone)}</span>
              </div>
              <p className="whitespace-pre-wrap text-sm text-slate-200">{note.content}</p>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
