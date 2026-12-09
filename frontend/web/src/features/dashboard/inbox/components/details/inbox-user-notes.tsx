"use client";

import { useState } from "react";
import { useContactNotes } from "@/features/dashboard/contacts/hooks/use-contact-notes";
import { usePermissions } from "@/hooks/use-permissions";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatInboxTimestamp } from "@/utils/workspace-time";
import type { Teammate } from "@/services/membership.service";
import { Avatar } from "@/components/ui/avatar";
import {
  PlusOutlined,
  ClockCircleOutlined,
  LoadingOutlined,
} from "@ant-design/icons";

interface InboxUserNotesProps {
  contactId: string;
  teammates: Teammate[];
}

export function InboxUserNotes({ contactId, teammates }: InboxUserNotesProps) {
  const timezone = useWorkspaceTimezone();
  const { hasPermission } = usePermissions();
  const canAccessContacts = hasPermission("data:access_lists");
  const canEditNotes = hasPermission("inbox:edit_notes");
  const { notes, isLoading, isSubmitting, addNote } = useContactNotes(
    canAccessContacts ? contactId : "",
  );
  const [draft, setDraft] = useState("");

  if (!canAccessContacts) {
    return (
      <div className="py-2 text-xs text-slate-500">
        You do not have permission to view contact notes.
      </div>
    );
  }

  const handleSubmit = async () => {
    if (!canEditNotes || isSubmitting || !draft.trim()) return;
    if (await addNote(draft.trim())) setDraft("");
  };

  const getAuthorTeammate = (authorId: string) =>
    teammates.find((t) => t.userId === authorId || t.id === authorId);

  return (
    <div className="space-y-2.5 pt-1 text-[11px]">
      {canEditNotes ? (
        <div className="space-y-1.5">
          <textarea
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="Write a note about this customer..."
            rows={2}
            className="w-full resize-none rounded-lg border border-white/[0.08] bg-white/[0.04] p-2 text-slate-200 text-xs outline-none placeholder:text-slate-500 focus:border-sky-500/50 transition"
          />
          <div className="flex justify-end">
            <button
              type="button"
              disabled={!draft.trim() || isSubmitting}
              onClick={handleSubmit}
              className="inline-flex items-center gap-1.5 rounded-lg bg-sky-600/80 hover:bg-sky-500 px-2.5 py-1 text-xs font-semibold text-white transition active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-40 cursor-pointer shadow-sm"
            >
              {isSubmitting ? (
                <>
                  <LoadingOutlined className="text-xs" />
                  <span>Saving...</span>
                </>
              ) : (
                <>
                  <PlusOutlined className="text-xs" />
                  <span>Add note</span>
                </>
              )}
            </button>
          </div>
        </div>
      ) : (
        <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] px-2.5 py-2 text-[11px] text-slate-400">
          You have read-only access to customer notes.
        </div>
      )}

      {isLoading ? (
        <div className="py-3 flex items-center justify-center gap-1.5 text-xs text-slate-500">
          <LoadingOutlined className="text-xs" />
          <span>Loading notes...</span>
        </div>
      ) : notes.length === 0 ? (
        <div className="py-3 text-center text-xs text-slate-500 italic">No notes recorded yet</div>
      ) : (
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-[10px] text-slate-400 font-medium px-0.5">
            <span>Customer notes</span>
            <span className="text-slate-500">{notes.length} {notes.length === 1 ? "note" : "notes"}</span>
          </div>
          <div className="max-h-56 overflow-y-auto pr-1 space-y-1.5">
            <ul className="space-y-1.5">
              {notes.map((note) => {
                const author = getAuthorTeammate(note.authorId);
                const name = author?.name || "Teammate";
                return (
                  <li
                    key={note.id}
                    className="rounded-lg border border-white/[0.06] bg-white/[0.03] p-2 space-y-1 transition hover:bg-white/[0.05]"
                  >
                    <div className="flex items-center justify-between gap-2 text-[10px] text-slate-400">
                      <div className="flex items-center gap-1.5 min-w-0">
                        <Avatar
                          src={author?.avatarUrl}
                          name={name}
                          seed={note.authorId}
                          size={16}
                          className="border border-white/10 shrink-0"
                        />
                        <span className="truncate font-semibold text-slate-300">{name}</span>
                      </div>
                      <span className="shrink-0 flex items-center gap-1 text-slate-500 text-[9px]">
                        <ClockCircleOutlined className="text-[8px]" />
                        <span>{formatInboxTimestamp(note.createdAt, timezone)}</span>
                      </span>
                    </div>
                    <p className="whitespace-pre-wrap break-words text-slate-200 text-xs leading-relaxed max-h-28 overflow-y-auto">
                      {note.content}
                    </p>
                  </li>
                );
              })}
            </ul>
          </div>
        </div>
      )}
    </div>
  );
}
