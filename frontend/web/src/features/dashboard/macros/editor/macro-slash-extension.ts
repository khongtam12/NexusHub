import { Extension } from "@tiptap/core";
import { Plugin, PluginKey } from "@tiptap/pm/state";
import Suggestion, { exitSuggestion, type SuggestionMatch, type SuggestionProps, type Trigger } from "@tiptap/suggestion";
import { findSlashQuery } from "../utils/macro-slash";

export interface MacroSlashState {
  /** Vị trí ProseMirror của ký tự "/". */
  from: number;
  /** Vị trí con trỏ. */
  to: number;
  query: string;
  /** Toạ độ màn hình của "/" để đặt picker. */
  coords: { left: number; top: number };
}

export interface MacroSlashOptions {
  onChange: (state: MacroSlashState | null) => void;
  /** Trả true nếu phím đã được picker xử lý. */
  onKeyDown: (event: KeyboardEvent) => boolean;
}

const macroSlashPluginKey = new PluginKey("macroSlash");

/**
 * Nhận diện "/" trong cùng textblock, dùng chung quy tắc với textarea của chat
 * (findSlashQuery), thay cho bộ nhận diện mặc định của @tiptap/suggestion.
 */
function findMacroSlashMatch({ $position }: Trigger): SuggestionMatch {
  if (!$position.parent.isTextblock) return null;
  // Mỗi node inline không phải text (ảnh...) tính là 1 ký tự để vị trí khớp với ProseMirror.
  const textBefore = $position.parent.textBetween(0, $position.parentOffset, undefined, "￼");
  const match = findSlashQuery(textBefore);
  if (!match) return null;
  const from = $position.pos - (textBefore.length - match.start);
  return { range: { from, to: $position.pos }, query: match.query, text: `/${match.query}` };
}

function toState(props: SuggestionProps): MacroSlashState {
  const rect = props.clientRect?.() ?? props.editor.view.coordsAtPos(props.range.from);
  return {
    from: props.range.from,
    to: props.range.to,
    query: props.query,
    coords: { left: rect.left, top: rect.top },
  };
}

/**
 * Gõ "/" để mở picker macro trong editor tiptap (email), dựa trên @tiptap/suggestion.
 * Plugin lo việc bật/tắt, Esc, ghi nhớ đã đóng và trạng thái IME; picker do React hiển thị.
 * Callback được đọc lúc tạo editor, nên truyền hàm ổn định.
 */
export const MacroSlash = Extension.create<MacroSlashOptions>({
  name: "macroSlash",

  addOptions() {
    return {
      onChange: () => {},
      onKeyDown: () => false,
    };
  },

  addProseMirrorPlugins() {
    const options = this.options;
    return [
      Suggestion({
        editor: this.editor,
        pluginKey: macroSlashPluginKey,
        char: "/",
        // Tên macro thường nhiều từ; findMacroSlashMatch tự giới hạn độ dài và chỉ trong một dòng.
        allowSpaces: true,
        decorationClass: "macro-slash-query",
        findSuggestionMatch: findMacroSlashMatch,
        render: () => ({
          onStart: (props) => options.onChange(toState(props)),
          onUpdate: (props) => options.onChange(toState(props)),
          onExit: () => options.onChange(null),
          onKeyDown: ({ event }) => options.onKeyDown(event),
        }),
      }),
      // Rời khỏi editor thì đóng picker (dismissOnOutsideClick chỉ áp dụng khi plugin tự mount popup).
      new Plugin({
        props: {
          handleDOMEvents: {
            blur: (view) => {
              if (macroSlashPluginKey.getState(view.state)?.active) {
                exitSuggestion(view, macroSlashPluginKey);
              }
              return false;
            },
          },
        },
      }),
    ];
  },
});
