"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { Editor, JSONContent } from "@tiptap/react";
import type { Macro } from "@/services/macro.service";
import { MacroPicker } from "../components/macro-picker";
import { MacroSlash, type MacroSlashState } from "../editor/macro-slash-extension";
import type { ComposerMacroProps } from "../types";
import { renderBody } from "../utils/macro-tokens";
import { useSlashPicker } from "./use-slash-picker";

const EMPTY_MACROS: ComposerMacroProps = {
  conversationId: null,
  macros: [],
  loading: false,
  values: {},
  onOpen: () => {},
  run: async () => {},
  describeAction: (action) => action.type,
};

interface SlashHandlers {
  change: (state: MacroSlashState | null) => void;
  key: (event: KeyboardEvent) => boolean;
}

/** Cầu nối giữa extension tiptap (tạo một lần) và handler React (đổi mỗi lần render). */
class SlashBridge {
  private handlers: SlashHandlers | null = null;

  setHandlers(handlers: SlashHandlers) {
    this.handlers = handlers;
  }

  change(state: MacroSlashState | null) {
    this.handlers?.change(state);
  }

  key(event: KeyboardEvent): boolean {
    return this.handlers?.key(event) ?? false;
  }
}

/**
 * Gõ "/" để chèn macro trong editor tiptap (email composer).
 * Trả về extension cần thêm vào editor, callback nhận editor, picker để render và hàm mở picker từ nút.
 */
export function useEditorMacroSlash(
  macro: ComposerMacroProps | undefined,
  /** Gọi sau khi một macro được chọn (để giữ action chờ gửi, hoặc chạy ngay nếu chỉ có action). */
  onMacroUsed?: (macro: Macro) => void,
) {
  const config = macro ?? EMPTY_MACROS;
  const slash = useSlashPicker(config.macros);
  const [coords, setCoords] = useState<{ left: number; top: number } | null>(null);
  const editorRef = useRef<Editor | null>(null);

  const insertMacro = useCallback(
    (selected: Macro) => {
      const editor = editorRef.current;
      const range = slash.range;
      if (!editor || !range) return;
      const lines = renderBody(selected.body, config.values).split("\n");
      // Dựng JSON thay vì HTML: nội dung luôn là text, không cần escape.
      const content: JSONContent[] =
        lines.length === 1
          ? lines[0]
            ? [{ type: "text", text: lines[0] }]
            : []
          : lines.map((line) => (line ? { type: "paragraph", content: [{ type: "text", text: line }] } : { type: "paragraph" }));
      editor.chain().focus().insertContentAt({ from: range.from, to: range.to }, content).run();
      slash.close();
      onMacroUsed?.(selected);
    },
    [slash, config.values, onMacroUsed],
  );

  // Extension được tạo một lần cùng editor; bridge chuyển sự kiện tới handler mới nhất của React.
  const [bridge] = useState(() => new SlashBridge());
  useEffect(() => {
    bridge.setHandlers({
      change: (state) => {
        slash.update(state ? { from: state.from, to: state.to, query: state.query } : null);
        setCoords(state?.coords ?? null);
      },
      key: (event) => {
        if (event.key === "Enter" && event.shiftKey) return false;
        const result = slash.handleKey(event.key);
        if (result.type === "handled") return true;
        if (result.type === "select") {
          insertMacro(result.macro);
          return true;
        }
        return false;
      },
    });
  });

  const extensions = useMemo(
    () => [
      MacroSlash.configure({
        onChange: (state) => bridge.change(state),
        onKeyDown: (event) => bridge.key(event),
      }),
    ],
    [bridge],
  );

  const onEditorReady = useCallback((editor: Editor | null) => {
    editorRef.current = editor;
  }, []);

  const { onOpen } = config;
  useEffect(() => {
    if (slash.visible) onOpen();
  }, [slash.visible, onOpen]);

  /** Nút macro: chèn "/" tại con trỏ để mở picker. */
  const openPicker = useCallback(() => {
    const editor = editorRef.current;
    if (!editor) return;
    const { $from } = editor.state.selection;
    const charBefore = $from.parent.textBetween(Math.max(0, $from.parentOffset - 1), $from.parentOffset, undefined, "￼");
    editor.chain().focus().insertContent(charBefore && !/\s/.test(charBefore) ? " /" : "/").run();
  }, []);

  const picker =
    slash.visible && slash.range && coords && typeof document !== "undefined"
      ? createPortal(
          <MacroPicker
            style={{
              position: "fixed",
              left: Math.max(8, Math.min(coords.left, window.innerWidth - 400)),
              bottom: window.innerHeight - coords.top + 8,
            }}
            items={slash.items}
            activeIndex={slash.activeIndex}
            query={slash.range.query}
            loading={config.loading}
            values={config.values}
            onSelect={insertMacro}
            onActiveChange={slash.setActiveIndex}
            describeAction={config.describeAction}
            conversationId={config.conversationId}
          />,
          document.body,
        )
      : null;

  return { extensions, onEditorReady, picker, openPicker };
}
