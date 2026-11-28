"use client";

import { useCallback } from "react";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { macroService, type MacroAction } from "@/services/macro.service";
import { tagService } from "@/services/tag.service";
import { resolveConversation } from "@/features/dashboard/inbox/utils/resolve-conversation";
import { sortForRun } from "../utils/macro-actions";
import { invalidateComposerMacros } from "./use-composer-macros";
import { useMacroLookups } from "./use-macro-lookups";

/** Sự kiện báo tag của hội thoại vừa đổi (để panel Topics tải lại). */
export const CONVERSATION_TAGS_CHANGED = "macro:conversation-tags-changed";

type MaybeAsyncResult = Promise<boolean | void> | boolean | void;

export interface MacroRunDeps {
  conversationId: string | null | undefined;
  conversationStatus?: string | null;
  /** Handler assign có sẵn của inbox (cập nhật danh sách hội thoại). Trả false nếu thất bại. */
  assignAgent?: (agentId: string | null, options?: { silent?: boolean }) => MaybeAsyncResult;
  /** Handler đổi team inbox có sẵn của inbox. Trả false nếu thất bại. */
  changeInbox?: (inboxId: string) => MaybeAsyncResult;
}

export interface MacroRunRequest {
  macros: Array<{ id: string; name: string }>;
  actions: MacroAction[];
}

/**
 * Chạy action của macro bằng API/handler có sẵn, theo thứ tự cố định (xem sortForRun).
 * Action lỗi được báo riêng, không chặn các action còn lại. Sau cùng ghi nhận lượt dùng.
 */
export function useMacroRunner(deps: MacroRunDeps) {
  const userId = useAuthStore((state) => state.user?.id);
  const { describeAction } = useMacroLookups();
  const { conversationId, conversationStatus, assignAgent, changeInbox } = deps;

  return useCallback(
    async ({ macros, actions }: MacroRunRequest) => {
      if (!conversationId) return;
      const failures: string[] = [];
      let tagsChanged = false;

      for (const action of sortForRun(actions)) {
        try {
          let ok: boolean | void = true;
          switch (action.type) {
            case "ADD_TAG":
              await tagService.assignTag(action.params.tagId, "CONVERSATION", conversationId, userId);
              tagsChanged = true;
              break;
            case "ASSIGN_TEAM_INBOX":
              ok = changeInbox ? await changeInbox(action.params.inboxId) : false;
              break;
            case "ASSIGN_TEAMMATE":
              ok = assignAgent ? await assignAgent(action.params.agentId || null, { silent: true }) : false;
              break;
            case "SET_STATUS":
              if (conversationStatus !== "RESOLVED") await resolveConversation(conversationId);
              break;
          }
          if (ok === false) failures.push(describeAction(action));
        } catch (err) {
          console.error("Macro action failed", action, err);
          failures.push(describeAction(action));
        }
      }

      if (tagsChanged) {
        window.dispatchEvent(new CustomEvent(CONVERSATION_TAGS_CHANGED, { detail: { conversationId } }));
      }

      await Promise.all(
        macros.map((macro) => macroService.recordUsage(macro.id).catch((err) => console.error("recordUsage failed", err))),
      );
      invalidateComposerMacros();

      if (failures.length > 0) {
        toast.error(`Không thực hiện được: ${failures.join(", ")}`);
      } else if (actions.length > 0) {
        toast.success(`Đã áp dụng macro ${macros.map((m) => `"${m.name}"`).join(", ")}`);
      }
    },
    [conversationId, conversationStatus, assignAgent, changeInbox, userId, describeAction],
  );
}
