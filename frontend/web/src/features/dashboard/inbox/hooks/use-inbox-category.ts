import { useState, useCallback, useEffect } from "react";
import {
  DEFAULT_INBOX_CATEGORY,
  getInboxCategoryStorageValue,
  isComingSoonCategory,
  parseInboxCategory,
} from "../utils/inbox-helpers";
import { InboxCategory } from "../types/inbox.types";

export function useInboxCategory() {
  const [inboxCategory, setInboxCategoryState] = useState<InboxCategory>(() => {
    if (typeof window !== "undefined") {
      try {
        if (new URLSearchParams(window.location.search).get("conversationId")) {
          return { kind: "preset", id: "all_conversations" };
        }

        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        const primary = localStorage.getItem(`nexushub:active-inbox-category:${workspaceId}`);
        const legacy = localStorage.getItem("nexushub:inbox-category");
        const parsedPrimary = parseInboxCategory(primary);
        if (parsedPrimary) return isComingSoonCategory(parsedPrimary) ? DEFAULT_INBOX_CATEGORY : parsedPrimary;
        const parsedLegacy = parseInboxCategory(legacy);
        if (parsedLegacy) return isComingSoonCategory(parsedLegacy) ? DEFAULT_INBOX_CATEGORY : parsedLegacy;
      } catch {
        // Fallback to default
      }
    }
    return DEFAULT_INBOX_CATEGORY;
  });

  const setInboxCategory = useCallback((category: InboxCategory) => {
    setInboxCategoryState(category);
    if (typeof window !== "undefined") {
      try {
        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        localStorage.setItem(`nexushub:active-inbox-category:${workspaceId}`, getInboxCategoryStorageValue(category));

        localStorage.removeItem("nexushub:inbox-category");
        Object.keys(localStorage).forEach((k) => {
          if (k.startsWith("nexushub:inbox-category")) {
            localStorage.removeItem(k);
          }
        });
      } catch {
        // Ignore storage error
      }
    }
  }, []);

  // Cleanup legacy LocalStorage keys on mount
  useEffect(() => {
    if (typeof window !== "undefined") {
      try {
        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        const primary = localStorage.getItem(`nexushub:active-inbox-category:${workspaceId}`);
        const legacy = localStorage.getItem("nexushub:inbox-category");

        if (!primary && legacy) {
          const parsedLegacy = parseInboxCategory(legacy);
          if (parsedLegacy) {
            localStorage.setItem(
              `nexushub:active-inbox-category:${workspaceId}`,
              getInboxCategoryStorageValue(parsedLegacy)
            );
          }
        }

        localStorage.removeItem("nexushub:inbox-category");
        Object.keys(localStorage).forEach((k) => {
          if (k.startsWith("nexushub:inbox-category")) {
            localStorage.removeItem(k);
          }
        });
      } catch {
        // Ignore
      }
    }
  }, []);

  return {
    inboxCategory,
    setInboxCategory,
  };
}
