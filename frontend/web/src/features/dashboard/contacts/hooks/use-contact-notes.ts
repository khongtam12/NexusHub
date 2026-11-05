import { useCallback, useEffect, useState } from "react";
import { contactService, type ContactNoteResponse } from "@/services/contact.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";

interface LoadedNotes {
  contactId: string;
  notes: ContactNoteResponse[];
}

export function useContactNotes(contactId: string) {
  const currentUserId = useAuthStore((state) => state.user?.id);
  const [loaded, setLoaded] = useState<LoadedNotes | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    contactService
      .getContactNotes(contactId)
      .then((notes) => {
        if (!cancelled) setLoaded({ contactId, notes });
      })
      .catch((err) => {
        console.error("Failed to load contact notes", err);
        if (cancelled) return;
        toast.error("Failed to load notes");
        setLoaded({ contactId, notes: [] });
      });
    return () => {
      cancelled = true;
    };
  }, [contactId]);

  const addNote = useCallback(
    async (content: string): Promise<boolean> => {
      if (!content || !currentUserId) return false;
      try {
        setIsSubmitting(true);
        await contactService.addContactNote(contactId, { authorId: currentUserId, content });
        await contactService
          .getContactNotes(contactId)
          .then((notes) => setLoaded({ contactId, notes }))
          .catch((err) => {
            console.error("Failed to load contact notes", err);
            toast.error("Failed to load notes");
          });
        toast.success("Note added");
        return true;
      } catch (err) {
        console.error("Failed to add contact note", err);
        toast.error("Failed to add note");
        return false;
      } finally {
        setIsSubmitting(false);
      }
    },
    [contactId, currentUserId]
  );

  const isCurrent = loaded?.contactId === contactId;

  return {
    notes: isCurrent ? loaded.notes : [],
    isLoading: !isCurrent,
    isSubmitting,
    addNote,
  };
}
