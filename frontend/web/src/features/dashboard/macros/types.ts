import type { Macro } from "@/services/macro.service";

/** Dữ liệu macro truyền vào composer (chat hoặc email) của một conversation. */
export interface ComposerMacroProps {
  macros: Macro[];
  loading: boolean;
  /** Giá trị biến của conversation đang mở. */
  values: Record<string, string>;
  /** Gọi khi picker mở, để tải lại danh sách nếu đã cũ. */
  onOpen: () => void;
}
