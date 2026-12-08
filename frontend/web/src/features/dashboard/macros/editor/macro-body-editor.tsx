"use client";

import { useEffect, useMemo, useRef } from "react";
import { EditorContent, useEditor } from "@tiptap/react";
import StarterKit from "@tiptap/starter-kit";
import Placeholder from "@tiptap/extension-placeholder";
import { Button, Dropdown } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import type { MacroVariable as MacroVariableDef } from "@/services/macro.service";
import { bodyToDoc, docToBody, type MacroDocNode } from "../utils/macro-tokens";
import { MacroVariable } from "./macro-variable-node";

interface MacroBodyEditorProps {
  /** Giá trị ban đầu (token dạng plain text). Chỉ đọc lúc khởi tạo editor. */
  initialValue?: string | null;
  onChange: (body: string) => void;
  variables: MacroVariableDef[];
  placeholder?: string;
  disabled?: boolean;
}

/**
 * Editor nội dung macro: plain text, không có định dạng. Biến hiển thị dạng chip.
 * Mọi định dạng khi dán vào (đậm, danh sách...) đều bị bỏ vì schema không có các mark/node đó.
 */
export function MacroBodyEditor({
  initialValue,
  onChange,
  variables,
  placeholder = "Type the reply content...",
  disabled = false,
}: MacroBodyEditorProps) {
  const onChangeRef = useRef(onChange);
  useEffect(() => {
    onChangeRef.current = onChange;
  }, [onChange]);

  const labels = useMemo(
    () => Object.fromEntries(variables.map((v) => [v.key, v.label])),
    [variables],
  );

  // Nhãn biến chỉ đọc lúc khởi tạo: component cha phải render editor sau khi tải xong danh sách biến,
  // vì tạo lại editor sẽ mất nội dung đang soạn.
  const editor = useEditor({
      immediatelyRender: false,
      editable: !disabled,
      extensions: [
        StarterKit.configure({
          blockquote: false,
          bold: false,
          bulletList: false,
          code: false,
          codeBlock: false,
          dropcursor: false,
          heading: false,
          horizontalRule: false,
          italic: false,
          link: false,
          listItem: false,
          listKeymap: false,
          orderedList: false,
          strike: false,
          underline: false,
          trailingNode: false,
        }),
        Placeholder.configure({ placeholder }),
        MacroVariable.configure({ labels }),
      ],
      content: bodyToDoc(initialValue),
      editorProps: {
        attributes: {
          class:
            "macro-body-editor min-h-[140px] max-h-[320px] overflow-y-auto px-3 py-2.5 text-sm leading-6 text-slate-100 outline-none",
        },
      },
      onUpdate: ({ editor: current }) => {
        onChangeRef.current(docToBody(current.getJSON() as MacroDocNode));
      },
  });

  useEffect(() => {
    editor?.setEditable(!disabled);
  }, [editor, disabled]);

  return (
    <div className="overflow-hidden rounded-lg border border-white/10 bg-[#0f1420] transition focus-within:border-sky-500/50">
      <EditorContent editor={editor} />
      <div className="flex items-center justify-between border-t border-white/5 bg-white/[0.02] px-2 py-1.5">
        <Dropdown
          disabled={disabled || !editor || variables.length === 0}
          trigger={["click"]}
          menu={{
            items: variables.map((v) => ({
              key: v.key,
              label: (
                <div className="py-0.5">
                  <div className="text-[13px]">{v.label}</div>
                  <div className="text-[11px] text-slate-500">{v.description}</div>
                </div>
              ),
            })),
            onClick: ({ key }) => editor?.commands.insertMacroVariable(key),
          }}
        >
          <Button size="small" type="text" icon={<PlusOutlined />}>
            Insert variable
          </Button>
        </Dropdown>
        <span className="text-[11px] text-slate-500">Keep links as plain URLs; chat channels detect them automatically</span>
      </div>
    </div>
  );
}
