/**
 * Quy tắc gộp và thứ tự chạy action của macro. Không import gì để kiểm tra độc lập được.
 * Phải khớp với cách MacroService (conversation-service) validate action.
 */

export type MacroActionKind = "ASSIGN_TEAMMATE" | "ASSIGN_TEAM_INBOX" | "ADD_TAG" | "SET_STATUS";

export interface MacroActionLike {
  type: MacroActionKind;
  params: Record<string, string>;
}

/**
 * Thứ tự chạy: gắn tag trước; chuyển team inbox trước khi assign (đổi inbox có thể làm
 * backend bỏ assign); đóng hội thoại luôn chạy cuối.
 */
const RUN_ORDER: Record<MacroActionKind, number> = {
  ADD_TAG: 0,
  ASSIGN_TEAM_INBOX: 1,
  ASSIGN_TEAMMATE: 2,
  SET_STATUS: 3,
};

/** Mỗi loại này chỉ có một action hiệu lực; tag thì được nhiều nhưng không trùng. */
const SINGLE_USE: ReadonlySet<MacroActionKind> = new Set(["ASSIGN_TEAMMATE", "ASSIGN_TEAM_INBOX", "SET_STATUS"]);

/** Khoá định danh một action trong danh sách đang chờ (để gộp và để bỏ từng action). */
export function actionKey(action: MacroActionLike): string {
  return action.type === "ADD_TAG" ? `ADD_TAG:${action.params.tagId ?? ""}` : action.type;
}

/**
 * Gộp action của macro mới vào danh sách đang chờ: loại chỉ-một-lần thì macro sau thay macro trước,
 * tag thì cộng dồn không trùng. Giữ thứ tự xuất hiện để hiển thị.
 */
export function mergeActions<T extends MacroActionLike>(pending: T[], incoming: T[]): T[] {
  const result = [...pending];
  for (const action of incoming) {
    const key = actionKey(action);
    const index = result.findIndex((existing) => actionKey(existing) === key);
    if (index === -1) {
      result.push(action);
    } else if (SINGLE_USE.has(action.type)) {
      result[index] = action;
    }
  }
  return result;
}

/** Sắp theo thứ tự chạy, giữ nguyên thứ tự gốc giữa các action cùng loại. */
export function sortForRun<T extends MacroActionLike>(actions: T[]): T[] {
  return actions
    .map((action, index) => ({ action, index }))
    .sort((a, b) => RUN_ORDER[a.action.type] - RUN_ORDER[b.action.type] || a.index - b.index)
    .map((entry) => entry.action);
}
