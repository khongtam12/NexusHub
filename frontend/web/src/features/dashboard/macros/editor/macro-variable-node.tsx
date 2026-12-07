"use client";

import { useState } from "react";
import { Node, mergeAttributes } from "@tiptap/core";
import { NodeViewWrapper, ReactNodeViewRenderer, type ReactNodeViewProps } from "@tiptap/react";
import { Input, Popover } from "antd";
import { MAX_FALLBACK_LENGTH, sanitizeFallback, toToken, VARIABLE_NODE } from "../utils/macro-tokens";

export interface MacroVariableOptions {
  /** key → nhãn hiển thị trên chip. */
  labels: Record<string, string>;
}

declare module "@tiptap/core" {
  interface Commands<ReturnType> {
    macroVariable: {
      insertMacroVariable: (key: string) => ReturnType;
    };
  }
}

/**
 * Chip biến trong editor macro. Lưu thành token {{key|fallback}} (xem docToBody),
 * bấm vào chip để đặt giá trị dự phòng.
 */
export const MacroVariable = Node.create<MacroVariableOptions>({
  name: VARIABLE_NODE,
  group: "inline",
  inline: true,
  atom: true,
  selectable: true,

  addOptions() {
    return { labels: {} };
  },

  addAttributes() {
    return {
      key: { default: "" },
      fallback: { default: "" },
    };
  },

  parseHTML() {
    return [
      {
        tag: "span[data-macro-var]",
        getAttrs: (element) => ({
          key: element.getAttribute("data-macro-var") ?? "",
          fallback: element.getAttribute("data-fallback") ?? "",
        }),
      },
    ];
  },

  renderHTML({ node, HTMLAttributes }) {
    return [
      "span",
      mergeAttributes(HTMLAttributes, {
        "data-macro-var": node.attrs.key,
        "data-fallback": node.attrs.fallback,
      }),
      toToken(node.attrs.key, node.attrs.fallback),
    ];
  },

  renderText({ node }) {
    return toToken(node.attrs.key, node.attrs.fallback);
  },

  addCommands() {
    return {
      insertMacroVariable:
        (key: string) =>
        ({ chain }) =>
          chain()
            .focus()
            .insertContent([{ type: this.name, attrs: { key, fallback: "" } }, { type: "text", text: " " }])
            .run(),
    };
  },

  addNodeView() {
    return ReactNodeViewRenderer(MacroVariableChip);
  },
});

function MacroVariableChip({ node, updateAttributes, extension, selected, editor }: ReactNodeViewProps) {
  const [open, setOpen] = useState(false);
  const key = String(node.attrs.key ?? "");
  const fallback = String(node.attrs.fallback ?? "");
  const labels = (extension.options as MacroVariableOptions).labels;
  const label = labels[key] ?? key;
  const editable = editor.isEditable;

  const chip = (
    <span
      className={[
        "mx-0.5 inline-flex cursor-pointer select-none items-center gap-1 rounded-md border px-1.5 py-px align-baseline text-[12px] font-medium leading-5 transition",
        selected
          ? "border-sky-400 bg-sky-500/30 text-sky-100"
          : "border-sky-500/30 bg-sky-500/15 text-sky-300 hover:bg-sky-500/25",
      ].join(" ")}
      title={`Variable: ${key}`}
    >
      {label}
      {fallback && <span className="font-normal text-sky-400/70">· {fallback}</span>}
    </span>
  );

  return (
    <NodeViewWrapper as="span" contentEditable={false} data-macro-var={key}>
      {editable ? (
        <Popover
          open={open}
          onOpenChange={setOpen}
          trigger="click"
          placement="bottom"
          title={label}
          content={
            <div className="w-60 space-y-1.5">
              <div className="text-xs text-slate-400">Fallback value when there's no data</div>
              <Input
                size="small"
                autoFocus
                maxLength={MAX_FALLBACK_LENGTH}
                placeholder="E.g. there"
                defaultValue={fallback}
                onPressEnter={() => setOpen(false)}
                onChange={(e) => updateAttributes({ fallback: sanitizeFallback(e.target.value) })}
              />
            </div>
          }
        >
          {chip}
        </Popover>
      ) : (
        chip
      )}
    </NodeViewWrapper>
  );
}
