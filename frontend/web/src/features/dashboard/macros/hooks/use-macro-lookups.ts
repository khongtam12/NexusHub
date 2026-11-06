"use client";

import { useCallback, useEffect, useState } from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { membershipService, type Teammate } from "@/services/membership.service";
import { tagService, type TagResponse } from "@/services/tag.service";
import type { MacroAction } from "@/services/macro.service";

export interface MacroLookups {
  teammates: Teammate[];
  teamInboxes: TeamInboxItem[];
  tags: TagResponse[];
}

const EMPTY: MacroLookups = { teammates: [], teamInboxes: [], tags: [] };

// Dữ liệu ít thay đổi, cache theo tenant cho cả phiên.
const cache = new Map<string, MacroLookups>();
const inflight = new Map<string, Promise<void>>();

function load(tenantId: string): Promise<void> {
  const pending = inflight.get(tenantId);
  if (pending) return pending;
  const settle = <T,>(promise: Promise<T>, fallback: T) =>
    promise.catch((err) => {
      console.error("Failed to load macro lookup data", err);
      return fallback;
    });
  const request = Promise.all([
    settle(membershipService.getTeammates(tenantId, { limit: 100 }), [] as Teammate[]),
    settle(conversationService.getInboxesByTenant(tenantId), [] as TeamInboxItem[]),
    settle(tagService.listTags("CONVERSATION"), [] as TagResponse[]),
  ])
    .then(([teammates, teamInboxes, tags]) => {
      cache.set(tenantId, { teammates: teammates ?? [], teamInboxes: teamInboxes ?? [], tags: tags ?? [] });
    })
    .finally(() => inflight.delete(tenantId));
  inflight.set(tenantId, request);
  return request;
}

/** ID dùng khi assign teammate, khớp với cách AssigneePopover chọn người. */
export function teammateAgentId(teammate: Teammate): string {
  return teammate.agentId || teammate.userId || teammate.id;
}

/** Danh sách teammate, team inbox, tag hội thoại: dùng để chọn action và hiển thị action dễ đọc. */
export function useMacroLookups() {
  const tenantId = useActiveWorkspace();
  const [, setVersion] = useState(0);

  useEffect(() => {
    if (!tenantId || cache.has(tenantId)) return;
    let cancelled = false;
    load(tenantId).then(() => {
      if (!cancelled) setVersion((version) => version + 1);
    });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  const data = (tenantId && cache.get(tenantId)) || EMPTY;
  const loaded = !!tenantId && cache.has(tenantId);

  const describeAction = useCallback(
    (action: MacroAction): string => describeMacroAction(action, data),
    [data],
  );

  return { ...data, loaded, describeAction };
}

/** Mô tả ngắn một action, ví dụ "Gắn tag: refund". */
export function describeMacroAction(action: MacroAction, lookups: MacroLookups): string {
  switch (action.type) {
    case "ADD_TAG": {
      const tag = lookups.tags.find((t) => t.id === action.params.tagId);
      return `Gắn tag: ${tag?.name ?? "tag không còn tồn tại"}`;
    }
    case "ASSIGN_TEAM_INBOX": {
      const inbox = lookups.teamInboxes.find((i) => i.id === action.params.inboxId);
      return `Chuyển tới: ${inbox?.name ?? "inbox không còn tồn tại"}`;
    }
    case "ASSIGN_TEAMMATE": {
      if (!action.params.agentId) return "Bỏ assign";
      const teammate = lookups.teammates.find((t) => teammateAgentId(t) === action.params.agentId);
      return `Assign cho: ${teammate?.name || teammate?.email || "teammate không còn tồn tại"}`;
    }
    case "SET_STATUS":
      return "Đóng hội thoại";
  }
}
