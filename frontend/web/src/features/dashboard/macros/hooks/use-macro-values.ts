"use client";

import { useMemo } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";

export interface MacroConversationContext {
  contactName?: string | null;
  contactEmail?: string | null;
  inboxName?: string | null;
}

/** Giá trị thật của các biến macro, lấy từ dữ liệu đã có trên màn hình (không gọi thêm API). */
export function useMacroValues(conversation: MacroConversationContext | null | undefined) {
  const user = useAuthStore((state) => state.user);
  const tenantId = useActiveWorkspace();

  return useMemo<Record<string, string>>(() => {
    const fullName = [user?.firstName, user?.lastName].filter(Boolean).join(" ").trim();
    return {
      customer_name: conversation?.contactName?.trim() ?? "",
      customer_email: conversation?.contactEmail?.trim() ?? "",
      agent_name: user?.name?.trim() || fullName || "",
      inbox_name: conversation?.inboxName?.trim() ?? "",
      workspace_name: readWorkspaceName(tenantId),
    };
  }, [conversation?.contactName, conversation?.contactEmail, conversation?.inboxName, user, tenantId]);
}

/** Danh sách workspace được dashboard sidebar lưu vào localStorage. */
function readWorkspaceName(tenantId: string): string {
  if (!tenantId || typeof window === "undefined") return "";
  try {
    const raw = localStorage.getItem("workspaces");
    const list = raw ? (JSON.parse(raw) as Array<{ id?: string; name?: string }>) : [];
    return list.find((workspace) => workspace.id === tenantId)?.name?.trim() ?? "";
  } catch {
    return "";
  }
}
