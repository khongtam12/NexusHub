"use client";

import { useCallback, useState } from "react";
import type { Macro, MacroAction } from "@/services/macro.service";
import type { ComposerMacroProps } from "../types";
import { actionKey, mergeActions } from "../utils/macro-actions";

interface PendingMacros {
  /** Macro đã chèn, để ghi nhận lượt dùng sau khi gửi. */
  macros: Array<{ id: string; name: string }>;
  /** Action sẽ chạy sau khi gửi tin thành công. */
  actions: MacroAction[];
}

const EMPTY: PendingMacros = { macros: [], actions: [] };

/**
 * Macro đã dùng trong ô soạn tin của một hội thoại:
 * - macro có nội dung: nội dung được chèn, action chờ tới khi gửi tin thành công;
 * - macro chỉ có action: chạy ngay khi agent chọn.
 * Đổi sang hội thoại khác thì danh sách chờ tự rỗng.
 */
export function useComposerMacroSession(macro: ComposerMacroProps | undefined) {
  const conversationId = macro?.conversationId ?? null;
  const run = macro?.run;
  const [state, setState] = useState<{ conversationId: string | null; pending: PendingMacros }>({
    conversationId,
    pending: EMPTY,
  });
  // Đổi hội thoại thì bỏ hẳn action đang chờ (quay lại cũng không khôi phục),
  // để action của hội thoại này không bao giờ chạy trên hội thoại khác.
  if (state.conversationId !== conversationId) {
    setState({ conversationId, pending: EMPTY });
  }
  const pending = state.conversationId === conversationId ? state.pending : EMPTY;

  const update = useCallback(
    (updater: (current: PendingMacros) => PendingMacros) => {
      setState((prev) => ({
        conversationId,
        pending: updater(prev.conversationId === conversationId ? prev.pending : EMPTY),
      }));
    },
    [conversationId],
  );

  /** Gọi sau khi agent chọn một macro trong picker. */
  const onMacroUsed = useCallback(
    (selected: Macro) => {
      if (!selected.body?.trim()) {
        void run?.({ macros: [selected], actions: selected.actions ?? [] });
        return;
      }
      update((current) => ({
        macros: current.macros.some((m) => m.id === selected.id)
          ? current.macros
          : [...current.macros, { id: selected.id, name: selected.name }],
        actions: mergeActions(current.actions, selected.actions ?? []),
      }));
    },
    [run, update],
  );

  const removeAction = useCallback(
    (key: string) => update((current) => ({ ...current, actions: current.actions.filter((a) => actionKey(a) !== key) })),
    [update],
  );

  /** Gọi sau khi gửi tin thành công: chạy action đang chờ và ghi nhận lượt dùng. */
  const flushAfterSend = useCallback(async () => {
    const snapshot = pending;
    if (snapshot.macros.length === 0 && snapshot.actions.length === 0) return;
    update(() => EMPTY);
    await run?.(snapshot);
  }, [pending, run, update]);

  return { pendingActions: pending.actions, onMacroUsed, removeAction, flushAfterSend };
}
