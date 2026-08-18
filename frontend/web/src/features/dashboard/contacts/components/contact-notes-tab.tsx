"use client";

import { useEffect, useState } from "react";
import { contactService, type ContactNoteResponse } from "@/services/contact.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";

export function ContactNotesTab({ contactId }: { contactId: string }) {
  const currentUserId = useAuthStore((state) => state.user?.id);
  const [notes, setNotes] = useState<ContactNoteResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [draft, setDraft] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);

  const loadNotes = () => {
    setIsLoading(true);
    return contactService
      .getContactNotes(contactId)
      .then(setNotes)
      .catch((err) => {
        console.error("Failed to load contact notes", err);
        toast.error("Không tải được ghi chú");
      })
      .finally(() => setIsLoading(false));
  };

  useEffect(() => {
    loadNotes();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [contactId]);

  const handleSubmit = async () => {
    const content = draft.trim();
    if (!content || !currentUserId || isSubmitting) return;
    try {
      setIsSubmitting(true);
      await contactService.addContactNote(contactId, { authorId: currentUserId, content });
      setDraft("");
      await loadNotes();
      toast.success("Đã thêm ghi chú");
    } catch (err) {
      console.error("Failed to add contact note", err);
      toast.error("Không thêm được ghi chú");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <textarea
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          placeholder="Viết ghi chú cho contact này..."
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
            {isSubmitting ? "Đang lưu..." : "Thêm ghi chú"}
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="py-8 text-center text-sm text-slate-500">Đang tải...</div>
      ) : notes.length === 0 ? (
        <div className="py-8 text-center text-sm text-slate-500">Chưa có ghi chú nào</div>
      ) : (
        <ul className="space-y-2.5">
          {notes.map((note) => (
            <li key={note.id} className="rounded-xl border border-white/8 bg-white/5 px-3.5 py-2.5">
              <div className="mb-1 flex items-center justify-between text-xs text-slate-500">
                <span className="font-semibold text-slate-300">{note.authorId}</span>
                <span>{new Date(note.createdAt).toLocaleString("vi-VN")}</span>
              </div>
              <p className="whitespace-pre-wrap text-sm text-slate-200">{note.content}</p>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
