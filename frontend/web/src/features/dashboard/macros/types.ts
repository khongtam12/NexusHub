import type { Macro, MacroAction } from "@/services/macro.service";
import type { MacroRunRequest } from "./hooks/use-macro-runner";

/** Dữ liệu macro truyền vào composer (chat hoặc email) của một conversation. */
export interface ComposerMacroProps {
  /** Hội thoại đang mở; đổi hội thoại thì action đang chờ được bỏ. */
  conversationId: string | null;
  macros: Macro[];
  loading: boolean;
  /** Giá trị biến của conversation đang mở. */
  values: Record<string, string>;
  /** Gọi khi picker mở, để tải lại danh sách nếu đã cũ. */
  onOpen: () => void;
  /** Chạy action và ghi nhận lượt dùng. */
  run: (request: MacroRunRequest) => Promise<void>;
  /** Mô tả ngắn một action để hiển thị. */
  describeAction: (action: MacroAction) => string;
}
